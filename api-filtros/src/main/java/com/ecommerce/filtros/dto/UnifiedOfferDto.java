package com.ecommerce.filtros.dto;

import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.RetailerId;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Espelho fiel do contrato UnifiedOffer enviado pela API de Busca (Servico 1).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UnifiedOfferDto(
        String internalId,
        RetailerId retailer,
        String connectorSource,
        DataSourceMode dataSourceMode,
        String externalId,
        String eanGtin,
        String skuCanonical,
        String title,
        String urlOriginal,
        String urlAffiliate,
        String imageUrl,
        Pricing pricing,
        Coupon coupon,
        Category category,
        Rating rating,
        Seller seller,
        Shipping shipping,
        Stock stock,
        Timestamps timestamps,
        String contentHash
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Pricing(
            String currency,
            BigDecimal currentPrice,
            BigDecimal originalPrice,
            BigDecimal discountAbsolute,
            BigDecimal discountPercentage,
            String installmentText,
            BigDecimal pixOrCashPrice,
            boolean isInternational,
            BigDecimal estimatedImportTax
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Coupon(
            String code,
            String discountDescription,
            BigDecimal discountValue,
            String discountType,
            Instant validUntil
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Category(
            String externalCategoryId,
            String canonicalCategory
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Rating(
            BigDecimal averageStars,
            Integer reviewsCount,
            Integer soldCount
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Seller(
            String externalSellerId,
            String name,
            boolean isOfficialStore,
            String reputationLevel
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Shipping(
            boolean freeShipping,
            BigDecimal minShippingCost,
            String fulfillmentType
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Stock(
            boolean inStock,
            Integer availableQuantity
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Timestamps(
            Instant collectedAt,
            Instant expiresAt
    ) {
    }
}
