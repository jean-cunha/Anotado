package br.com.gastosfamiliares.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Freia quem tenta adivinhar senha: no máximo N erros por chave (e-mail) numa janela de tempo.
 * Fica em memória; reiniciar o servidor zera a contagem, o que é aceitável para este projeto.
 */
public class LimitadorTentativas {

    private final int maximo;
    private final Duration janela;
    private final Clock relogio;
    private final Map<String, Deque<Instant>> erros = new ConcurrentHashMap<>();

    public LimitadorTentativas(int maximo, Duration janela, Clock relogio) {
        this.maximo = maximo;
        this.janela = janela;
        this.relogio = relogio;
    }

    public boolean bloqueado(String chave) {
        Deque<Instant> lista = erros.get(chave);
        if (lista == null) {
            return false;
        }
        synchronized (lista) {
            limpar(lista);
            return lista.size() >= maximo;
        }
    }

    public void registrarErro(String chave) {
        Deque<Instant> lista = erros.computeIfAbsent(chave, k -> new ArrayDeque<>());
        synchronized (lista) {
            limpar(lista);
            lista.addLast(relogio.instant());
        }
    }

    public void registrarAcerto(String chave) {
        erros.remove(chave);
    }

    private void limpar(Deque<Instant> lista) {
        Instant limite = relogio.instant().minus(janela);
        while (!lista.isEmpty() && lista.peekFirst().isBefore(limite)) {
            lista.pollFirst();
        }
    }
}
