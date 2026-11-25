package br.com.gastosfamiliares.comprovante;

import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.despesa.DespesaRequest;
import br.com.gastosfamiliares.despesa.DespesaResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api/comprovantes")
public class ComprovanteController {

    /** O que a tela de revisão manda ao tocar em Confirmar. */
    public record Confirmacao(@NotNull(message = "Faltam os dados do lançamento.") @Valid DespesaRequest despesa,
                              boolean confirmarDuplicidade) {
    }

    private final ComprovanteService service;

    public ComprovanteController(ComprovanteService service) {
        this.service = service;
    }

    /** Envia a foto (campo "imagem") e devolve a leitura. Não cria despesa. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ComprovanteService.Leitura enviar(@AuthenticationPrincipal Usuario u,
                                             @RequestParam("imagem") MultipartFile imagem) throws IOException {
        return service.enviar(u, imagem.getBytes());
    }

    @PutMapping(path = "/{id}/imagem", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ComprovanteService.Leitura trocarImagem(@AuthenticationPrincipal Usuario u, @PathVariable UUID id,
                                                   @RequestParam("imagem") MultipartFile imagem) throws IOException {
        return service.trocarImagem(u, id, imagem.getBytes());
    }

    @GetMapping("/{id}/imagem")
    public ResponseEntity<byte[]> imagem(@AuthenticationPrincipal Usuario u, @PathVariable UUID id) {
        var img = service.imagem(u, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.tipo() == null ? "image/jpeg" : img.tipo()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(img.bytes());
    }

    @PostMapping("/{id}/confirmar")
    @ResponseStatus(HttpStatus.CREATED)
    public DespesaResponse confirmar(@AuthenticationPrincipal Usuario u, @PathVariable UUID id,
                                     @Valid @RequestBody Confirmacao c) {
        return service.confirmar(u, id, c.despesa(), c.confirmarDuplicidade());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void descartar(@AuthenticationPrincipal Usuario u, @PathVariable UUID id) {
        service.descartar(u, id);
    }
}
