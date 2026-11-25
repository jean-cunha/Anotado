package br.com.gastosfamiliares.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitadorTentativasTest {

    /** Relógio que o teste avança na mão. */
    static class RelogioManual extends Clock {
        Instant agora = Instant.parse("2026-11-25T12:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    @Test
    @DisplayName("Bloqueia no 5º erro e libera depois da janela de 15 minutos")
    void bloqueiaELibera() {
        var relogio = new RelogioManual();
        var limitador = new LimitadorTentativas(5, Duration.ofMinutes(15), relogio);
        for (int i = 0; i < 4; i++) {
            limitador.registrarErro("ana@teste.com");
        }
        assertFalse(limitador.bloqueado("ana@teste.com"));
        limitador.registrarErro("ana@teste.com");
        assertTrue(limitador.bloqueado("ana@teste.com"));
        assertFalse(limitador.bloqueado("bruno@teste.com"));

        relogio.agora = relogio.agora.plus(Duration.ofMinutes(16));
        assertFalse(limitador.bloqueado("ana@teste.com"));
    }

    @Test
    @DisplayName("Um login certo zera a contagem")
    void acertoZera() {
        var limitador = new LimitadorTentativas(5, Duration.ofMinutes(15), new RelogioManual());
        for (int i = 0; i < 4; i++) {
            limitador.registrarErro("ana@teste.com");
        }
        limitador.registrarAcerto("ana@teste.com");
        limitador.registrarErro("ana@teste.com");
        assertFalse(limitador.bloqueado("ana@teste.com"));
    }
}
