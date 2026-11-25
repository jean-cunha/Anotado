package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.comum.Erros.RegraException;
import br.com.gastosfamiliares.despesa.DivisorParcelas.Cota;
import br.com.gastosfamiliares.despesa.DivisorParcelas.Parcela;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regras de negócio de um lançamento, sem banco e sem Spring (testáveis com JUnit puro).
 * Recebe o pedido e as pessoas da família e devolve o que deve ser gravado.
 */
public final class RegrasDespesa {

    private static final BigDecimal CEM = new BigDecimal("100");

    /** O que vai para o banco depois de validado. */
    public record Plano(UUID donoId, boolean dividir, ModoDivisao modo, List<Parcela> parcelas) {
    }

    private RegrasDespesa() {
    }

    public static Plano validar(DespesaRequest r, List<UUID> membrosDaFamilia, LocalDate hoje) {
        if (r.dataCompra().isAfter(hoje)) {
            throw new RegraException("A data da compra não pode ser futura.");
        }
        if (!membrosDaFamilia.contains(r.pagadorId())) {
            throw new RegraException("Quem pagou precisa ser da família.");
        }

        if (r.tipo() == TipoDespesa.PESSOAL) {
            if (r.donoId() == null) {
                throw new RegraException("Informe de quem é a despesa pessoal.");
            }
            if (!membrosDaFamilia.contains(r.donoId())) {
                throw new RegraException("O dono da despesa precisa ser da família.");
            }
            if (r.dividir()) {
                throw new RegraException("Despesa pessoal não pode ser dividida.");
            }
            return new Plano(r.donoId(), false, null, List.of());
        }

        // Despesa da casa
        if (r.donoId() != null) {
            throw new RegraException("Despesa da casa não tem dono; marque como pessoal se for de alguém.");
        }
        if (!r.dividir()) {
            return new Plano(null, false, null, List.of());
        }
        if (membrosDaFamilia.size() != 2) {
            throw new RegraException("A divisão funciona para famílias com exatamente duas pessoas.");
        }
        if (r.modoDivisao() == null) {
            throw new RegraException("Escolha o modo de divisão.");
        }

        List<Cota> cotas = r.modoDivisao() == ModoDivisao.IGUAL
                ? membrosDaFamilia.stream().map(id -> new Cota(id, DivisorParcelas.TOTAL_PONTOS / 2)).toList()
                : cotasPercentuais(r.percentuais(), membrosDaFamilia);

        return new Plano(null, true, r.modoDivisao(),
                DivisorParcelas.dividir(r.valorCentavos(), cotas, r.pagadorId()));
    }

    private static List<Cota> cotasPercentuais(Map<UUID, BigDecimal> percentuais, List<UUID> membros) {
        if (percentuais == null || percentuais.size() != membros.size()
                || !percentuais.keySet().containsAll(membros)) {
            throw new RegraException("Informe o percentual de cada pessoa.");
        }
        BigDecimal soma = BigDecimal.ZERO;
        List<Cota> cotas = new ArrayList<>();
        for (UUID id : membros) {
            BigDecimal pct = percentuais.get(id);
            if (pct == null || pct.signum() <= 0 || pct.compareTo(CEM) >= 0) {
                throw new RegraException("Cada percentual precisa ficar entre 0% e 100%.");
            }
            if (pct.stripTrailingZeros().scale() > 2) {
                throw new RegraException("Use no máximo duas casas decimais no percentual.");
            }
            soma = soma.add(pct);
            cotas.add(new Cota(id, pct.movePointRight(2).intValueExact()));
        }
        if (soma.compareTo(CEM) != 0) {
            throw new RegraException("Os percentuais devem somar 100%.");
        }
        return cotas;
    }
}
