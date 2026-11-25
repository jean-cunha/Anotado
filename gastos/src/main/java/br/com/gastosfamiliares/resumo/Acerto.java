package br.com.gastosfamiliares.resumo;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Acerto do mês: compensa tudo que cada pessoa adiantou e mostra um único saldo.
 * saldo = (o que pagou nas despesas divididas) - (as parcelas que cabiam a ela).
 */
public record Acerto(List<SaldoPessoa> saldos, String devedor, String credor, long valorCentavos, String frase) {

    /** saldoCentavos é campo (e não só método) para sair no JSON. */
    public record SaldoPessoa(UUID pessoaId, String nome, long pagouCentavos, long cabiaCentavos, long saldoCentavos) {
        public static SaldoPessoa de(UUID pessoaId, String nome, long pagou, long cabia) {
            return new SaldoPessoa(pessoaId, nome, pagou, cabia, pagou - cabia);
        }
    }

    public static Acerto de(List<SaldoPessoa> saldos) {
        SaldoPessoa credor = saldos.stream()
                .max(Comparator.comparingLong(SaldoPessoa::saldoCentavos)).orElse(null);
        SaldoPessoa devedor = saldos.stream()
                .min(Comparator.comparingLong(SaldoPessoa::saldoCentavos)).orElse(null);

        if (credor == null || credor.saldoCentavos() == 0) {
            return new Acerto(saldos, null, null, 0, "Contas acertadas.");
        }
        long valor = credor.saldoCentavos();
        String frase = devedor.nome() + " deve repassar " + Dinheiro.formatar(valor) + " a " + credor.nome() + ".";
        return new Acerto(saldos, devedor.nome(), credor.nome(), valor, frase);
    }
}
