package br.com.gastosfamiliares.familia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodigoConviteTest {

    @Test
    @DisplayName("Código gerado tem 6 caracteres do alfabeto sem 0, O, 1 e I")
    void formato() {
        for (int i = 0; i < 2000; i++) {
            String c = CodigoConvite.gerar();
            assertEquals(6, c.length());
            for (char ch : c.toCharArray()) {
                assertTrue(CodigoConvite.ALFABETO.indexOf(ch) >= 0);
            }
        }
    }

    @Test
    @DisplayName("Códigos variam (2000 sorteios, quase nenhuma repetição)")
    void variam() {
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            vistos.add(CodigoConvite.gerar());
        }
        assertTrue(vistos.size() > 1990);
    }

    @Test
    @DisplayName("Normaliza o que a pessoa digita: minúsculas, espaços e traços")
    void normaliza() {
        assertEquals("ABC23D", CodigoConvite.normalizar(" ab-c 23d "));
        assertEquals(null, CodigoConvite.normalizar("ABC"));
        assertEquals(null, CodigoConvite.normalizar("ABCDEFG"));
        assertEquals(null, CodigoConvite.normalizar(null));
    }
}
