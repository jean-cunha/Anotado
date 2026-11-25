package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.comum.Erros.RegraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegrasDespesaTest {

    static final UUID ANA = DivisorParcelasTest.ANA;
    static final UUID BRUNO = DivisorParcelasTest.BRUNO;
    static final UUID CARLA = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    static final List<UUID> FAMILIA = List.of(ANA, BRUNO);
    static final LocalDate HOJE = LocalDate.of(2026, 4, 2);

    static DespesaRequest pedido(TipoDespesa tipo, UUID pagador, UUID dono, boolean dividir,
                                 ModoDivisao modo, Map<UUID, BigDecimal> pct, LocalDate data) {
        return new DespesaRequest("Teste", 9999L, data, (short) 2, tipo, pagador, dono, dividir, modo, pct, null);
    }

    static String mensagem(Runnable r) {
        return assertThrows(RegraException.class, r::run).getMessage();
    }

    @Test
    @DisplayName("Casa dividida meio a meio gera duas parcelas que somam o valor")
    void casaDividida() {
        var plano = RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, true, ModoDivisao.IGUAL, null, HOJE), FAMILIA, HOJE);
        assertTrue(plano.dividir());
        assertEquals(2, plano.parcelas().size());
        assertEquals(9999, plano.parcelas().stream().mapToLong(DivisorParcelas.Parcela::valorCentavos).sum());
    }

    @Test
    @DisplayName("Casa sem divisão não tem parcelas")
    void casaSemDivisao() {
        var plano = RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, false, ModoDivisao.IGUAL, null, HOJE), FAMILIA, HOJE);
        assertFalse(plano.dividir());
        assertTrue(plano.parcelas().isEmpty());
        assertEquals(null, plano.modo());
    }

    @Test
    @DisplayName("Pessoal guarda o dono e não tem parcelas")
    void pessoal() {
        var plano = RegrasDespesa.validar(
                pedido(TipoDespesa.PESSOAL, BRUNO, ANA, false, null, null, HOJE), FAMILIA, HOJE);
        assertEquals(ANA, plano.donoId());
        assertTrue(plano.parcelas().isEmpty());
    }

    @Test
    @DisplayName("Percentual 70/30 é aceito")
    void percentualValido() {
        var pct = Map.of(ANA, new BigDecimal("70"), BRUNO, new BigDecimal("30.00"));
        var plano = RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, true, ModoDivisao.PERCENTUAL, pct, HOJE), FAMILIA, HOJE);
        assertEquals(2, plano.parcelas().size());
    }

    @Test
    @DisplayName("T13: percentuais 60/30 são recusados")
    void percentualQueNaoSoma100() {
        var pct = Map.of(ANA, new BigDecimal("60"), BRUNO, new BigDecimal("30"));
        assertEquals("Os percentuais devem somar 100%.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, true, ModoDivisao.PERCENTUAL, pct, HOJE), FAMILIA, HOJE)));
    }

    @Test
    @DisplayName("Recusas: data futura, pagador de fora, pessoal sem dono, pessoal dividida, casa com dono, sem modo")
    void recusas() {
        assertEquals("A data da compra não pode ser futura.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, false, null, null, HOJE.plusDays(1)), FAMILIA, HOJE)));
        assertEquals("Quem pagou precisa ser da família.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, CARLA, null, false, null, null, HOJE), FAMILIA, HOJE)));
        assertEquals("Informe de quem é a despesa pessoal.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.PESSOAL, ANA, null, false, null, null, HOJE), FAMILIA, HOJE)));
        assertEquals("Despesa pessoal não pode ser dividida.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.PESSOAL, ANA, ANA, true, ModoDivisao.IGUAL, null, HOJE), FAMILIA, HOJE)));
        assertEquals("Despesa da casa não tem dono; marque como pessoal se for de alguém.",
                mensagem(() -> RegrasDespesa.validar(
                        pedido(TipoDespesa.CASA, ANA, BRUNO, false, null, null, HOJE), FAMILIA, HOJE)));
        assertEquals("Escolha o modo de divisão.", mensagem(() -> RegrasDespesa.validar(
                pedido(TipoDespesa.CASA, ANA, null, true, null, null, HOJE), FAMILIA, HOJE)));
    }

    @Test
    @DisplayName("Compra de 31/03 lançada em 02/04 é aceita (data passada)")
    void dataPassada() {
        var plano = RegrasDespesa.validar(
                pedido(TipoDespesa.PESSOAL, ANA, ANA, false, null, null, LocalDate.of(2026, 3, 31)), FAMILIA, HOJE);
        assertEquals(ANA, plano.donoId());
    }
}
