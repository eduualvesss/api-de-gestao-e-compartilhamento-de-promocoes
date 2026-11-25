package com.ecommerce.filtros.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LoteAvaliacaoResponse(
        UUID id,
        String batchId,
        String idempotencyKey,
        String correlationId,
        String sourceInstance,
        Instant collectedAt,
        Instant processedAt,
        int received,
        int approved,
        int rejected,
        String shareDispatchStatus,
        List<ItemResumo> items
) {
    public record ItemResumo(
            String internalId,
            String retailer,
            String externalId,
            String status,
            String dataSourceMode,
            String rejectionReasons
    ) {
    }
}
