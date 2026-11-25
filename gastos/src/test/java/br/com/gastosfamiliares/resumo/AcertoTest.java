package br.com.gastosfamiliares.resumo;

import br.com.gastosfamiliares.resumo.Acerto.SaldoPessoa;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AcertoTest {

    @Test
    @DisplayName("T15: Ana pagou 200, Bruno 80, tudo meio a meio -> Bruno repassa R$ 60,00 a Ana")
    void casoDoEnunciado() {
        var acerto = Acerto.de(List.of(
                SaldoPessoa.de(UUID.randomUUID(), "Ana", 20000, 14000),
                SaldoPessoa.de(UUID.randomUUID(), "Bruno", 8000, 14000)));
        assertEquals("Bruno", acerto.devedor());
        assertEquals("Ana", acerto.credor());
        assertEquals(6000, acerto.valorCentavos());
        assertEquals("Bruno deve repassar R$ 60,00 a Ana.", acerto.frase());
    }

    @Test
    @DisplayName("Saldo zero vira 'Contas acertadas.'")
    void semSaldo() {
        var acerto = Acerto.de(List.of(
                SaldoPessoa.de(UUID.randomUUID(), "Ana", 5000, 5000),
                SaldoPessoa.de(UUID.randomUUID(), "Bruno", 0, 0)));
        assertEquals("Contas acertadas.", acerto.frase());
        assertEquals(0, acerto.valorCentavos());
    }

    @Test
    @DisplayName("Formato do dinheiro")
    void dinheiro() {
        assertEquals("R$ 0,01", Dinheiro.formatar(1));
        assertEquals("R$ 49,99", Dinheiro.formatar(4999));
        assertEquals("R$ 1.234,56", Dinheiro.formatar(123456));
        assertEquals("R$ 1.000.000,00", Dinheiro.formatar(100000000));
        assertEquals("-R$ 60,00", Dinheiro.formatar(-6000));
    }
}
