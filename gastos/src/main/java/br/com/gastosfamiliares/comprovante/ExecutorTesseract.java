package br.com.gastosfamiliares.comprovante;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Prepara a imagem e chama o Tesseract pela linha de comando. Só usa o JDK (dá para testar sem Spring).
 *
 * --psm 6 ("um bloco único de texto") mantém rótulo e valor na mesma linha; o --psm 4 separava a coluna
 * de rótulos da coluna de valores em fotos tortas e o total sumia.
 */
public class ExecutorTesseract {

    /** Imagem que não dá para ler (formato errado, corrompida ou grande demais). */
    public static class ImagemInvalidaException extends RuntimeException {
        public ImagemInvalidaException(String mensagem) {
            super(mensagem);
        }
    }

    public record Imagem(byte[] bytes, String formato) {
    }

    static final long MAXIMO_PIXELS = 40_000_000L;   // evita "bomba" de descompressão
    static final int LADO_MAXIMO = 2400;              // maior que isso só deixa o OCR mais lento
    static final int LARGURA_MINIMA = 1000;           // cupom pequeno é ampliado para o OCR enxergar

    private final String comando;
    private final String idioma;
    private final long limiteSegundos;

    public ExecutorTesseract(String comando, String idioma, long limiteSegundos) {
        this.comando = comando;
        this.idioma = idioma;
        this.limiteSegundos = limiteSegundos;
    }

    /** Confere se os bytes são JPG ou PNG de tamanho razoável e devolve o formato. */
    public static String validar(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> leitores = in == null ? null : ImageIO.getImageReaders(in);
            if (leitores == null || !leitores.hasNext()) {
                throw new ImagemInvalidaException("Formato de imagem não suportado. Envie uma foto em JPG ou PNG.");
            }
            ImageReader leitor = leitores.next();
            try {
                leitor.setInput(in);
                String formato = leitor.getFormatName().toLowerCase();
                if (!List.of("jpeg", "jpg", "png").contains(formato)) {
                    throw new ImagemInvalidaException("Formato de imagem não suportado. Envie uma foto em JPG ou PNG.");
                }
                long pixels = (long) leitor.getWidth(0) * leitor.getHeight(0);
                if (pixels > MAXIMO_PIXELS) {
                    throw new ImagemInvalidaException("Imagem grande demais. Tire a foto de novo com resolução menor.");
                }
                return formato.equals("jpg") ? "jpeg" : formato;
            } finally {
                leitor.dispose();
            }
        } catch (IOException e) {
            throw new ImagemInvalidaException("Não foi possível abrir a imagem. Envie uma foto em JPG ou PNG.");
        }
    }

    /** Escala de cinza, tamanho bom para o OCR, salva como PNG. */
    static byte[] preparar(byte[] bytes) throws IOException {
        BufferedImage original = ImageIO.read(new ByteArrayInputStream(bytes));
        if (original == null) {
            throw new ImagemInvalidaException("Não foi possível abrir a imagem. Envie uma foto em JPG ou PNG.");
        }
        int w = original.getWidth();
        int h = original.getHeight();
        double escala = 1.0;
        if (Math.max(w, h) > LADO_MAXIMO) {
            escala = (double) LADO_MAXIMO / Math.max(w, h);
        } else if (w < LARGURA_MINIMA) {
            escala = Math.min(2.5, (double) LARGURA_MINIMA / w);
        }
        int nw = Math.max(1, (int) Math.round(w * escala));
        int nh = Math.max(1, (int) Math.round(h * escala));
        BufferedImage cinza = new BufferedImage(nw, nh, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = cinza.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(original, 0, 0, nw, nh, null);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(cinza, "png", out);
        return out.toByteArray();
    }

    /** Devolve o texto lido. Erro do Tesseract vira IOException (quem chama decide o que fazer). */
    public String ler(byte[] bytes) throws IOException, InterruptedException {
        Path arquivo = Files.createTempFile("comprovante-", ".png");
        try {
            Files.write(arquivo, preparar(bytes));
            Process processo = new ProcessBuilder(comando, arquivo.toString(), "stdout", "-l", idioma, "--psm", "6")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            byte[] saida;
            try (InputStream in = processo.getInputStream()) {
                saida = in.readAllBytes();
            }
            if (!processo.waitFor(limiteSegundos, TimeUnit.SECONDS)) {
                processo.destroyForcibly();
                throw new IOException("O OCR demorou mais de " + limiteSegundos + " segundos.");
            }
            if (processo.exitValue() != 0) {
                throw new IOException("O OCR terminou com erro " + processo.exitValue() + ".");
            }
            return new String(saida, StandardCharsets.UTF_8);
        } finally {
            Files.deleteIfExists(arquivo);
        }
    }
}
