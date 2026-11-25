package br.com.gastosfamiliares.comum;

/** Exceções de negócio. Cada uma vira um status HTTP no ApiExceptionHandler. */
public final class Erros {

    private Erros() {
    }

    /** Regra de negócio violada: 400. */
    public static class RegraException extends RuntimeException {
        public RegraException(String mensagem) {
            super(mensagem);
        }
    }

    /** Recurso inexistente ou de outra família: 404. */
    public static class NaoEncontradoException extends RuntimeException {
        public NaoEncontradoException(String mensagem) {
            super(mensagem);
        }
    }

    /** Muitas senhas erradas seguidas: 429. */
    public static class MuitasTentativasException extends RuntimeException {
        public MuitasTentativasException() {
            super("Muitas tentativas com este e-mail. Espere 15 minutos e tente de novo.");
        }
    }

    /** E-mail ou senha errados: 401. */
    public static class CredenciaisInvalidasException extends RuntimeException {
        public CredenciaisInvalidasException() {
            super("E-mail ou senha inválidos.");
        }
    }
}
