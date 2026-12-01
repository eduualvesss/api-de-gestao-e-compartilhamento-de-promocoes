package com.ecommerce.filtros.service;

import com.ecommerce.filtros.config.FilterProperties;
import com.ecommerce.filtros.dto.UnifiedOfferDto;
import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.FilterStatus;
import com.ecommerce.filtros.model.LojaParceira;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Motor de regras de qualidade e anti-fraude de promocoes:
 * - P-FIL-02: bloqueio de ofertas SANDBOX quando blockSandboxOffers=true (producao)
 * - P-FIL-03: anti-fraude "Metade do Dobro" sobre mediana de 30d + custo efetivo internacional + estoque/nota
 * - Calculo de qualityScore (0 a 100) ponderado por desconto real, prova social, vendedor oficial e beneficios
 */
@Component
public class OfferQualityFilterEngine {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal MAX_REJECTED_SCORE = new BigDecimal("39.99");
    private static final Set<String> BAD_SELLER_REPUTATIONS = Set.of("RED", "ORANGE", "LOW", "BAD", "SUSPENDED", "BLOCKED");
    private static final Set<String> PREMIUM_FULFILLMENT = Set.of("FULL", "PRIME", "SHOPEE_XPRESS", "ALIEXPRESS_CHOICE", "MAGALU_ENTREGAS");

    private final FilterProperties properties;
    private final PriceStatisticsCalculator priceCalculator;

    public OfferQualityFilterEngine(FilterProperties properties, PriceStatisticsCalculator priceCalculator) {
        this.properties = properties;
        this.priceCalculator = priceCalculator;
    }

