package br.com.gastosfamiliares.comprovante;

import br.com.gastosfamiliares.comprovante.ComprovanteRepository.Duplicidade;
import br.com.gastosfamiliares.comum.Erros.NaoEncontradoException;
import br.com.gastosfamiliares.comum.Erros.RegraException;
import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.despesa.DespesaRequest;
import br.com.gastosfamiliares.despesa.DespesaResponse;
import br.com.gastosfamiliares.despesa.DespesaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Fluxo do comprovante: a foto vira um comprovante PENDENTE com a leitura; só a confirmação da pessoa
 * cria a despesa (regra do enunciado). Descartar apaga; pendente esquecido some depois de 24 horas.
 */
@Service
public class ComprovanteService {

    private static final Logger log = LoggerFactory.getLogger(ComprovanteService.class);
    public static final int TAMANHO_MAXIMO = 10 * 1024 * 1024;

    public record Leitura(UUID comprovanteId, Long valorCentavos, String confianca, List<String> conferencias,
                          LocalDate dataCompra, String estabelecimento, String cnpj, Short categoriaSugeridaId,
                          String motivoSugestao, String textoLido, List<Duplicidade> duplicidades) {
    }

    /** A pessoa tentou confirmar algo parecido com um lançamento que já existe: 409. */
    public static class DuplicidadeException extends RuntimeException {
        private final List<Duplicidade> duplicidades;

        public DuplicidadeException(List<Duplicidade> duplicidades) {
            super("Este comprovante parece já ter sido lançado.");
            this.duplicidades = duplicidades;
        }

        public List<Duplicidade> duplicidades() {
            return duplicidades;
        }
    }

    private final ComprovanteRepository comprovantes;
    private final LeitorOcr ocr;
    private final DespesaService despesas;

    public ComprovanteService(ComprovanteRepository comprovantes, LeitorOcr ocr, DespesaService despesas) {
        this.comprovantes = comprovantes;
        this.ocr = ocr;
        this.despesas = despesas;
    }

    /** Recebe a foto, lê e devolve a sugestão para a tela de revisão. Não cria despesa. */
    @Transactional
    public Leitura enviar(Usuario u, byte[] imagem) {
        Analise a = analisar(u, imagem);
        UUID id = comprovantes.inserir(u.familiaId(), u.pessoaId(), imagem, a.tipo, a.hash, a.texto, a.leitura,
                a.categoria, a.motivo);
        return montar(u, id);
    }

    /** "Trocar foto": mesma revisão, imagem e leitura novas. */
    @Transactional
    public Leitura trocarImagem(Usuario u, UUID id, byte[] imagem) {
        pendente(u, id);
        Analise a = analisar(u, imagem);
        comprovantes.trocarImagem(id, u.familiaId(), imagem, a.tipo, a.hash, a.texto, a.leitura, a.categoria, a.motivo);
        return montar(u, id);
    }

    public ComprovanteRepository.ImagemSalva imagem(Usuario u, UUID id) {
        return comprovantes.imagem(id, u.familiaId())
                .orElseThrow(() -> new NaoEncontradoException("Comprovante não encontrado."));
    }

    @Transactional
    public void descartar(Usuario u, UUID id) {
        pendente(u, id);
        comprovantes.descartar(id, u.familiaId());
    }

