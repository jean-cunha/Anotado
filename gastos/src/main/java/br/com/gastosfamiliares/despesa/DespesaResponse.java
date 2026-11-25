package br.com.gastosfamiliares.despesa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record DespesaResponse(
        UUID id,
        String descricao,
        long valorCentavos,
        LocalDate dataCompra,
        short categoriaId,
        String categoriaNome,
        TipoDespesa tipo,
        boolean dividir,
        ModoDivisao modoDivisao,
        UUID pagadorId,
        String pagadorNome,
        UUID donoId,
        String donoNome,
        String estabelecimento,
        String origem,
        UUID comprovanteId,
        OffsetDateTime criadoEm,
        List<ParcelaResponse> parcelas) {

    public record ParcelaResponse(UUID pessoaId, String nome, BigDecimal percentual, long valorCentavos) {
    }
}
