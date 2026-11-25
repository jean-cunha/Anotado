package br.com.gastosfamiliares.pessoa;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PessoaRepository {

    public record Pessoa(UUID id, String nome) {
    }

    public record PessoaLogin(UUID id, UUID familiaId, String nome, String senhaHash) {
    }

    private final JdbcClient jdbc;

    public PessoaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Pessoa> daFamilia(UUID familiaId) {
        return jdbc.sql("""
                        SELECT id, nome FROM pessoa
                        WHERE familia_id = :familia
                        ORDER BY nome
                        """)
                .param("familia", familiaId)
                .query((rs, i) -> new Pessoa(rs.getObject("id", UUID.class), rs.getString("nome")))
                .list();
    }

    public Optional<PessoaLogin> porEmail(String email) {
        return jdbc.sql("""
                        SELECT id, familia_id, nome, senha_hash FROM pessoa
                        WHERE email = lower(:email)
                        """)
                .param("email", email.trim())
                .query((rs, i) -> new PessoaLogin(
                        rs.getObject("id", UUID.class),
                        rs.getObject("familia_id", UUID.class),
                        rs.getString("nome"),
                        rs.getString("senha_hash")))
                .optional();
    }

    public boolean existeEmail(String email) {
        return porEmail(email).isPresent();
    }

    public UUID criarFamilia(String nome) {
        return jdbc.sql("INSERT INTO familia (nome) VALUES (:nome) RETURNING id")
                .param("nome", nome)
                .query(UUID.class)
                .single();
    }

    public void criarPessoa(UUID familiaId, String nome, String email, String senhaHash) {
        jdbc.sql("""
                        INSERT INTO pessoa (familia_id, nome, email, senha_hash)
                        VALUES (:familia, :nome, lower(:email), :senha)
                        """)
                .param("familia", familiaId)
                .param("nome", nome)
                .param("email", email)
                .param("senha", senhaHash)
                .update();
    }
}
