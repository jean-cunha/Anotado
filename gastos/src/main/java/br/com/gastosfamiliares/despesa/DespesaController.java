package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.comum.Erros.RegraException;
import br.com.gastosfamiliares.comum.Usuario;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/despesas")
public class DespesaController {

    private final DespesaService service;

    public DespesaController(DespesaService service) {
        this.service = service;
    }

    /** GET /api/despesas?mes=2026-03&categoriaId=1&tipo=CASA (categoria e tipo opcionais). */
    @GetMapping
    public List<DespesaResponse> listar(@AuthenticationPrincipal Usuario u,
                                        @RequestParam String mes,
                                        @RequestParam(required = false) Short categoriaId,
                                        @RequestParam(required = false) TipoDespesa tipo) {
        return service.listar(u, lerMes(mes), categoriaId, tipo);
    }

    @GetMapping("/{id}")
    public DespesaResponse buscar(@AuthenticationPrincipal Usuario u, @PathVariable UUID id) {
        return service.buscar(u, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DespesaResponse criar(@AuthenticationPrincipal Usuario u, @Valid @RequestBody DespesaRequest r) {
        return service.criar(u, r);
    }

    @PutMapping("/{id}")
    public DespesaResponse atualizar(@AuthenticationPrincipal Usuario u, @PathVariable UUID id,
                                     @Valid @RequestBody DespesaRequest r) {
        return service.atualizar(u, id, r);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@AuthenticationPrincipal Usuario u, @PathVariable UUID id) {
        service.excluir(u, id);
    }

    /** Aceita "2026-03". Usado também pelo resumo. */
    public static YearMonth lerMes(String mes) {
        try {
            return YearMonth.parse(mes);
        } catch (DateTimeParseException e) {
            throw new RegraException("Mês inválido. Use o formato AAAA-MM.");
        }
    }
}
