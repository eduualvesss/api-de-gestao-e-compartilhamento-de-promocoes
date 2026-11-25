package com.ecommerce.filtros.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * Payload de entrada enviado pela API de Busca em POST /api/v1/filter/offers:evaluate-batch.
 */
public record FilterBatchRequest(
        @NotBlank(message = "batchId e obrigatorio")
        String batchId,
        Instant collectedAt,
        String sourceInstance,
        @NotNull(message = "offers nao pode ser nulo")
        List<UnifiedOfferDto> offers
) {
}
