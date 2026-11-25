package com.ecommerce.filtros.dto;

import java.time.Instant;

public record MetricasFiltroResponse(
        Instant timestamp,
        long totalOffersPersisted,
        long approvedOffersTotal,
        long approvedActiveInStock,
        long rejectedOffersTotal,
        long expiredOffersTotal,
        long sandboxOffersTotal,
        long realOffersTotal,
        long readyForPublicationQueue,
        long publishedTotal,
        long totalPriceHistoryPoints,
        long totalBatchesProcessed,
        boolean blockSandboxOffersEnabled,
        boolean shareApiEnabled
) {
}
