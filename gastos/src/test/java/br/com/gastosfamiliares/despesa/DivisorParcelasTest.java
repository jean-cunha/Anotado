package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.despesa.DivisorParcelas.Cota;
import br.com.gastosfamiliares.despesa.DivisorParcelas.Parcela;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DivisorParcelasTest {

    static final UUID ANA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID BRUNO = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    static List<Cota> meioAMeio() {
        return List.of(new Cota(ANA, 5000), new Cota(BRUNO, 5000));
    }

    static long valorDe(List<Parcela> parcelas, UUID pessoa) {
        return parcelas.stream().filter(p -> p.pessoaId().equals(pessoa)).findFirst().orElseThrow().valorCentavos();
    }

    @Test
    @DisplayName("T10: R$ 99,99 meio a meio pago por Ana -> Ana 50,00 e Bruno 49,99")
    void centavoFicaComQuemPagouAna() {
        var p = DivisorParcelas.dividir(9999, meioAMeio(), ANA);
        assertEquals(5000, valorDe(p, ANA));
        assertEquals(4999, valorDe(p, BRUNO));
    }

    @Test
    @DisplayName("T11: R$ 99,99 meio a meio pago por Bruno -> Bruno 50,00 e Ana 49,99")
    void centavoFicaComQuemPagouBruno() {
        var p = DivisorParcelas.dividir(9999, meioAMeio(), BRUNO);
        assertEquals(4999, valorDe(p, ANA));
        assertEquals(5000, valorDe(p, BRUNO));
    }

    @Test
    @DisplayName("T12: R$ 99,99 em 70% / 30% -> 69,99 e 30,00 (maior resto)")
    void percentualUsaMaiorResto() {
        var p = DivisorParcelas.dividir(9999, List.of(new Cota(ANA, 7000), new Cota(BRUNO, 3000)), ANA);
        assertEquals(6999, valorDe(p, ANA));
        assertEquals(3000, valorDe(p, BRUNO));
    }

    @Test
    @DisplayName("Valor exato não gera centavo extra: R$ 200,00 -> 100,00 e 100,00")
    void valorPar() {
        var p = DivisorParcelas.dividir(20000, meioAMeio(), ANA);
        assertEquals(10000, valorDe(p, ANA));
        assertEquals(10000, valorDe(p, BRUNO));
    }

    @Test
    @DisplayName("R$ 0,01 meio a meio: o centavo inteiro fica com quem pagou")
    void umCentavo() {
        var p = DivisorParcelas.dividir(1, meioAMeio(), BRUNO);
        assertEquals(0, valorDe(p, ANA));
        assertEquals(1, valorDe(p, BRUNO));
    }

    @Test
    @DisplayName("A soma das parcelas é sempre igual ao valor (1 centavo a R$ 1.000,00, vários percentuais)")
    void somaSempreBate() {
        int[] percentuais = {1, 3333, 5000, 6667, 7000, 9999};
        for (long valor = 1; valor <= 100_000; valor += 37) {
            for (int pa : percentuais) {
                var p = DivisorParcelas.dividir(valor, List.of(new Cota(ANA, pa), new Cota(BRUNO, 10_000 - pa)), ANA);
                assertEquals(valor, p.stream().mapToLong(Parcela::valorCentavos).sum(),
                        "valor " + valor + " com " + pa);
            }
        }
    }

    @Test
    @DisplayName("Percentuais que não somam 100% são recusados")
    void percentuaisErrados() {
        assertThrows(IllegalArgumentException.class,
                () -> DivisorParcelas.dividir(1000, List.of(new Cota(ANA, 6000), new Cota(BRUNO, 3000)), ANA));
    }
}
