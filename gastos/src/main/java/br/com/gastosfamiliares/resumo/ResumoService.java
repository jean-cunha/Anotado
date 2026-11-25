package br.com.gastosfamiliares.resumo;

import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.resumo.Acerto.SaldoPessoa;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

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

    public record Resumo(String mes, long totalCentavos, long casaCentavos, long pessoalCentavos,
                         List<ValorPorPessoa> pessoalPorPessoa, List<ValorPorCategoria> porCategoria,
                         Acerto acerto) {
    }

    // Cada despesa conta uma vez: soma despesa.valor, nunca as parcelas
    static final String SQL_TOTAIS = """
            SELECT COALESCE(SUM(valor_centavos), 0)::bigint AS total,
                   COALESCE(SUM(valor_centavos) FILTER (WHERE tipo = 'CASA'), 0)::bigint AS casa,
                   COALESCE(SUM(valor_centavos) FILTER (WHERE tipo = 'PESSOAL'), 0)::bigint AS pessoal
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

    private final JdbcClient jdbc;

    public ResumoService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Resumo doMes(Usuario u, YearMonth mes) {
        UUID familia = u.familiaId();
        var inicio = mes.atDay(1);
        var fim = mes.plusMonths(1).atDay(1);

        long[] totais = jdbc.sql(SQL_TOTAIS)
                .param("familia", familia).param("inicio", inicio).param("fim", fim)
                .query((rs, i) -> new long[]{rs.getLong("total"), rs.getLong("casa"), rs.getLong("pessoal")})
                .single();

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

        return new Resumo(mes.toString(), totais[0], totais[1], totais[2], pessoal, categorias, Acerto.de(saldos));
    }
}
