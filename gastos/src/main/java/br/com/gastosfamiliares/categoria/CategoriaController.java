package br.com.gastosfamiliares.categoria;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/categorias")
public class CategoriaController {

    public record Categoria(short id, String nome) {
    }

    private final JdbcClient jdbc;

    public CategoriaController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Categoria> listar() {
        return jdbc.sql("SELECT id, nome FROM categoria ORDER BY id")
                .query((rs, i) -> new Categoria(rs.getShort("id"), rs.getString("nome")))
                .list();
    }
}