    /**
     * Cria a despesa com os campos que a pessoa revisou. Se houver lançamento parecido e ela ainda não
     * confirmou que é outra compra, devolve 409 com a lista (compras diferentes podem ter o mesmo valor).
     */
    @Transactional
    public DespesaResponse confirmar(Usuario u, UUID id, DespesaRequest r, boolean confirmarDuplicidade) {
        var c = pendente(u, id);
        List<Duplicidade> parecidas = comprovantes.duplicidades(u.familiaId(), id, c.hash(), c.chaveNfce(),
                r.valorCentavos(), r.dataCompra(), c.cnpj());
        if (!parecidas.isEmpty() && !confirmarDuplicidade) {
            throw new DuplicidadeException(parecidas);
        }
        DespesaResponse criada = despesas.criarComComprovante(u, r, id);
        comprovantes.confirmar(id, u.familiaId());

        // Memória da família: da próxima vez, este estabelecimento já vem com a categoria escolhida
        String chave = SugestorCategoria.chaveMemoria(c.cnpj(),
                r.estabelecimento() != null && !r.estabelecimento().isBlank() ? r.estabelecimento().toUpperCase() : c.estabelecimento());
        if (chave != null) {
            comprovantes.lembrar(u.familiaId(), chave, r.categoriaId());
        }
        return criada;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    public void limparPendentes() {
        int apagados = comprovantes.limparPendentes();
        if (apagados > 0) {
            log.info("{} comprovante(s) pendente(s) com mais de 24 horas apagado(s)", apagados);
        }
    }

    // ---------- apoio ----------

    private record Analise(String tipo, String hash, String texto, ExtratorComprovante.Leitura leitura,
                           Short categoria, String motivo) {
    }

    private Analise analisar(Usuario u, byte[] imagem) {
        if (imagem == null || imagem.length == 0) {
            throw new RegraException("Escolha uma foto do comprovante.");
        }
        if (imagem.length > TAMANHO_MAXIMO) {
            throw new RegraException("Imagem grande demais (máximo 10 MB).");
        }
        String tipo;
        try {
            tipo = "image/" + ExecutorTesseract.validar(imagem);
        } catch (ExecutorTesseract.ImagemInvalidaException e) {
            throw new RegraException(e.getMessage());
        }
        String texto;
        try {
            texto = ocr.ler(imagem);
        } catch (ExecutorTesseract.ImagemInvalidaException e) {
            throw new RegraException(e.getMessage());
        }
        var leitura = ExtratorComprovante.extrair(texto, LocalDate.now(DespesaService.ZONA));

        // Sugestão de categoria: 1) o que a família já escolheu para este lugar; 2) palavras-chave; 3) nada
        Short categoria = null;
        String motivo = null;
        String chave = SugestorCategoria.chaveMemoria(leitura.cnpj(), leitura.estabelecimento());
        if (chave != null) {
            var lembrada = comprovantes.memoria(u.familiaId(), chave);
            if (lembrada.isPresent()) {
                categoria = lembrada.get();
                motivo = "Você já usou esta categoria para este estabelecimento.";
            }
        }
        if (categoria == null) {
            var porPalavra = SugestorCategoria.porPalavras(leitura.textoNormalizado(), comprovantes.termosPorCategoria());
            if (porPalavra.isPresent()) {
                categoria = porPalavra.get().categoriaId();
                motivo = "Sugerida pela palavra " + porPalavra.get().termo() + " no comprovante.";
            }
        }
        return new Analise(tipo, sha256(imagem), texto, leitura, categoria, motivo);
    }

    private ComprovanteRepository.Lido pendente(Usuario u, UUID id) {
        var c = comprovantes.buscar(id, u.familiaId())
                .orElseThrow(() -> new NaoEncontradoException("Comprovante não encontrado."));
        if (!"PENDENTE".equals(c.status())) {
            throw new RegraException("Este comprovante já virou um lançamento.");
        }
        return c;
    }

    private Leitura montar(Usuario u, UUID id) {
        var c = comprovantes.buscar(id, u.familiaId()).orElseThrow();
        List<Duplicidade> parecidas = comprovantes.duplicidades(u.familiaId(), id, c.hash(), c.chaveNfce(),
                c.valorCentavos(), c.data(), c.cnpj());
        return new Leitura(id, c.valorCentavos(), c.confianca(), c.conferencias(), c.data(), c.estabelecimento(),
                c.cnpj(), c.categoriaSugeridaId(), c.motivoSugestao(), c.texto(), parecidas);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
