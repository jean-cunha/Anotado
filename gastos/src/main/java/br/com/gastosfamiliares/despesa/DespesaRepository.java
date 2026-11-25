package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.despesa.DespesaResponse.ParcelaResponse;
import br.com.gastosfamiliares.despesa.DivisorParcelas.Parcela;
import br.com.gastosfamiliares.despesa.RegrasDespesa.Plano;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Todo SQL de despesas. Toda consulta filtra por familia_id, que vem do token:
 * um id de outra família simplesmente não é encontrado (404).
 */
@Repository
public class DespesaRepository {

    static final String SQL_INSERIR = """
            INSERT INTO despesa (familia_id, descricao, valor_centavos, data_compra, categoria_id, tipo,
                                 dividir, modo_divisao, pagador_id, dono_id, estabelecimento, origem,
                                 comprovante_id, criado_por)
            VALUES (:familia, :descricao, :valor, :data, :categoria, :tipo,
                    :dividir, :modo, :pagador, :dono, :estabelecimento, :origem, :comprovante, :autor)
            RETURNING id
            """;

    static final String SQL_INSERIR_PARCELA = """
            INSERT INTO parcela (despesa_id, pessoa_id, percentual, valor_centavos)
            VALUES (:despesa, :pessoa, :percentual, :valor)
            """;

    static final String SQL_ATUALIZAR = """
            UPDATE despesa
               SET descricao = :descricao, valor_centavos = :valor, data_compra = :data,
                   categoria_id = :categoria, tipo = :tipo, dividir = :dividir, modo_divisao = :modo,
                   pagador_id = :pagador, dono_id = :dono, estabelecimento = :estabelecimento,
                   atualizado_em = now()
             WHERE id = :id AND familia_id = :familia
            """;

    static final String SQL_APAGAR_PARCELAS = """
            DELETE FROM parcela WHERE despesa_id = :id
            """;

    static final String SQL_EXCLUIR = """
            DELETE FROM despesa WHERE id = :id AND familia_id = :familia
            """;

    static final String SQL_SELECT = """
            SELECT d.id, d.descricao, d.valor_centavos, d.data_compra, d.categoria_id, c.nome AS categoria_nome,
                   d.tipo, d.dividir, d.modo_divisao, d.pagador_id, pg.nome AS pagador_nome,
                   d.dono_id, dn.nome AS dono_nome, d.estabelecimento, d.origem, d.comprovante_id, d.criado_em,
                   COALESCE((SELECT json_agg(json_build_object(
                                     'pessoaId', pa.pessoa_id, 'nome', pp.nome,
                                     'percentual', pa.percentual, 'valorCentavos', pa.valor_centavos)
                                     ORDER BY pp.nome)
                               FROM parcela pa JOIN pessoa pp ON pp.id = pa.pessoa_id
                              WHERE pa.despesa_id = d.id), '[]'::json) AS parcelas
              FROM despesa d
              JOIN categoria c ON c.id = d.categoria_id
              JOIN pessoa pg ON pg.id = d.pagador_id
              LEFT JOIN pessoa dn ON dn.id = d.dono_id
             WHERE d.familia_id = :familia
            """;

    static final String SQL_COMPROVANTE_DA_DESPESA = """
            SELECT comprovante_id FROM despesa WHERE id = :id AND familia_id = :familia AND comprovante_id IS NOT NULL
            """;

    static final String SQL_APAGAR_COMPROVANTE = """
            DELETE FROM comprovante WHERE id = :id AND familia_id = :familia
            """;

    static final String SQL_FILTRO_ID = " AND d.id = :id";
    static final String SQL_FILTRO_MES = " AND d.data_compra >= :inicio AND d.data_compra < :fim";
    static final String SQL_FILTRO_CATEGORIA = " AND d.categoria_id = :categoria";
    static final String SQL_FILTRO_TIPO = " AND d.tipo = :tipo";
    static final String SQL_ORDEM = " ORDER BY d.data_compra DESC, d.criado_em DESC";

    private static final TypeReference<List<ParcelaResponse>> LISTA_PARCELAS = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public DespesaRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public UUID inserir(UUID familiaId, UUID autorId, DespesaRequest r, Plano p) {
        return inserir(familiaId, autorId, r, p, null);
    }

    /** comprovanteId != null: lançamento que veio de foto (origem FOTO). */
    public UUID inserir(UUID familiaId, UUID autorId, DespesaRequest r, Plano p, UUID comprovanteId) {
        return comCampos(jdbc.sql(SQL_INSERIR), r, p)
                .param("familia", familiaId)
                .param("autor", autorId)
                .param("origem", comprovanteId == null ? "MANUAL" : "FOTO")
                .param("comprovante", comprovanteId, Types.OTHER)
                .query(UUID.class)
                .single();
    }

