package br.com.gastosfamiliares.config;

import br.com.gastosfamiliares.familia.FamiliaRepository;
import br.com.gastosfamiliares.pessoa.PessoaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Cria as três contas de teste do projeto quando APP_SEED=true.
 * Ana e Bruno são da mesma família; Carla é de outra (para provar o isolamento).
 */
@Component
@ConditionalOnProperty(name = "app.seed-dados-teste", havingValue = "true")
public class DadosTesteSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DadosTesteSeeder.class);

    private final PessoaRepository pessoas;
    private final FamiliaRepository familias;
    private final PasswordEncoder encoder;
    private final String senha;

    public DadosTesteSeeder(PessoaRepository pessoas, FamiliaRepository familias, PasswordEncoder encoder,
                            @Value("${app.seed-senha}") String senha) {
        this.pessoas = pessoas;
        this.familias = familias;
        this.encoder = encoder;
        this.senha = senha;
    }

    @Override
    public void run(ApplicationArguments args) {
        garantirContas();
    }

    @Transactional
    public void garantirContas() {
        if (pessoas.existeEmail("ana@teste.com")) {
            return;
        }
        String hash = encoder.encode(senha);
        UUID teste = familias.criar("Família Teste", familias.novoCodigoLivre());
        pessoas.criarPessoa(teste, "Ana", "ana@teste.com", hash);
        pessoas.criarPessoa(teste, "Bruno", "bruno@teste.com", hash);
        UUID outra = familias.criar("Família Outra", familias.novoCodigoLivre());
        pessoas.criarPessoa(outra, "Carla", "carla@teste.com", hash);
        log.info("Contas de teste criadas: ana@teste.com, bruno@teste.com, carla@teste.com");
    }
}
