package br.com.gastosfamiliares.resumo;

import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.despesa.DespesaController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/resumo")
public class ResumoController {

    private final ResumoService service;

    public ResumoController(ResumoService service) {
        this.service = service;
    }

    /** GET /api/resumo?mes=2026-03 */
    @GetMapping
    public ResumoService.Resumo doMes(@AuthenticationPrincipal Usuario u, @RequestParam String mes) {
        return service.doMes(u, DespesaController.lerMes(mes));
    }
}