    public EvaluationOutcome evaluate(
            UnifiedOfferDto offer,
            LojaParceira storeConfig,
            PriceStatisticsCalculator.PriceHistoryStats historyStats,
            Instant now
    ) {
        FilterProperties.Rules rules = properties.getRules();
        List<String> reasons = new ArrayList<>();

        DataSourceMode sourceMode = offer.dataSourceMode() != null ? offer.dataSourceMode() : DataSourceMode.REAL;
        if (rules.isBlockSandboxOffers() && sourceMode == DataSourceMode.SANDBOX) {
            reasons.add("SANDBOX_OFFER_NOT_PUBLISHABLE");
        }

        if (storeConfig != null && !storeConfig.isAtiva()) {
            reasons.add("STORE_DISABLED");
        }

        if (offer.timestamps() != null && offer.timestamps().expiresAt() != null
                && !offer.timestamps().expiresAt().isAfter(now)) {
            reasons.add("OFFER_ALREADY_EXPIRED");
        }

        if (!isValidAffiliateUrl(offer.urlAffiliate())) {
            reasons.add("MISSING_OR_INVALID_AFFILIATE_URL");
        }

        boolean hasValidPrice = offer.pricing() != null
                && offer.pricing().currentPrice() != null
                && offer.pricing().currentPrice().signum() > 0;
        if (!hasValidPrice) {
            reasons.add("INVALID_PRICE");
        }

        if (offer.stock() == null || !offer.stock().inStock()) {
            reasons.add("OUT_OF_STOCK");
        } else if (offer.stock().availableQuantity() != null
                && offer.stock().availableQuantity() < rules.getMinStock()) {
            reasons.add("INSUFFICIENT_STOCK: quantidade disponivel (" + offer.stock().availableQuantity()
                    + ") abaixo do minimo (" + rules.getMinStock() + ")");
        }

        if (offer.rating() != null && offer.rating().averageStars() != null
                && offer.rating().averageStars().compareTo(rules.getMinRating()) < 0) {
            reasons.add("LOW_PRODUCT_RATING: avaliacao " + offer.rating().averageStars()
                    + " abaixo de " + rules.getMinRating());
        }

        if (offer.seller() != null && offer.seller().reputationLevel() != null) {
            String rep = offer.seller().reputationLevel().trim().toUpperCase(Locale.ROOT);
            if (BAD_SELLER_REPUTATIONS.contains(rep)) {
                reasons.add("LOW_SELLER_REPUTATION: " + rep);
            }
        }

        BigDecimal effectiveCostBrl = hasValidPrice ? priceCalculator.computeEffectiveCostBrl(offer, now) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal priceWithCoupon = hasValidPrice ? priceCalculator.computePriceWithCoupon(offer, now) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (hasValidPrice && effectiveCostBrl.compareTo(rules.getMinEffectivePriceBrl()) < 0) {
            reasons.add("SUSPECTED_BELOW_MIN_PRICE_THRESHOLD");
        }

        BigDecimal minDiscountRequired = (storeConfig != null && storeConfig.getDescontoMinimoOverride() != null)
                ? storeConfig.getDescontoMinimoOverride()
                : rules.getMinRealDiscountPct();

        BigDecimal realDiscountPct = null;
        boolean realDiscountVerified = false;

        if (hasValidPrice) {
            BigDecimal announcedPct = offer.pricing().discountPercentage();
            if (announcedPct != null && announcedPct.compareTo(rules.getMaxAnnouncedDiscountPct()) > 0) {
                reasons.add("SUSPECTED_FAKE_DISCOUNT_ABOVE_90PCT");
            }

            if (historyStats.hasMedian30d()) {
                BigDecimal median30d = historyStats.medianPrice30d();
                realDiscountPct = ONE_HUNDRED.multiply(
                        BigDecimal.ONE.subtract(effectiveCostBrl.divide(median30d, 6, RoundingMode.HALF_UP))
                ).setScale(2, RoundingMode.HALF_UP);

                if (realDiscountPct.compareTo(minDiscountRequired) < 0) {
                    reasons.add(String.format(Locale.US,
                            "FAKE_DISCOUNT_DETECTED: Custo efetivo atual (R$ %.2f) representa desconto real de %.2f%% sobre a mediana 30d (R$ %.2f), abaixo do minimo %.2f%%.",
                            effectiveCostBrl, realDiscountPct, median30d, minDiscountRequired));
                } else {
                    realDiscountVerified = true;
                }
            } else {
                // Cold-start sem historico previo: avalia desconto efetivo (incluindo imposto e frete) contra originalPrice
                // realDiscountVerified permanece false ate existir mediana historica de 30 dias
                boolean isOfficialStore = offer.seller() != null && offer.seller().isOfficialStore();
                if (!isOfficialStore
                        && offer.rating() != null
                        && offer.rating().reviewsCount() != null
                        && offer.rating().reviewsCount() < rules.getMinReviewsWithoutHistory()) {
                    reasons.add("INSUFFICIENT_REVIEWS_WITHOUT_HISTORY: " + offer.rating().reviewsCount()
                            + " avaliacoes abaixo do minimo (" + rules.getMinReviewsWithoutHistory() + ")");
                }

                BigDecimal originalPrice = offer.pricing().originalPrice();
                BigDecimal coldStartMin = rules.getColdStartMinDiscountPct();
                if (originalPrice != null && originalPrice.signum() > 0) {
                    realDiscountPct = ONE_HUNDRED.multiply(
                            BigDecimal.ONE.subtract(effectiveCostBrl.divide(originalPrice, 6, RoundingMode.HALF_UP))
                    ).setScale(2, RoundingMode.HALF_UP);

                    if (realDiscountPct.compareTo(coldStartMin) < 0) {
                        reasons.add(String.format(Locale.US,
                                "EFFECTIVE_DISCOUNT_BELOW_MINIMUM: Custo efetivo total (R$ %.2f) entrega desconto de %.2f%% frente ao preco de referencia (R$ %.2f), abaixo de %.2f%%.",
                                effectiveCostBrl, realDiscountPct, originalPrice, coldStartMin));
                    }
                } else if (announcedPct != null && announcedPct.compareTo(coldStartMin) >= 0) {
                    realDiscountPct = announcedPct.setScale(2, RoundingMode.HALF_UP);
                } else {
                    reasons.add("INSUFFICIENT_DISCOUNT_OR_REFERENCE_PRICE");
                }
            }
        }

        boolean approved = reasons.isEmpty();
        BigDecimal score = computeQualityScore(
                offer, storeConfig, historyStats, effectiveCostBrl, realDiscountPct, approved, hasValidPrice, sourceMode
        );

        return new EvaluationOutcome(
                approved,
                approved ? FilterStatus.APPROVED : FilterStatus.REJECTED,
                score,
                effectiveCostBrl,
                priceWithCoupon,
                realDiscountPct,
                approved && realDiscountVerified,
                reasons
        );
    }

