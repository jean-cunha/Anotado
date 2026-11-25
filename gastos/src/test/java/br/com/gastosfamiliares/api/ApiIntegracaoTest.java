package br.com.gastosfamiliares.api;

import br.com.gastosfamiliares.config.DadosTesteSeeder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes de ponta a ponta da API contra um PostgreSQL de verdade (o mesmo schema do Flyway).
 * Banco: TEST_DB_URL / TEST_DB_USER / TEST_DB_PASSWORD (padrão: localhost:5432/gastos_test).
 * Cada teste começa com o banco vazio e as contas Ana, Bruno e Carla.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegracaoTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    DadosTesteSeeder seeder;

    UUID ana;
    UUID bruno;
    String tokenAna;
    String tokenBruno;
    String tokenCarla;

    @BeforeEach
    void preparar() throws Exception {
        jdbc.sql("TRUNCATE parcela, despesa, comprovante, estabelecimento_categoria, pessoa, familia CASCADE").update();
        seeder.garantirContas();
        ana = idDe("ana@teste.com");
        bruno = idDe("bruno@teste.com");
        tokenAna = login("ana@teste.com");
        tokenBruno = login("bruno@teste.com");
        tokenCarla = login("carla@teste.com");
    }

    // ---------- Acesso ----------

    @Test
    @DisplayName("Senha errada devolve 401")
    void senhaErrada() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@teste.com\",\"senha\":\"errada\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.erro").value("E-mail ou senha inválidos."));
    }

    @Test
    @DisplayName("Sem token, a API devolve 401")
    void semToken() throws Exception {
        mvc.perform(get("/api/despesas").param("mes", "2026-03")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("T18: Carla (outra família) não vê, não edita e não exclui despesa de Ana")
    void isolamento() throws Exception {
        String id = criar(tokenAna, casa("Supermercado", 20000, "2026-03-10", 1, ana, true));

        mvc.perform(get("/api/despesas/" + id).header("Authorization", "Bearer " + tokenCarla))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/despesas/" + id).header("Authorization", "Bearer " + tokenCarla)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(casa("Invasão", 100, "2026-03-10", 1, ana, false))))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/despesas/" + id).header("Authorization", "Bearer " + tokenCarla))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/despesas").param("mes", "2026-03").header("Authorization", "Bearer " + tokenCarla))
                .andExpect(jsonPath("$.length()").value(0));
        // Bruno, da mesma família, vê
        mvc.perform(get("/api/despesas/" + id).header("Authorization", "Bearer " + tokenBruno))
                .andExpect(status().isOk());
    }

    // ---------- Caso de apresentação ----------

    @Test
    @DisplayName("T15: caso Ana e Bruno -> R$ 340,00 no mês e Bruno repassa R$ 60,00 a Ana")
    void casoAnaBruno() throws Exception {
        lancarCasoDoEnunciado();

        mvc.perform(get("/api/resumo").param("mes", "2026-03").header("Authorization", "Bearer " + tokenAna))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCentavos").value(34000))
                .andExpect(jsonPath("$.casaCentavos").value(28000))
                .andExpect(jsonPath("$.pessoalCentavos").value(6000))
                .andExpect(jsonPath("$.pessoalPorPessoa[?(@.nome == 'Ana')].valorCentavos").value(6000))
                .andExpect(jsonPath("$.pessoalPorPessoa[?(@.nome == 'Bruno')].valorCentavos").value(0))
                .andExpect(jsonPath("$.acerto.devedor").value("Bruno"))
                .andExpect(jsonPath("$.acerto.credor").value("Ana"))
                .andExpect(jsonPath("$.acerto.valorCentavos").value(6000))
                .andExpect(jsonPath("$.acerto.frase").value("Bruno deve repassar R$ 60,00 a Ana."));
    }

    @Test
    @DisplayName("T16: editar o supermercado para R$ 300,00 atualiza total e acerto")
    void edicaoAtualizaResumo() throws Exception {
        String[] ids = lancarCasoDoEnunciado();
        mvc.perform(put("/api/despesas/" + ids[0]).header("Authorization", "Bearer " + tokenAna)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(casa("Supermercado", 30000, "2026-03-10", 1, ana, true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcelas[0].valorCentavos").value(15000));

        resumo("2026-03")
                .andExpect(jsonPath("$.totalCentavos").value(44000))
                .andExpect(jsonPath("$.acerto.frase").value("Bruno deve repassar R$ 110,00 a Ana."));
    }

    @Test
    @DisplayName("T17: excluir a internet atualiza total e acerto")
    void exclusaoAtualizaResumo() throws Exception {
        String[] ids = lancarCasoDoEnunciado();
        mvc.perform(delete("/api/despesas/" + ids[1]).header("Authorization", "Bearer " + tokenBruno))
                .andExpect(status().isNoContent());

        resumo("2026-03")
                .andExpect(jsonPath("$.totalCentavos").value(26000))
                .andExpect(jsonPath("$.acerto.frase").value("Bruno deve repassar R$ 100,00 a Ana."));
    }

    // ---------- Regras ----------

    @Test
    @DisplayName("T14: compra de 31/03 cadastrada em 02/04 aparece em março e não em abril")
    void mesPelaDataDaCompra() throws Exception {
        String id = criar(tokenAna, pessoal("Compra pessoal", 6000, "2026-03-31", 5, ana, ana));
        jdbc.sql("UPDATE despesa SET criado_em = '2026-04-02 10:00-03' WHERE id = :id")
                .param("id", UUID.fromString(id)).update();

        mvc.perform(get("/api/despesas").param("mes", "2026-03").header("Authorization", "Bearer " + tokenAna))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].dataCompra").value("2026-03-31"));
        mvc.perform(get("/api/despesas").param("mes", "2026-04").header("Authorization", "Bearer " + tokenAna))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("T10 pela API: R$ 99,99 meio a meio pago por Ana grava 50,00 e 49,99")
    void centavoPelaApi() throws Exception {
        String id = criar(tokenAna, casa("Conta de luz", 9999, "2026-03-20", 2, ana, true));
        JsonNode d = json.readTree(mvc.perform(get("/api/despesas/" + id)
                .header("Authorization", "Bearer " + tokenAna)).andReturn().getResponse().getContentAsString());
        long parcelaAna = 0;
        long parcelaBruno = 0;
        for (JsonNode p : d.get("parcelas")) {
            if (p.get("nome").asText().equals("Ana")) {
                parcelaAna = p.get("valorCentavos").asLong();
            } else {
                parcelaBruno = p.get("valorCentavos").asLong();
            }
        }
        assertEquals(5000, parcelaAna);
        assertEquals(4999, parcelaBruno);
    }

    @Test
    @DisplayName("T13 pela API: percentuais 60% / 30% devolvem 400 com a mensagem")
    void percentualInvalido() throws Exception {
        Map<String, Object> pedido = casa("Aluguel", 100000, "2026-03-05", 2, ana, true);
        pedido.put("modoDivisao", "PERCENTUAL");
        pedido.put("percentuais", Map.of(ana.toString(), 60, bruno.toString(), 30));
        enviar(tokenAna, pedido)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Os percentuais devem somar 100%."));
    }

    @Test
    @DisplayName("Valor zero e despesa pessoal sem dono são recusados")
    void validacoes() throws Exception {
        enviar(tokenAna, casa("Nada", 0, "2026-03-05", 6, ana, false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("O valor precisa ser maior que zero."));
        enviar(tokenAna, pessoal("Sem dono", 1000, "2026-03-05", 6, ana, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Informe de quem é a despesa pessoal."));
    }

    @Test
    @DisplayName("Filtros por categoria e por tipo")
    void filtros() throws Exception {
        lancarCasoDoEnunciado();
        mvc.perform(get("/api/despesas").param("mes", "2026-03").param("categoriaId", "1")
                        .header("Authorization", "Bearer " + tokenAna))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].descricao").value("Supermercado"));
        mvc.perform(get("/api/despesas").param("mes", "2026-03").param("tipo", "PESSOAL")
                        .header("Authorization", "Bearer " + tokenAna))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].donoNome").value("Ana"));
        mvc.perform(get("/api/despesas").param("mes", "2026-03").param("tipo", "CASA")
                        .header("Authorization", "Bearer " + tokenAna))
                .andExpect(jsonPath("$.length()").value(2));
    }

    // ---------- Cadastro e famílias ----------

    @Test
    @DisplayName("Cadastro cria família; a segunda pessoa entra pelo código; a terceira é recusada")
    void cadastroEConvite() throws Exception {
        JsonNode dani = cadastrar("Dani", "dani@casa.com", "senha-forte-1", "Casa da Dani", null)
                .andExpect(status().isCreated()).andReturnJson();
        String tokenDani = dani.get("token").asText();
        String codigo = json.readTree(mvc.perform(get("/api/familia").header("Authorization", "Bearer " + tokenDani))
                .andExpect(jsonPath("$.nome").value("Casa da Dani"))
                .andExpect(jsonPath("$.completa").value(false))
                .andExpect(jsonPath("$.membros.length()").value(1))
                .andReturn().getResponse().getContentAsString()).get("codigoConvite").asText();

        // Convite público mostra o nome da família
        mvc.perform(get("/api/convites/" + codigo.toLowerCase()))
                .andExpect(jsonPath("$.nomeFamilia").value("Casa da Dani"))
                .andExpect(jsonPath("$.temVaga").value(true));

        JsonNode edu = cadastrar("Edu", "edu@casa.com", "senha-forte-2", null, codigo.toLowerCase())
                .andExpect(status().isCreated()).andReturnJson();
        assertEquals(dani.get("familiaId").asText(), edu.get("familiaId").asText());

        mvc.perform(get("/api/familia").header("Authorization", "Bearer " + tokenDani))
                .andExpect(jsonPath("$.completa").value(true))
                .andExpect(jsonPath("$.membros.length()").value(2));

        cadastrar("Fabi", "fabi@casa.com", "senha-forte-3", null, codigo)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Esta família já tem duas pessoas."));
    }

    @Test
    @DisplayName("Cadastro recusa e-mail repetido, senha curta, código inválido e família sem nome")
    void cadastroRecusas() throws Exception {
        cadastrar("Outra Ana", "ANA@teste.com", "senha-forte-1", "X", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Já existe uma conta com este e-mail."));
        cadastrar("Gil", "gil@casa.com", "curta", "X", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("A senha precisa ter entre 8 e 72 caracteres."));
        cadastrar("Gil", "gil@casa.com", "senha-forte-1", null, "ZZZZZZ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Código de convite inválido. Confira com quem te convidou."));
        cadastrar("Gil", "gil@casa.com", "senha-forte-1", "  ", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Dê um nome para a família ou use um código de convite."));
    }

    @Test
    @DisplayName("Gerar novo código invalida o antigo")
    void novoCodigo() throws Exception {
        String tokenDani = cadastrar("Dani", "dani@casa.com", "senha-forte-1", "Casa da Dani", null)
                .andReturnJson().get("token").asText();
        String antigo = json.readTree(mvc.perform(get("/api/familia").header("Authorization", "Bearer " + tokenDani))
                .andReturn().getResponse().getContentAsString()).get("codigoConvite").asText();
        String novo = json.readTree(mvc.perform(post("/api/familia/novo-codigo")
                        .header("Authorization", "Bearer " + tokenDani))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("codigoConvite").asText();
        org.junit.jupiter.api.Assertions.assertNotEquals(antigo, novo);
        mvc.perform(get("/api/convites/" + antigo)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/convites/" + novo)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Família com uma pessoa só não pode dividir despesa")
    void familiaSozinhaNaoDivide() throws Exception {
        JsonNode dani = cadastrar("Dani", "dani@casa.com", "senha-forte-1", "Casa da Dani", null).andReturnJson();
        Map<String, Object> pedido = casa("Mercado", 1000, "2026-03-10", 1,
                UUID.fromString(dani.get("pessoaId").asText()), true);
        enviar(dani.get("token").asText(), pedido)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("A divisão funciona para famílias com exatamente duas pessoas."));
    }

    @Test
    @DisplayName("Depois de 5 senhas erradas, o login daquele e-mail responde 429")
    void limiteDeTentativas() throws Exception {
        cadastrar("Hugo", "hugo@casa.com", "senha-forte-1", "Casa do Hugo", null).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"hugo@casa.com\",\"senha\":\"errada\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"hugo@casa.com\",\"senha\":\"senha-forte-1\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Resumo traz mês anterior, 6 meses de evolução e os maiores gastos")
    void resumoCompleto() throws Exception {
        lancarCasoDoEnunciado();
        criar(tokenAna, casa("Aluguel de fevereiro", 50000, "2026-02-05", 2, ana, true));
        resumo("2026-03")
                .andExpect(jsonPath("$.quantidade").value(3))
                .andExpect(jsonPath("$.totalMesAnteriorCentavos").value(50000))
                .andExpect(jsonPath("$.evolucao.length()").value(6))
                .andExpect(jsonPath("$.evolucao[0].mes").value("2025-10"))
                .andExpect(jsonPath("$.evolucao[4].casaCentavos").value(50000))
                .andExpect(jsonPath("$.evolucao[5].casaCentavos").value(28000))
                .andExpect(jsonPath("$.evolucao[5].pessoalCentavos").value(6000))
                .andExpect(jsonPath("$.maiores[0].descricao").value("Supermercado"))
                .andExpect(jsonPath("$.maiores.length()").value(3));
    }

    @Test
    @DisplayName("Healthcheck responde sem login")
    void saude() throws Exception {
        mvc.perform(get("/api/saude")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
    }

    // ---------- Apoio ----------

    /** Envia o cadastro e devolve o resultado para conferir. */
    Resposta cadastrar(String nome, String email, String senha, String nomeFamilia, String codigo) throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("nome", nome);
        m.put("email", email);
        m.put("senha", senha);
        m.put("nomeFamilia", nomeFamilia);
        m.put("codigoConvite", codigo);
        return new Resposta(mvc.perform(post("/api/auth/cadastro").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(m))));
    }

    /** ResultActions com um atalho para ler o corpo como JSON. */
    class Resposta {
        final ResultActions acoes;

        Resposta(ResultActions acoes) {
            this.acoes = acoes;
        }

        Resposta andExpect(org.springframework.test.web.servlet.ResultMatcher m) throws Exception {
            acoes.andExpect(m);
            return this;
        }

        JsonNode andReturnJson() throws Exception {
            return json.readTree(acoes.andReturn().getResponse().getContentAsString());
        }
    }


    /** Devolve {id do supermercado, id da internet, id da compra pessoal}. */
    String[] lancarCasoDoEnunciado() throws Exception {
        String mercado = criar(tokenAna, casa("Supermercado", 20000, "2026-03-10", 1, ana, true));
        String internet = criar(tokenBruno, casa("Internet", 8000, "2026-03-15", 2, bruno, true));
        String pessoal = criar(tokenAna, pessoal("Compra pessoal", 6000, "2026-03-31", 5, ana, ana));
        return new String[]{mercado, internet, pessoal};
    }

    Map<String, Object> casa(String descricao, long valor, String data, int categoria, UUID pagador,
                             boolean dividir) {
        Map<String, Object> m = new HashMap<>();
        m.put("descricao", descricao);
        m.put("valorCentavos", valor);
        m.put("dataCompra", data);
        m.put("categoriaId", categoria);
        m.put("tipo", "CASA");
        m.put("pagadorId", pagador.toString());
        m.put("dividir", dividir);
        m.put("modoDivisao", dividir ? "IGUAL" : null);
        return m;
    }

    Map<String, Object> pessoal(String descricao, long valor, String data, int categoria, UUID pagador, UUID dono) {
        Map<String, Object> m = casa(descricao, valor, data, categoria, pagador, false);
        m.put("tipo", "PESSOAL");
        m.put("donoId", dono == null ? null : dono.toString());
        return m;
    }

    ResultActions enviar(String token, Map<String, Object> pedido) throws Exception {
        return mvc.perform(post("/api/despesas").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(pedido)));
    }

    String criar(String token, Map<String, Object> pedido) throws Exception {
        String corpo = enviar(token, pedido).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("id").asText();
    }

    ResultActions resumo(String mes) throws Exception {
        return mvc.perform(get("/api/resumo").param("mes", mes).header("Authorization", "Bearer " + tokenAna))
                .andExpect(status().isOk());
    }

    String login(String email) throws Exception {
        String corpo = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"senha\":\"senha123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("token").asText();
    }

    UUID idDe(String email) {
        return jdbc.sql("SELECT id FROM pessoa WHERE email = :email").param("email", email)
                .query(UUID.class).single();
    }
}
