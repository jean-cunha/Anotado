package br.com.gastosfamiliares.despesa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Divide um valor em centavos entre pessoas, sem perder nem criar centavo.
 *
 * Cada cota é dada em pontos-base: 5000 = 50,00%. Cada parcela é arredondada para baixo
 * e os centavos que sobram vão para quem teve a maior fração descartada (método do maior resto).
 * Empate: fica com quem pagou. Por isso R$ 99,99 meio a meio pago por Ana dá Ana 50,00 e Bruno 49,99.
 */
public final class DivisorParcelas {

    public static final int TOTAL_PONTOS = 10_000;

    public record Cota(UUID pessoaId, int pontosBase) {
    }

    public record Parcela(UUID pessoaId, int pontosBase, long valorCentavos) {
    }

    private DivisorParcelas() {
    }

    public static List<Parcela> dividir(long valorCentavos, List<Cota> cotas, UUID pagadorId) {
        if (valorCentavos <= 0) {
            throw new IllegalArgumentException("O valor precisa ser maior que zero.");
        }
        if (cotas == null || cotas.size() < 2) {
            throw new IllegalArgumentException("A divisão precisa de pelo menos duas pessoas.");
        }
        int soma = cotas.stream().mapToInt(Cota::pontosBase).sum();
        if (soma != TOTAL_PONTOS || cotas.stream().anyMatch(c -> c.pontosBase() <= 0)) {
            throw new IllegalArgumentException("Os percentuais devem somar 100%.");
        }

        int n = cotas.size();
        long[] valor = new long[n];
        long[] resto = new long[n];
        long distribuido = 0;
        for (int i = 0; i < n; i++) {
            long produto = Math.multiplyExact(valorCentavos, (long) cotas.get(i).pontosBase());
            valor[i] = produto / TOTAL_PONTOS;
            resto[i] = produto % TOTAL_PONTOS;
            distribuido += valor[i];
        }

        Integer[] ordem = new Integer[n];
        Arrays.setAll(ordem, i -> i);
        Arrays.sort(ordem, Comparator
                .comparingLong((Integer i) -> -resto[i])
                .thenComparing(i -> cotas.get(i).pessoaId().equals(pagadorId) ? 0 : 1)
                .thenComparingInt(i -> i));

        long falta = valorCentavos - distribuido; // sempre menor que n
        for (int k = 0; k < falta; k++) {
            valor[ordem[k]] += 1;
        }

        List<Parcela> parcelas = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            parcelas.add(new Parcela(cotas.get(i).pessoaId(), cotas.get(i).pontosBase(), valor[i]));
        }
        return parcelas;
    }
}
