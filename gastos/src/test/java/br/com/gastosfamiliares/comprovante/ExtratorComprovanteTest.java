package br.com.gastosfamiliares.comprovante;

import br.com.gastosfamiliares.comprovante.ExtratorComprovante.Confianca;
import br.com.gastosfamiliares.comprovante.ExtratorComprovante.Leitura;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Os textos em src/test/resources/ocr/ são a saída REAL do Tesseract 5.3.4 (por, --psm 6)
 * para comprovantes fictícios, inclusive uma "foto" torta e borrada e uma ilegível.
 */
class ExtratorComprovanteTest {

    static final LocalDate HOJE = LocalDate.of(2026, 11, 25);

    static String ocr(String nome) {
        try (InputStream in = ExtratorComprovanteTest.class.getResourceAsStream("/ocr/" + nome + ".txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("Faltou o arquivo de teste ocr/" + nome + ".txt", e);
        }
    }

    @Test
    @DisplayName("T1: subtotal 160, desconto 10, total 150, recebido 200, troco 50 -> R$ 150,00 com confiança alta")
    void casoDoEnunciado() {
        Leitura l = ExtratorComprovante.extrair(ocr("enunciado"), HOJE);
        assertEquals(15000L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertTrue(l.conferencias().contains("160,00 - 10,00 = 150,00"));
        assertTrue(l.conferencias().contains("200,00 - 50,00 de troco = 150,00"));
        assertEquals(LocalDate.of(2026, 3, 31), l.dataCompra());
        assertEquals("11222333000181", l.cnpj());
        assertEquals("SUPERMERCADO BOM PRECO LTDA", l.estabelecimento());
    }

    @Test
    @DisplayName("T1 com foto torta, borrada e com ruído: mesmo resultado, e o lixo do OCR some do nome")
    void casoDoEnunciadoFotografado() {
        Leitura l = ExtratorComprovante.extrair(ocr("enunciado_foto"), HOJE);
        assertEquals(15000L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertEquals(LocalDate.of(2026, 3, 31), l.dataCompra());
        assertEquals("11222333000181", l.cnpj());
        assertEquals("SUPERMERCADO BOM PRECO LTDA", l.estabelecimento());
    }

    @Test
    @DisplayName("NFC-e: 'Valor total' é o bruto e 'Valor a pagar' é o que vale")
    void padraoNfce() {
        Leitura l = ExtratorComprovante.extrair(ocr("nfce"), HOJE);
        assertEquals(6000L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertEquals(LocalDate.of(2026, 4, 2), l.dataCompra());
        assertEquals("11444777000161", l.cnpj());
        assertEquals("DROGARIA SAO JOSE LTDA", l.estabelecimento());
    }

    @Test
    @DisplayName("Valor do total na linha de baixo do rótulo")
    void valorNaLinhaDeBaixo() {
        Leitura l = ExtratorComprovante.extrair(ocr("quebra"), HOJE);
        assertEquals(14625L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertEquals(LocalDate.of(2026, 3, 15), l.dataCompra());
    }

    @Test
    @DisplayName("T2: foto cortada sem o total -> valor não identificado, mas ainda acha CNPJ e nome")
    void fotoCortada() {
        Leitura l = ExtratorComprovante.extrair(ocr("cortada"), HOJE);
        assertEquals(null, l.valorCentavos());
        assertEquals(Confianca.NENHUMA, l.confianca());
        assertEquals("11222333000181", l.cnpj());
        assertEquals("SUPERMERCADO BOM PRECO LTDA", l.estabelecimento());
        assertEquals(null, l.dataCompra());
    }

    @Test
    @DisplayName("T2: foto borrada (OCR só devolve lixo) -> nada identificado, nada inventado")
    void fotoBorrada() {
        Leitura l = ExtratorComprovante.extrair(ocr("borrada"), HOJE);
        assertEquals(null, l.valorCentavos());
        assertEquals(Confianca.NENHUMA, l.confianca());
        assertEquals(null, l.cnpj());
        assertEquals(null, l.estabelecimento());
        assertEquals(null, l.dataCompra());
    }

    @Test
    @DisplayName("Só o total, pago no cartão: confiança alta; total sem nenhuma conta: média")
    void soTotal() {
        Leitura comCartao = ExtratorComprovante.extrair(ocr("desconhecido"), HOJE);
        assertEquals(3750L, comCartao.valorCentavos());
        assertEquals(Confianca.ALTA, comCartao.confianca());
        Leitura semConta = ExtratorComprovante.extrair("LOJA TESTE\nTOTAL R$ 45,90\n", HOJE);
        assertEquals(4590L, semConta.valorCentavos());
        assertEquals(Confianca.MEDIA, semConta.confianca());
    }

    @Test
    @DisplayName("Nunca escolhe o maior valor: dinheiro entregue de R$ 200,00 não vira o total")
    void naoPegaOMaior() {
        Leitura l = ExtratorComprovante.extrair("DINHEIRO 200,00\nTOTAL 37,90\nTROCO 162,10\n", HOJE);
        assertEquals(3790L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
    }

    @Test
    @DisplayName("OCR trocando O por 0 no rótulo ('T0TAL', 'SUBT0TAL') ainda funciona")
    void zeroNoLugarDoO() {
        Leitura l = ExtratorComprovante.extrair("SUBT0TAL 50,00\nDESC0NTO 5,00\nT0TAL 45,00\n", HOJE);
        assertEquals(4500L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
    }

    @Test
    @DisplayName("Milhar com ponto, decimal com ponto e litros com 3 casas não confundem")
    void formatos() {
        assertEquals(java.util.List.of(123456L), ExtratorComprovante.valoresDaLinha("TOTAL R$ 1.234,56"));
        assertEquals(java.util.List.of(15000L), ExtratorComprovante.valoresDaLinha("TOTAL 150.00"));
        assertEquals(java.util.List.of(14625L), ExtratorComprovante.valoresDaLinha("GASOLINA 23,512 L 146,25"));
        assertTrue(ExtratorComprovante.valoresDaLinha("CNPJ 11.222.333/0001-81").isEmpty());
    }

    @Test
    @DisplayName("Data futura ou impossível é ignorada")
    void datas() {
        assertEquals(LocalDate.of(2026, 3, 10),
                ExtratorComprovante.extrair("VENC 10/12/2026\n31/02/2026\n10/03/26 12:00\n", HOJE).dataCompra());
    }

    @Test
    @DisplayName("CNPJ com dígito errado é descartado; chave de acesso quebrada em duas linhas é montada")
    void cnpjEChave() {
        assertTrue(ExtratorComprovante.cnpjValido("11222333000181"));
        assertFalse(ExtratorComprovante.cnpjValido("11222333000182"));
        assertFalse(ExtratorComprovante.cnpjValido("11111111111111"));
        assertEquals(null, ExtratorComprovante.extrair("CNPJ 11.222.333/0001-82\n", HOJE).cnpj());

        String texto = "CONSULTE PELA CHAVE DE ACESSO\n3126 0311 2223 3300 0181 6500 1000 0012\n3410 0012 3455\n";
        assertEquals("31260311222333000181650010000012341000123455", ExtratorComprovante.extrair(texto, HOJE).chaveNfce());
        assertEquals(null, ExtratorComprovante.extrair(texto.replace("3455", "3456"), HOJE).chaveNfce());
    }

    @Test
    @DisplayName("Pix de banco (fonte de terminal): OCR leu 'WBLOR: 24,00' e 'CMPJ 37.531,846' e mesmo assim acha valor, CNPJ e quem recebeu")
    void pixDeBanco() {
        Leitura l = ExtratorComprovante.extrair(ocr("pix_banco"), HOJE);
        assertEquals(2400L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertEquals(java.util.List.of("único valor do comprovante"), l.conferencias());
        assertEquals("37531846000168", l.cnpj());
        assertEquals("NUTRI MAIS REFEICOES COLETIVAS", l.estabelecimento(), "o cabeçalho é o banco de quem pagou, não serve de nome");
        assertEquals(LocalDate.of(2021, 6, 13), l.dataCompra(), "sem data recente, aceita até 10 anos (a tela avisa)");
    }

    @Test
    @DisplayName("Pix de aplicativo: 'Valor' numa linha e 'R$ 400,00' na outra; data '06 set 2023'; nome mascarado não vira descrição")
    void pixDeAplicativo() {
        Leitura l = ExtratorComprovante.extrair(ocr("pix_app"), HOJE);
        assertEquals(40000L, l.valorCentavos());
        assertEquals(Confianca.ALTA, l.confianca());
        assertEquals(LocalDate.of(2023, 9, 6), l.dataCompra());
        assertEquals(null, l.estabelecimento());
    }

    @Test
    @DisplayName("Rótulo VALOR é estrito: 'VALOR PAGO', 'VALOR TOTAL' e 'VALOR A PAGAR' continuam com o papel de antes")
    void rotuloValorNaoConfundeCupom() {
        assertEquals(ExtratorComprovante.Papel.VALOR, ExtratorComprovante.papel("VALOR: 24,00"));
        assertEquals(ExtratorComprovante.Papel.VALOR, ExtratorComprovante.papel("WBLOR: 24,OO"));
        assertEquals(ExtratorComprovante.Papel.VALOR, ExtratorComprovante.papel("VALOR DO PIX R$ 50,00"));
        assertEquals(ExtratorComprovante.Papel.PAGAMENTO, ExtratorComprovante.papel("VALOR PAGO R$ 60,00"));
        assertEquals(ExtratorComprovante.Papel.TOTAL, ExtratorComprovante.papel("VALOR TOTAL R$ 62,80"));
        assertEquals(ExtratorComprovante.Papel.A_PAGAR, ExtratorComprovante.papel("VALOR A PAGAR R$ 60,00"));
        assertEquals(java.util.List.of(2400L), ExtratorComprovante.valoresDaLinha(ExtratorComprovante.zerosLidosComoO("WBLOR: 24,OO")));
    }

    @Test
    @DisplayName("Data por extenso e preferência pela data recente")
    void datasPorExtenso() {
        assertEquals(java.util.List.of(LocalDate.of(2023, 9, 6)), ExtratorComprovante.datasDaLinha("06 SET 2023 AS 11:33:40"));
        assertEquals(java.util.List.of(LocalDate.of(2026, 3, 5)), ExtratorComprovante.datasDaLinha("5 DE MARCO DE 2026"));
        Leitura l = ExtratorComprovante.extrair("FABRICACAO 01/02/2019\nTOTAL R$ 10,00\n20/11/2026", HOJE);
        assertEquals(LocalDate.of(2026, 11, 20), l.dataCompra(), "a data antiga da nota perde para a recente");
    }
}
