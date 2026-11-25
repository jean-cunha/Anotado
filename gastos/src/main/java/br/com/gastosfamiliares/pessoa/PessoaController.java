package br.com.gastosfamiliares.pessoa;

import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.pessoa.PessoaRepository.Pessoa;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/pessoas")
public class PessoaController {

    private final PessoaRepository pessoas;

    public PessoaController(PessoaRepository pessoas) {
        this.pessoas = pessoas;
    }

    /** Pessoas da família de quem está logado (para "quem pagou" e "de quem é"). */
    @GetMapping
    public List<Pessoa> listar(@AuthenticationPrincipal Usuario usuario) {
        return pessoas.daFamilia(usuario.familiaId());
    }
}
