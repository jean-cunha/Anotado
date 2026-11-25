package br.com.gastosfamiliares.despesa;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * O que web e Android enviam para criar ou editar um lançamento.
 * Valores em centavos (15000 = R$ 150,00). As parcelas NÃO vêm do cliente: o backend calcula.
 * percentuais: só no modo PERCENTUAL, pessoaId -> percentual (ex.: 70.00).
 */
public record DespesaRequest(
        @NotBlank(message = "Informe a descrição.")
        @Size(max = 120, message = "A descrição pode ter até 120 caracteres.")
        String descricao,

        @NotNull(message = "Informe o valor.")
        @Positive(message = "O valor precisa ser maior que zero.")
        @Max(value = 100_000_000_00L, message = "Valor alto demais.")
        Long valorCentavos,

        @NotNull(message = "Informe a data da compra.")
        LocalDate dataCompra,

        @NotNull(message = "Escolha a categoria.")
        Short categoriaId,

        @NotNull(message = "Escolha se a despesa é da casa ou pessoal.")
        TipoDespesa tipo,

        @NotNull(message = "Informe quem pagou.")
        UUID pagadorId,

        UUID donoId,

        boolean dividir,

        ModoDivisao modoDivisao,

        Map<UUID, BigDecimal> percentuais,

        @Size(max = 160, message = "O nome do estabelecimento pode ter até 160 caracteres.")
        String estabelecimento) {
}
