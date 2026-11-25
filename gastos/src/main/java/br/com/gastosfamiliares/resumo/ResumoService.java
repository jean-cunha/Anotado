package br.com.gastosfamiliares.resumo;

import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.resumo.Acerto.SaldoPessoa;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Resumo mensal e acerto, sempre calculados na hora a partir das despesas
 * (nada é gravado, então editar ou excluir já reflete na próxima consulta).
 */
@Service
public class ResumoService {

    public record ValorPorPessoa(UUID pessoaId, String nome, long valorCentavos) {
    }

    public record ValorPorCategoria(short categoriaId, String nome, long valorCentavos) {
    }

    public record MesTotal(String mes, long casaCentavos, long pessoalCentavos) {
    }

    public record MaiorGasto(UUID id, String descricao, long valorCentavos, LocalDate dataCompra,
                             short categoriaId, String categoriaNome, String tipo) {
    }

    public record Resumo(String mes, long totalCentavos, long casaCentavos, long pessoalCentavos, int quantidade,
                         long totalMesAnteriorCentavos,
                         List<ValorPorPessoa> pessoalPorPessoa, List<ValorPorCategoria> porCategoria,
                         List<MesTotal> evolucao, List<MaiorGasto> maiores, Acerto acerto) {
    }

    /** Quantos meses o gráfico de evolução mostra (o mês consultado e os 5 anteriores). */
    static final int MESES_EVOLUCAO = 6;

    // Cada despesa conta uma vez: soma despesa.valor, nunca as parcelas
    static final String SQL_TOTAIS = """
            SELECT COALESCE(SUM(valor_centavos), 0)::bigint AS total,
                   COALESCE(SUM(valor_centavos) FILTER (WHERE tipo = 'CASA'), 0)::bigint AS casa,
                   COALESCE(SUM(valor_centavos) FILTER (WHERE tipo = 'PESSOAL'), 0)::bigint AS pessoal,
                   COUNT(*)::int AS quantidade
              FROM despesa
             WHERE familia_id = :familia AND data_compra >= :inicio AND data_compra < :fim
            """;

    static final String SQL_PESSOAL_POR_PESSOA = """
            SELECT p.id, p.nome, COALESCE(SUM(d.valor_centavos), 0)::bigint AS valor
              FROM pessoa p
              LEFT JOIN despesa d ON d.dono_id = p.id AND d.familia_id = :familia
                                 AND d.data_compra >= :inicio AND d.data_compra < :fim
             WHERE p.familia_id = :familia
             GROUP BY p.id, p.nome
             ORDER BY p.nome
            """;

    static final String SQL_POR_CATEGORIA = """
            SELECT c.id, c.nome, SUM(d.valor_centavos)::bigint AS valor
              FROM despesa d JOIN categoria c ON c.id = d.categoria_id
             WHERE d.familia_id = :familia AND d.data_compra >= :inicio AND d.data_compra < :fim
             GROUP BY c.id, c.nome
             ORDER BY valor DESC, c.id
            """;

    // Só despesas marcadas para divisão entram no acerto
    static final String SQL_ACERTO = """
            WITH divididas AS (
                SELECT id, pagador_id, valor_centavos FROM despesa
                 WHERE familia_id = :familia AND dividir
                   AND data_compra >= :inicio AND data_compra < :fim
            )
            SELECT p.id, p.nome,
                   COALESCE((SELECT SUM(valor_centavos) FROM divididas WHERE pagador_id = p.id), 0)::bigint AS pagou,
                   COALESCE((SELECT SUM(pa.valor_centavos) FROM parcela pa
                               JOIN divididas d ON d.id = pa.despesa_id
                              WHERE pa.pessoa_id = p.id), 0)::bigint AS cabia
              FROM pessoa p
             WHERE p.familia_id = :familia
             ORDER BY p.nome
            """;

    // Um ponto por mês, inclusive meses sem gasto (LEFT JOIN na série de meses)
    static final String SQL_EVOLUCAO = """
            SELECT to_char(m, 'YYYY-MM') AS mes,
                   COALESCE(SUM(d.valor_centavos) FILTER (WHERE d.tipo = 'CASA'), 0)::bigint AS casa,
                   COALESCE(SUM(d.valor_centavos) FILTER (WHERE d.tipo = 'PESSOAL'), 0)::bigint AS pessoal
              FROM generate_series(CAST(:primeiro AS date), CAST(:inicio AS date), interval '1 month') AS m
              LEFT JOIN despesa d ON d.familia_id = :familia
                                 AND d.data_compra >= m AND d.data_compra < m + interval '1 month'
             GROUP BY m
             ORDER BY m
            """;

    static final String SQL_MAIORES = """
            SELECT d.id, d.descricao, d.valor_centavos, d.data_compra, c.id AS categoria_id,
                   c.nome AS categoria_nome, d.tipo
              FROM despesa d JOIN categoria c ON c.id = d.categoria_id
             WHERE d.familia_id = :familia AND d.data_compra >= :inicio AND d.data_compra < :fim
             ORDER BY d.valor_centavos DESC, d.data_compra DESC
             LIMIT 5
            """;

    private final JdbcClient jdbc;

    public ResumoService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Resumo doMes(Usuario u, YearMonth mes) {
        UUID familia = u.familiaId();
        var inicio = mes.atDay(1);
        var fim = mes.plusMonths(1).atDay(1);

        long[] totais = totais(familia, inicio, fim);
        long[] anterior = totais(familia, mes.minusMonths(1).atDay(1), inicio);

        List<MesTotal> evolucao = jdbc.sql(SQL_EVOLUCAO)
                .param("familia", familia)
                .param("primeiro", mes.minusMonths(MESES_EVOLUCAO - 1).atDay(1))
                .param("inicio", inicio)
                .query((rs, i) -> new MesTotal(rs.getString("mes"), rs.getLong("casa"), rs.getLong("pessoal")))
                .list();

        List<MaiorGasto> maiores = jdbc.sql(SQL_MAIORES)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> new MaiorGasto(rs.getObject("id", UUID.class), rs.getString("descricao"),
                        rs.getLong("valor_centavos"), rs.getObject("data_compra", LocalDate.class),
                        rs.getShort("categoria_id"), rs.getString("categoria_nome"), rs.getString("tipo")))
                .list();

        List<ValorPorPessoa> pessoal = jdbc.sql(SQL_PESSOAL_POR_PESSOA)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> new ValorPorPessoa(rs.getObject("id", UUID.class), rs.getString("nome"),
                        rs.getLong("valor")))
                .list();

        List<ValorPorCategoria> categorias = jdbc.sql(SQL_POR_CATEGORIA)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> new ValorPorCategoria(rs.getShort("id"), rs.getString("nome"),
                        rs.getLong("valor")))
                .list();

        List<SaldoPessoa> saldos = jdbc.sql(SQL_ACERTO)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> SaldoPessoa.de(rs.getObject("id", UUID.class), rs.getString("nome"),
                        rs.getLong("pagou"), rs.getLong("cabia")))
                .list();

        return new Resumo(mes.toString(), totais[0], totais[1], totais[2], (int) totais[3], anterior[0],
                pessoal, categorias, evolucao, maiores, Acerto.de(saldos));
    }

    private long[] totais(UUID familia, LocalDate inicio, LocalDate fim) {
        return jdbc.sql(SQL_TOTAIS)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> new long[]{rs.getLong("total"), rs.getLong("casa"), rs.getLong("pessoal"),
                        rs.getInt("quantidade")})
                .single();
    }
}
