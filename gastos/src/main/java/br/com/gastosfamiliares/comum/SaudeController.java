package br.com.gastosfamiliares.comum;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** O Railway só troca a versão no ar quando a nova responde aqui (banco incluso). */
@RestController
public class SaudeController {

    private final JdbcClient jdbc;

    public SaudeController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/saude")
    public Map<String, String> saude() {
        jdbc.sql("SELECT 1").query(Integer.class).single();
        return Map.of("status", "ok");
    }
}