    public Optional<UUID> comprovanteDa(UUID despesaId, UUID familiaId) {
        return jdbc.sql(SQL_COMPROVANTE_DA_DESPESA).param("id", despesaId).param("familia", familiaId)
                .query(UUID.class).optional();
    }

    public void apagarComprovante(UUID comprovanteId, UUID familiaId) {
        jdbc.sql(SQL_APAGAR_COMPROVANTE).param("id", comprovanteId).param("familia", familiaId).update();
    }

    public int atualizar(UUID id, UUID familiaId, DespesaRequest r, Plano p) {
        return comCampos(jdbc.sql(SQL_ATUALIZAR), r, p)
                .param("id", id)
                .param("familia", familiaId)
                .update();
    }

    public void substituirParcelas(UUID despesaId, List<Parcela> parcelas) {
        jdbc.sql(SQL_APAGAR_PARCELAS).param("id", despesaId).update();
        for (Parcela parcela : parcelas) {
            jdbc.sql(SQL_INSERIR_PARCELA)
                    .param("despesa", despesaId)
                    .param("pessoa", parcela.pessoaId())
                    .param("percentual", BigDecimal.valueOf(parcela.pontosBase(), 2))
                    .param("valor", parcela.valorCentavos())
                    .update();
        }
    }

    public int excluir(UUID id, UUID familiaId) {
        return jdbc.sql(SQL_EXCLUIR).param("id", id).param("familia", familiaId).update();
    }

    public Optional<DespesaResponse> buscar(UUID id, UUID familiaId) {
        return jdbc.sql(SQL_SELECT + SQL_FILTRO_ID)
                .param("familia", familiaId)
                .param("id", id)
                .query(mapper())
                .optional();
    }

    public List<DespesaResponse> listar(UUID familiaId, YearMonth mes, Short categoriaId, TipoDespesa tipo) {
        StringBuilder sql = new StringBuilder(SQL_SELECT).append(SQL_FILTRO_MES);
        if (categoriaId != null) {
            sql.append(SQL_FILTRO_CATEGORIA);
        }
        if (tipo != null) {
            sql.append(SQL_FILTRO_TIPO);
        }
        sql.append(SQL_ORDEM);

        var consulta = jdbc.sql(sql.toString())
                .param("familia", familiaId)
                .param("inicio", mes.atDay(1))
                .param("fim", mes.plusMonths(1).atDay(1));
        if (categoriaId != null) {
            consulta = consulta.param("categoria", categoriaId);
        }
        if (tipo != null) {
            consulta = consulta.param("tipo", tipo.name());
        }
        return consulta.query(mapper()).list();
    }

    public boolean categoriaExiste(short categoriaId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM categoria WHERE id = :id)")
                .param("id", categoriaId)
                .query(Boolean.class)
                .single();
    }

    /** Campos comuns ao INSERT e ao UPDATE. Nulos vão com tipo explícito para o driver. */
    private JdbcClient.StatementSpec comCampos(JdbcClient.StatementSpec spec, DespesaRequest r, Plano p) {
        String estabelecimento = r.estabelecimento() == null || r.estabelecimento().isBlank()
                ? null : r.estabelecimento().trim();
        return spec
                .param("descricao", r.descricao().trim())
                .param("valor", r.valorCentavos())
                .param("data", r.dataCompra())
                .param("categoria", r.categoriaId())
                .param("tipo", r.tipo().name())
                .param("dividir", p.dividir())
                .param("modo", p.modo() == null ? null : p.modo().name(), Types.VARCHAR)
                .param("pagador", r.pagadorId())
                .param("dono", p.donoId(), Types.OTHER)
                .param("estabelecimento", estabelecimento, Types.VARCHAR);
    }

    private RowMapper<DespesaResponse> mapper() {
        return (rs, i) -> {
            String modo = rs.getString("modo_divisao");
            return new DespesaResponse(
                    rs.getObject("id", UUID.class),
                    rs.getString("descricao"),
                    rs.getLong("valor_centavos"),
                    rs.getObject("data_compra", LocalDate.class),
                    rs.getShort("categoria_id"),
                    rs.getString("categoria_nome"),
                    TipoDespesa.valueOf(rs.getString("tipo")),
                    rs.getBoolean("dividir"),
                    modo == null ? null : ModoDivisao.valueOf(modo),
                    rs.getObject("pagador_id", UUID.class),
                    rs.getString("pagador_nome"),
                    rs.getObject("dono_id", UUID.class),
                    rs.getString("dono_nome"),
                    rs.getString("estabelecimento"),
                    rs.getString("origem"),
                    rs.getObject("comprovante_id", UUID.class),
                    rs.getObject("criado_em", OffsetDateTime.class),
                    lerParcelas(rs.getString("parcelas")));
        };
    }

    private List<ParcelaResponse> lerParcelas(String texto) {
        try {
            return json.readValue(texto, LISTA_PARCELAS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Parcelas em formato inesperado", e);
        }
    }
}
