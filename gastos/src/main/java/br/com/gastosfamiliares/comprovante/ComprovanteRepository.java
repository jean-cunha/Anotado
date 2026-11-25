package br.com.gastosfamiliares.comprovante;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ComprovanteRepository {

    /** Dados gravados de uma leitura (o que o OCR e o extrator acharam). */
    public record Lido(UUID id, UUID familiaId, String status, String hash, String texto, Long valorCentavos,
                       String confianca, List<String> conferencias, LocalDate data, String estabelecimento,
                       String cnpj, String chaveNfce, Short categoriaSugeridaId, String motivoSugestao) {
    }

    public record Duplicidade(UUID despesaId, String descricao, long valorCentavos, LocalDate dataCompra, String motivo) {
    }

    static final String SQL_INSERIR = """
            INSERT INTO comprovante (familia_id, enviado_por, imagem, tipo_imagem, hash_sha256, texto_ocr,
                                     valor_lido_centavos, confianca, conferencias, data_lida, estabelecimento_lido,
                                     cnpj_lido, chave_nfce, categoria_sugerida_id, motivo_sugestao, status)
            VALUES (:familia, :pessoa, :imagem, :tipo, :hash, :texto, :valor, :confianca, :conferencias, :data,
                    :estabelecimento, :cnpj, :chave, :categoria, :motivo, 'PENDENTE')
            RETURNING id
            """;

    static final String SQL_TROCAR_IMAGEM = """
            UPDATE comprovante
               SET imagem = :imagem, tipo_imagem = :tipo, hash_sha256 = :hash, texto_ocr = :texto,
                   valor_lido_centavos = :valor, confianca = :confianca, conferencias = :conferencias,
                   data_lida = :data, estabelecimento_lido = :estabelecimento, cnpj_lido = :cnpj, chave_nfce = :chave,
                   categoria_sugerida_id = :categoria, motivo_sugestao = :motivo
             WHERE id = :id AND familia_id = :familia AND status = 'PENDENTE'
            """;

    static final String SQL_BUSCAR = """
            SELECT id, familia_id, status, hash_sha256, texto_ocr, valor_lido_centavos, confianca, conferencias,
                   data_lida, estabelecimento_lido, cnpj_lido, chave_nfce, categoria_sugerida_id, motivo_sugestao
              FROM comprovante
             WHERE id = :id AND familia_id = :familia
            """;

    static final String SQL_IMAGEM = """
            SELECT imagem, tipo_imagem FROM comprovante WHERE id = :id AND familia_id = :familia AND imagem IS NOT NULL
            """;

    static final String SQL_CONFIRMAR = """
            UPDATE comprovante SET status = 'CONFIRMADO' WHERE id = :id AND familia_id = :familia AND status = 'PENDENTE'
            """;

    static final String SQL_DESCARTAR = """
            DELETE FROM comprovante WHERE id = :id AND familia_id = :familia AND status = 'PENDENTE'
            """;

    // Do sinal mais forte para o mais fraco. Parâmetro nulo não casa com nada (x = NULL é falso).
    static final String SQL_DUPLICIDADES = """
            SELECT d.id, d.descricao, d.valor_centavos, d.data_compra, 'MESMA_FOTO' AS motivo, 1 AS ordem
              FROM comprovante c JOIN despesa d ON d.comprovante_id = c.id
             WHERE c.familia_id = :familia AND c.hash_sha256 = CAST(:hash AS text) AND c.id <> :atual
            UNION ALL
            SELECT d.id, d.descricao, d.valor_centavos, d.data_compra, 'MESMA_NOTA', 2
              FROM comprovante c JOIN despesa d ON d.comprovante_id = c.id
             WHERE c.familia_id = :familia AND c.chave_nfce = CAST(:chave AS text) AND c.id <> :atual
            UNION ALL
            SELECT d.id, d.descricao, d.valor_centavos, d.data_compra, 'MESMA_COMPRA', 3
              FROM despesa d LEFT JOIN comprovante c ON c.id = d.comprovante_id
             WHERE d.familia_id = :familia
               AND d.valor_centavos = CAST(:valor AS bigint)
               AND d.data_compra = CAST(:data AS date)
               AND (CAST(:cnpj AS text) IS NULL OR c.cnpj_lido IS NULL OR c.cnpj_lido = CAST(:cnpj AS text))
               AND (c.id IS NULL OR c.id <> :atual)
             ORDER BY 6, 4 DESC
            """;

    static final String SQL_TERMOS = """
            SELECT categoria_id, termo FROM categoria_palavra ORDER BY categoria_id, termo
            """;

    static final String SQL_MEMORIA = """
            SELECT categoria_id FROM estabelecimento_categoria WHERE familia_id = :familia AND chave = :chave
            """;

    static final String SQL_LEMBRAR = """
            INSERT INTO estabelecimento_categoria (familia_id, chave, categoria_id, atualizado_em)
            VALUES (:familia, :chave, :categoria, now())
            ON CONFLICT (familia_id, chave) DO UPDATE SET categoria_id = EXCLUDED.categoria_id, atualizado_em = now()
            """;

    // Pendentes com mais de 24 horas: a pessoa desistiu sem tocar em Descartar
    static final String SQL_LIMPAR_PENDENTES = """
            DELETE FROM comprovante c
             WHERE c.status = 'PENDENTE' AND c.criado_em < now() - interval '24 hours'
               AND NOT EXISTS (SELECT 1 FROM despesa d WHERE d.comprovante_id = c.id)
            """;

    private final JdbcClient jdbc;

    public ComprovanteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID inserir(UUID familia, UUID pessoa, byte[] imagem, String tipo, String hash, String texto,
                       ExtratorComprovante.Leitura l, Short categoria, String motivo) {
        return comCampos(jdbc.sql(SQL_INSERIR), imagem, tipo, hash, texto, l, categoria, motivo)
                .param("familia", familia).param("pessoa", pessoa)
                .query(UUID.class).single();
    }

    public int trocarImagem(UUID id, UUID familia, byte[] imagem, String tipo, String hash, String texto,
                            ExtratorComprovante.Leitura l, Short categoria, String motivo) {
        return comCampos(jdbc.sql(SQL_TROCAR_IMAGEM), imagem, tipo, hash, texto, l, categoria, motivo)
                .param("id", id).param("familia", familia)
                .update();
    }

    private JdbcClient.StatementSpec comCampos(JdbcClient.StatementSpec spec, byte[] imagem, String tipo, String hash,
                                               String texto, ExtratorComprovante.Leitura l, Short categoria,
                                               String motivo) {
        return spec
                .param("imagem", imagem, Types.BINARY)
                .param("tipo", tipo)
                .param("hash", hash)
                .param("texto", texto, Types.VARCHAR)
                .param("valor", l.valorCentavos(), Types.BIGINT)
                .param("confianca", l.confianca().name())
                .param("conferencias", String.join("\n", l.conferencias()), Types.VARCHAR)
                .param("data", l.dataCompra(), Types.DATE)
                .param("estabelecimento", l.estabelecimento(), Types.VARCHAR)
                .param("cnpj", l.cnpj(), Types.CHAR)
                .param("chave", l.chaveNfce(), Types.CHAR)
                .param("categoria", categoria, Types.SMALLINT)
                .param("motivo", motivo, Types.VARCHAR);
    }

    public Optional<Lido> buscar(UUID id, UUID familia) {
        return jdbc.sql(SQL_BUSCAR).param("id", id).param("familia", familia)
                .query((rs, i) -> {
                    long valor = rs.getLong("valor_lido_centavos");
                    Long valorLido = rs.wasNull() ? null : valor;
                    short cat = rs.getShort("categoria_sugerida_id");
                    Short categoria = rs.wasNull() ? null : cat;
                    String conf = rs.getString("conferencias");
                    String cnpj = rs.getString("cnpj_lido");
                    String chave = rs.getString("chave_nfce");
                    return new Lido(rs.getObject("id", UUID.class), rs.getObject("familia_id", UUID.class),
                            rs.getString("status"), rs.getString("hash_sha256"), rs.getString("texto_ocr"), valorLido,
                            rs.getString("confianca"),
                            conf == null || conf.isBlank() ? List.of() : List.of(conf.split("\n")),
                            rs.getObject("data_lida", LocalDate.class), rs.getString("estabelecimento_lido"),
                            cnpj == null ? null : cnpj.trim(), chave == null ? null : chave.trim(),
                            categoria, rs.getString("motivo_sugestao"));
                })
                .optional();
    }

    public record ImagemSalva(byte[] bytes, String tipo) {
    }

    public Optional<ImagemSalva> imagem(UUID id, UUID familia) {
        return jdbc.sql(SQL_IMAGEM).param("id", id).param("familia", familia)
                .query((rs, i) -> new ImagemSalva(rs.getBytes("imagem"), rs.getString("tipo_imagem")))
                .optional();
    }

    public int confirmar(UUID id, UUID familia) {
        return jdbc.sql(SQL_CONFIRMAR).param("id", id).param("familia", familia).update();
    }

    public int descartar(UUID id, UUID familia) {
        return jdbc.sql(SQL_DESCARTAR).param("id", id).param("familia", familia).update();
    }

    /** Uma linha por despesa parecida, com o motivo mais forte. */
    public List<Duplicidade> duplicidades(UUID familia, UUID atual, String hash, String chave, Long valor,
                                          LocalDate data, String cnpj) {
        List<Duplicidade> todas = jdbc.sql(SQL_DUPLICIDADES)
                .param("familia", familia).param("atual", atual)
                .param("hash", hash, Types.VARCHAR).param("chave", chave, Types.VARCHAR)
                .param("valor", valor, Types.BIGINT).param("data", data, Types.DATE).param("cnpj", cnpj, Types.VARCHAR)
                .query((rs, i) -> new Duplicidade(rs.getObject("id", UUID.class), rs.getString("descricao"),
                        rs.getLong("valor_centavos"), rs.getObject("data_compra", LocalDate.class), rs.getString("motivo")))
                .list();
        Map<UUID, Duplicidade> unicas = new LinkedHashMap<>();
        todas.forEach(d -> unicas.putIfAbsent(d.despesaId(), d));
        return new ArrayList<>(unicas.values());
    }

    public Map<Short, List<String>> termosPorCategoria() {
        Map<Short, List<String>> termos = new LinkedHashMap<>();
        jdbc.sql(SQL_TERMOS).query(rs -> {
            termos.computeIfAbsent(rs.getShort("categoria_id"), k -> new ArrayList<>()).add(rs.getString("termo"));
        });
        return termos;
    }

    public Optional<Short> memoria(UUID familia, String chave) {
        return jdbc.sql(SQL_MEMORIA).param("familia", familia).param("chave", chave).query(Short.class).optional();
    }

    public void lembrar(UUID familia, String chave, short categoria) {
        jdbc.sql(SQL_LEMBRAR).param("familia", familia).param("chave", chave).param("categoria", categoria).update();
    }

    public int limparPendentes() {
        return jdbc.sql(SQL_LIMPAR_PENDENTES).update();
    }
}
