package com.ecommerce.filtros.dto;

import com.ecommerce.filtros.model.HistoricoPrecoOferta;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record HistoricoPrecoResponse(
        UUID offerId,
        String retailer,
        String externalId,
        String title,
        BigDecimal avgPrice30d,
        BigDecimal medianPrice30d,
        BigDecimal lowestPrice90d,
        int totalPoints,
        List<PricePoint> points
) {
    public record PricePoint(
            Long id,
            BigDecimal recordedPrice,
            BigDecimal originalPriceReported,
            BigDecimal priceWithCoupon,
            BigDecimal estimatedImportTax,
            BigDecimal effectiveCostBrl,
            String couponCode,
            boolean inStock,
            Instant recordedAt
    ) {
        public static PricePoint fromEntity(HistoricoPrecoOferta h) {
            return new PricePoint(
                    h.getId(),
                    h.getPrecoRegistrado(),
                    h.getPrecoOriginalInformado(),
                    h.getPrecoComCupom(),
                    h.getImpostoEstimado(),
                    h.getCustoEfetivoBrl(),
                    h.getCodigoCupom(),
                    h.isEmEstoque(),
                    h.getRegistradoEm()
            );
        }
    }
}
