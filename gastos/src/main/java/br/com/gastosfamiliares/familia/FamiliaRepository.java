package br.com.gastosfamiliares.familia;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class FamiliaRepository {

    public record Familia(UUID id, String nome, String codigoConvite) {
    }

    static final String SQL_CRIAR = """
            INSERT INTO familia (nome, codigo_convite) VALUES (:nome, :codigo) RETURNING id
            """;

    // FOR UPDATE: duas pessoas usando o mesmo código ao mesmo tempo não passam juntas do limite
    static final String SQL_POR_CODIGO_TRAVANDO = """
            SELECT id, nome, codigo_convite FROM familia WHERE codigo_convite = :codigo FOR UPDATE
            """;

    static final String SQL_POR_CODIGO = """
            SELECT id, nome, codigo_convite FROM familia WHERE codigo_convite = :codigo
            """;

    static final String SQL_POR_ID = """
            SELECT id, nome, codigo_convite FROM familia WHERE id = :id
            """;

    static final String SQL_CONTAR_MEMBROS = """
            SELECT COUNT(*) FROM pessoa WHERE familia_id = :familia
            """;

    static final String SQL_CODIGO_EXISTE = """
            SELECT EXISTS (SELECT 1 FROM familia WHERE codigo_convite = :codigo)
            """;

    static final String SQL_TROCAR_CODIGO = """
            UPDATE familia SET codigo_convite = :codigo WHERE id = :id
            """;

    private final JdbcClient jdbc;

    public FamiliaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID criar(String nome, String codigo) {
        return jdbc.sql(SQL_CRIAR).param("nome", nome).param("codigo", codigo).query(UUID.class).single();
    }

    public Optional<Familia> porCodigoTravando(String codigo) {
        return jdbc.sql(SQL_POR_CODIGO_TRAVANDO).param("codigo", codigo).query(this::mapear).optional();
    }

    public Optional<Familia> porCodigo(String codigo) {
        return jdbc.sql(SQL_POR_CODIGO).param("codigo", codigo).query(this::mapear).optional();
    }

    public Familia porId(UUID id) {
        return jdbc.sql(SQL_POR_ID).param("id", id).query(this::mapear).single();
    }

    public int contarMembros(UUID familiaId) {
        return jdbc.sql(SQL_CONTAR_MEMBROS).param("familia", familiaId).query(Integer.class).single();
    }

    public boolean codigoExiste(String codigo) {
        return jdbc.sql(SQL_CODIGO_EXISTE).param("codigo", codigo).query(Boolean.class).single();
    }

    public void trocarCodigo(UUID familiaId, String codigo) {
        jdbc.sql(SQL_TROCAR_CODIGO).param("id", familiaId).param("codigo", codigo).update();
    }

    /** Gera um código que ainda não está em uso. */
    public String novoCodigoLivre() {
        for (int i = 0; i < 20; i++) {
            String codigo = CodigoConvite.gerar();
            if (!codigoExiste(codigo)) {
                return codigo;
            }
        }
        throw new IllegalStateException("Não foi possível gerar um código de convite livre.");
    }

    private Familia mapear(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Familia(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("codigo_convite"));
    }
}
