package br.com.gastosfamiliares.comprovante;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Motor de transcrição da imagem. Se o Tesseract não estiver instalado (ex.: rodando no Windows sem ele)
 * ou falhar, devolve texto vazio: a tela de revisão abre com "valor não identificado" e a pessoa digita.
 */
@Component
public class LeitorOcr {

    private static final Logger log = LoggerFactory.getLogger(LeitorOcr.class);

    private final ExecutorTesseract executor;

    public LeitorOcr(@Value("${app.ocr.comando:tesseract}") String comando,
                     @Value("${app.ocr.idioma:por}") String idioma,
                     @Value("${app.ocr.limite-segundos:30}") long limiteSegundos) {
        this.executor = new ExecutorTesseract(comando, idioma, limiteSegundos);
    }

    public String ler(byte[] imagem) {
        try {
            return executor.ler(imagem);
        } catch (ExecutorTesseract.ImagemInvalidaException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception e) {
            log.warn("OCR indisponível ou falhou: {}", e.getMessage());
            return "";
        }
    }
}
