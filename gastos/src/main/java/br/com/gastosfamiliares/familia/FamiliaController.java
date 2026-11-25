package br.com.gastosfamiliares.familia;

import br.com.gastosfamiliares.comum.Usuario;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FamiliaController {

    private final FamiliaService service;

    public FamiliaController(FamiliaService service) {
        this.service = service;
    }

    /** Nome, código de convite e quem está na família de quem está logado. */
    @GetMapping("/api/familia")
    public FamiliaService.DadosFamilia dados(@AuthenticationPrincipal Usuario u) {
        return service.dados(u);
    }

    /** Invalida o código antigo (ex.: foi mandado para a pessoa errada). */
    @PostMapping("/api/familia/novo-codigo")
    public FamiliaService.DadosFamilia novoCodigo(@AuthenticationPrincipal Usuario u) {
        return service.novoCodigo(u);
    }

    /** Público: a tela de cadastro mostra "Você vai entrar na família X" ao abrir o link. */
    @GetMapping("/api/convites/{codigo}")
    public FamiliaService.Convite convite(@PathVariable String codigo) {
        return service.convite(codigo);
    }
}
