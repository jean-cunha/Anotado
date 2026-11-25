package br.com.gastosfamiliares.comum;

import java.util.UUID;

/** Quem está logado. Vem sempre do token JWT, nunca do corpo da requisição. */
public record Usuario(UUID pessoaId, UUID familiaId, String nome) {
}
