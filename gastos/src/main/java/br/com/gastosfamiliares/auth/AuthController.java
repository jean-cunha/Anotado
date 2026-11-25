package br.com.gastosfamiliares.auth;

import br.com.gastosfamiliares.comum.Erros.CredenciaisInvalidasException;
import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.pessoa.PessoaRepository;
import br.com.gastosfamiliares.seguranca.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") String email,
            @NotBlank(message = "Informe a senha.") String senha) {
    }

    public record LoginResponse(String token, UUID pessoaId, UUID familiaId, String nome) {
    }

    private final PessoaRepository pessoas;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthController(PessoaRepository pessoas, PasswordEncoder encoder, JwtService jwt) {
        this.pessoas = pessoas;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        var pessoa = pessoas.porEmail(req.email())
                .filter(p -> encoder.matches(req.senha(), p.senhaHash()))
                .orElseThrow(CredenciaisInvalidasException::new);
        var usuario = new Usuario(pessoa.id(), pessoa.familiaId(), pessoa.nome());
        return new LoginResponse(jwt.gerar(usuario), pessoa.id(), pessoa.familiaId(), pessoa.nome());
    }

    /** A web chama ao abrir para saber se o token guardado ainda vale. */
    @GetMapping("/eu")
    public Usuario eu(@AuthenticationPrincipal Usuario usuario) {
        return usuario;
    }
}
