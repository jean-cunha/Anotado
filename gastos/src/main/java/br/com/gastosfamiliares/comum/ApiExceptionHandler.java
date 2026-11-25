package br.com.gastosfamiliares.comum;

import br.com.gastosfamiliares.comum.Erros.CredenciaisInvalidasException;
import br.com.gastosfamiliares.comum.Erros.MuitasTentativasException;
import br.com.gastosfamiliares.comum.Erros.NaoEncontradoException;
import br.com.gastosfamiliares.comum.Erros.RegraException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import br.com.gastosfamiliares.comprovante.ComprovanteRepository;
import br.com.gastosfamiliares.comprovante.ComprovanteService.DuplicidadeException;
import java.util.List;

import java.util.LinkedHashMap;
import java.util.Map;

/** Todas as respostas de erro saem no mesmo formato: {"erro": "...", "campos": {...}}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record ApiErro(String erro, Map<String, String> campos) {
        static ApiErro de(String mensagem) {
            return new ApiErro(mensagem, Map.of());
        }
    }

    @ExceptionHandler(RegraException.class)
    ResponseEntity<ApiErro> regra(RegraException e) {
        return ResponseEntity.badRequest().body(ApiErro.de(e.getMessage()));
    }

    @ExceptionHandler(NaoEncontradoException.class)
    ResponseEntity<ApiErro> naoEncontrado(NaoEncontradoException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiErro.de(e.getMessage()));
    }

    @ExceptionHandler(CredenciaisInvalidasException.class)
    ResponseEntity<ApiErro> credenciais(CredenciaisInvalidasException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiErro.de(e.getMessage()));
    }

    @ExceptionHandler(MuitasTentativasException.class)
    ResponseEntity<ApiErro> muitas(MuitasTentativasException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ApiErro.de(e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErro> validacao(MethodArgumentNotValidException e) {
        Map<String, String> campos = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(f -> campos.putIfAbsent(f.getField(), f.getDefaultMessage()));
        String primeira = campos.isEmpty() ? "Dados inválidos." : campos.values().iterator().next();
        return ResponseEntity.badRequest().body(new ApiErro(primeira, campos));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    ResponseEntity<ApiErro> formato(Exception e) {
        return ResponseEntity.badRequest().body(ApiErro.de("Dados em formato inválido."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiErro> integridade(DataIntegrityViolationException e) {
        log.warn("Gravação recusada pelo banco: {}", e.getMostSpecificCause().getMessage());
        return ResponseEntity.badRequest().body(ApiErro.de("Os dados não passaram nas regras do banco."));
    }

    public record ErroDuplicidade(String erro, List<ComprovanteRepository.Duplicidade> duplicidades) {
    }

    @ExceptionHandler(DuplicidadeException.class)
    ResponseEntity<ErroDuplicidade> duplicidade(DuplicidadeException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErroDuplicidade(e.getMessage(), e.duplicidades()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiErro> arquivoGrande(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(ApiErro.de("Imagem grande demais (máximo 10 MB)."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiErro> semRota(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiErro.de("Endereço não encontrado."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErro> inesperado(Exception e) {
        // Erros do próprio Spring MVC (405, 415...) mantêm o status original
        if (e instanceof ErrorResponse erroSpring) {
            return ResponseEntity.status(erroSpring.getStatusCode())
                    .body(ApiErro.de("Requisição não aceita por este endereço."));
        }
        log.error("Erro inesperado", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErro.de("Erro inesperado. Tente de novo."));
    }
}
