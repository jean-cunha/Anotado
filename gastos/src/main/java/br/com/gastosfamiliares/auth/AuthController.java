package br.com.gastosfamiliares.auth;

import br.com.gastosfamiliares.comum.Erros.CredenciaisInvalidasException;
import br.com.gastosfamiliares.comum.Erros.MuitasTentativasException;
import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.familia.FamiliaService;
import br.com.gastosfamiliares.pessoa.PessoaRepository;
import br.com.gastosfamiliares.seguranca.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") String email,
            @NotBlank(message = "Informe a senha.") String senha) {
    }

    public record CadastroRequest(
            @NotBlank(message = "Informe seu nome.") @Size(max = 60, message = "O nome pode ter até 60 caracteres.")
            String nome,
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.")
            @Size(max = 120, message = "E-mail longo demais.")
            String email,
            @NotBlank(message = "Crie uma senha.")
            @Size(min = 8, max = 72, message = "A senha precisa ter entre 8 e 72 caracteres.")
            String senha,
            @Size(max = 60, message = "O nome da família pode ter até 60 caracteres.")
            String nomeFamilia,
            @Size(max = 12, message = "Código de convite inválido.")
            String codigoConvite) {
    }

    public record LoginResponse(String token, UUID pessoaId, UUID familiaId, String nome) {
    }

    private final PessoaRepository pessoas;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final FamiliaService familias;
    // 5 senhas erradas para o mesmo e-mail em 15 minutos bloqueiam novas tentativas desse e-mail
    private final LimitadorTentativas limitador =
            new LimitadorTentativas(5, Duration.ofMinutes(15), Clock.systemUTC());

    public AuthController(PessoaRepository pessoas, PasswordEncoder encoder, JwtService jwt, FamiliaService familias) {
        this.pessoas = pessoas;
        this.encoder = encoder;
        this.jwt = jwt;
        this.familias = familias;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        String chave = req.email().trim().toLowerCase(Locale.ROOT);
        if (limitador.bloqueado(chave)) {
            throw new MuitasTentativasException();
        }
        var pessoa = pessoas.porEmail(req.email())
                .filter(p -> encoder.matches(req.senha(), p.senhaHash()))
                .orElse(null);
        if (pessoa == null) {
            limitador.registrarErro(chave);
            throw new CredenciaisInvalidasException();
        }
        limitador.registrarAcerto(chave);
        return resposta(new Usuario(pessoa.id(), pessoa.familiaId(), pessoa.nome()));
    }

    /** Cria a conta e já entra: família nova (nomeFamilia) ou família existente (codigoConvite). */
    @PostMapping("/cadastro")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse cadastro(@Valid @RequestBody CadastroRequest req) {
        var usuario = familias.cadastrar(new FamiliaService.Cadastro(
                req.nome(), req.email(), req.senha(), req.nomeFamilia(), req.codigoConvite()));
        return resposta(usuario);
    }

    /** A web chama ao abrir para saber se o token guardado ainda vale. */
    @GetMapping("/eu")
    public Usuario eu(@AuthenticationPrincipal Usuario usuario) {
        return usuario;
    }

    private LoginResponse resposta(Usuario u) {
        return new LoginResponse(jwt.gerar(u), u.pessoaId(), u.familiaId(), u.nome());
    }
}
