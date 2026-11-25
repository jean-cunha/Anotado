package br.com.gastosfamiliares.familia;

import java.security.SecureRandom;
import java.util.Locale;

/** Gera e normaliza códigos de convite: 6 caracteres, sem os que se confundem (0/O, 1/I). */
public final class CodigoConvite {

    static final String ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    public static final int TAMANHO = 6;
    private static final SecureRandom SORTEIO = new SecureRandom();

    private CodigoConvite() {
    }

    public static String gerar() {
        StringBuilder sb = new StringBuilder(TAMANHO);
        for (int i = 0; i < TAMANHO; i++) {
            sb.append(ALFABETO.charAt(SORTEIO.nextInt(ALFABETO.length())));
        }
        return sb.toString();
    }

    /** " ab-c 23d " -> "ABC23D". Devolve null se não sobrar um código com o tamanho certo. */
    public static String normalizar(String digitado) {
        if (digitado == null) {
            return null;
        }
        String limpo = digitado.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return limpo.length() == TAMANHO ? limpo : null;
    }
}