    private BigDecimal computeQualityScore(
            UnifiedOfferDto offer,
            LojaParceira storeConfig,
            PriceStatisticsCalculator.PriceHistoryStats historyStats,
            BigDecimal effectiveCostBrl,
            BigDecimal realDiscountPct,
            boolean approved,
            boolean hasValidPrice,
            DataSourceMode sourceMode
    ) {
        if (!hasValidPrice || (properties.getRules().isBlockSandboxOffers() && sourceMode == DataSourceMode.SANDBOX)
                || offer.stock() == null || !offer.stock().inStock()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        // 1. Desconto real/efetivo (ate 40 pontos; 50% de desconto = pontuacao maxima do bloco)
        double discountPoints = 0.0;
        if (realDiscountPct != null && realDiscountPct.signum() > 0) {
            double clampedPct = Math.min(50.0, realDiscountPct.doubleValue());
            discountPoints = (clampedPct / 50.0) * 40.0;
        }

        // 2. Prova social: estrelas (ate 15 pts) + volume vendas/reviews (ate 10 pts) = 25 pts
        double ratingPoints = (offer.seller() != null && offer.seller().isOfficialStore()) ? 9.0 : 6.0;
        if (offer.rating() != null && offer.rating().averageStars() != null) {
            double stars = Math.min(5.0, Math.max(0.0, offer.rating().averageStars().doubleValue()));
            ratingPoints = (stars / 5.0) * 15.0;
        }
        double volumePoints = 0.0;
        int volume = 0;
        if (offer.rating() != null) {
            if (offer.rating().soldCount() != null) {
                volume = Math.max(volume, offer.rating().soldCount());
            }
            if (offer.rating().reviewsCount() != null) {
                volume = Math.max(volume, offer.rating().reviewsCount());
            }
        }
        if (volume >= 1000) volumePoints = 10.0;
        else if (volume >= 200) volumePoints = 7.0;
        else if (volume >= 50) volumePoints = 5.0;
        else if (volume >= 10) volumePoints = 3.0;
        else if (volume > 0) volumePoints = 1.5;

        // 3. Confianca da loja/vendedor e logistica (ate 20 pts)
        double sellerPoints = 4.0;
        if (offer.seller() != null && offer.seller().isOfficialStore()) {
            sellerPoints = 12.0;
        } else if (storeConfig != null && storeConfig.getConfiancaBase() != null) {
            sellerPoints = Math.min(10.0, storeConfig.getConfiancaBase().doubleValue() / 10.0);
        }
        double fulfillmentPoints = 0.0;
        if (offer.shipping() != null && offer.shipping().fulfillmentType() != null) {
            String f = offer.shipping().fulfillmentType().trim().toUpperCase(Locale.ROOT);
            fulfillmentPoints = PREMIUM_FULFILLMENT.contains(f) ? 8.0 : 4.0;
        }

        // 4. Beneficios extras e historico 90d (ate 15 pts)
        double bonusPoints = 0.0;
        if (offer.shipping() != null && offer.shipping().freeShipping()) {
            bonusPoints += 6.0;
        }
        if (offer.coupon() != null && (offer.coupon().code() != null || offer.coupon().discountValue() != null)) {
            bonusPoints += 4.0;
        }
        if (offer.pricing() != null && offer.pricing().pixOrCashPrice() != null
                && offer.pricing().pixOrCashPrice().compareTo(offer.pricing().currentPrice()) < 0) {
            bonusPoints += 2.0;
        }
        if (historyStats.lowestPrice90d() == null || effectiveCostBrl.compareTo(historyStats.lowestPrice90d()) <= 0) {
            bonusPoints += 3.0;
        }

        BigDecimal total = BigDecimal.valueOf(discountPoints + ratingPoints + volumePoints + sellerPoints + fulfillmentPoints + bonusPoints)
                .min(ONE_HUNDRED)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        return approved ? total : total.min(MAX_REJECTED_SCORE);
    }

    private boolean isValidAffiliateUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            return scheme != null && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && host != null && !host.isBlank() && !"169.254.169.254".equals(host);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public record EvaluationOutcome(
            boolean approved,
            FilterStatus status,
            BigDecimal qualityScore,
            BigDecimal effectiveCostBrl,
            BigDecimal priceWithCoupon,
            BigDecimal realDiscountPercentage,
            boolean realDiscountVerified,
            List<String> rejectionReasons
    ) {
    }
}
