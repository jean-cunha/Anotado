package br.com.gastosfamiliares.resumo;

/** Formata centavos como "R$ 1.234,56" sem passar por double. */
public final class Dinheiro {

    private Dinheiro() {
    }

    public static String formatar(long centavos) {
        String sinal = centavos < 0 ? "-" : "";
        long abs = Math.abs(centavos);
        String reais = String.valueOf(abs / 100);
        StringBuilder milhar = new StringBuilder();
        for (int i = 0; i < reais.length(); i++) {
            if (i > 0 && (reais.length() - i) % 3 == 0) {
                milhar.append('.');
            }
            milhar.append(reais.charAt(i));
        }
        return sinal + "R$ " + milhar + "," + String.format("%02d", abs % 100);
    }
}
