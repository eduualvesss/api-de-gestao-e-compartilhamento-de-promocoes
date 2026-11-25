package com.ecommerce.filtros.service;

import com.ecommerce.filtros.dto.UnifiedOfferDto;
import com.ecommerce.filtros.model.HistoricoPrecoOferta;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Calcula custo efetivo total em BRL (preco + imposto internacional + frete - cupom)
 * e estatisticas historicas de 30 e 90 dias (media, mediana anti-fraude e menor preco).
 */
@Component
public class PriceStatisticsCalculator {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public BigDecimal computeEffectiveCostBrl(UnifiedOfferDto offer, Instant now) {
        if (offer == null || offer.pricing() == null || offer.pricing().currentPrice() == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal total = offer.pricing().currentPrice().setScale(2, RoundingMode.HALF_UP);
        if (offer.pricing().estimatedImportTax() != null && offer.pricing().estimatedImportTax().signum() > 0) {
            total = total.add(offer.pricing().estimatedImportTax());
        }
        if (offer.shipping() != null && !offer.shipping().freeShipping()
                && offer.shipping().minShippingCost() != null
                && offer.shipping().minShippingCost().signum() > 0) {
            total = total.add(offer.shipping().minShippingCost());
        }
        BigDecimal couponDiscount = computeValidCouponDiscount(offer.pricing().currentPrice(), offer.coupon(), now);
        total = total.subtract(couponDiscount).max(BigDecimal.ZERO);
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal computePriceWithCoupon(UnifiedOfferDto offer, Instant now) {
        if (offer == null || offer.pricing() == null || offer.pricing().currentPrice() == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal current = offer.pricing().currentPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal couponDiscount = computeValidCouponDiscount(current, offer.coupon(), now);
        return current.subtract(couponDiscount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal computeValidCouponDiscount(BigDecimal basePrice, UnifiedOfferDto.Coupon coupon, Instant now) {
        if (basePrice == null || basePrice.signum() <= 0 || coupon == null || coupon.discountValue() == null
                || coupon.discountValue().signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (coupon.validUntil() != null && coupon.validUntil().isBefore(now)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if ("PERCENTAGE".equalsIgnoreCase(coupon.discountType()) || "PERCENT".equalsIgnoreCase(coupon.discountType())) {
            return basePrice.multiply(coupon.discountValue())
                    .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
        }
        return coupon.discountValue().setScale(2, RoundingMode.HALF_UP);
    }

    public PriceHistoryStats computeStats(List<HistoricoPrecoOferta> history90d, Instant cutoff30d) {
        if (history90d == null || history90d.isEmpty()) {
            return PriceHistoryStats.empty();
        }

        List<BigDecimal> costs30d = new ArrayList<>();
        BigDecimal lowest90d = null;

        for (HistoricoPrecoOferta entry : history90d) {
            BigDecimal cost = entry.getCustoEfetivoBrl() != null ? entry.getCustoEfetivoBrl() : entry.getPrecoRegistrado();
            if (cost == null || cost.signum() <= 0) {
                continue;
            }
            if (lowest90d == null || cost.compareTo(lowest90d) < 0) {
                lowest90d = cost;
            }
            if (entry.getRegistradoEm() != null && !entry.getRegistradoEm().isBefore(cutoff30d)) {
                costs30d.add(cost);
            }
        }

        BigDecimal avg30d = null;
        BigDecimal median30d = null;
        if (!costs30d.isEmpty()) {
            BigDecimal sum = costs30d.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            avg30d = sum.divide(BigDecimal.valueOf(costs30d.size()), 2, RoundingMode.HALF_UP);
            median30d = computeMedian(costs30d);
        }

        return new PriceHistoryStats(avg30d, median30d, lowest90d, costs30d.size(), history90d.size());
    }

    private BigDecimal computeMedian(List<BigDecimal> values) {
        List<BigDecimal> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n / 2).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal left = sorted.get((n / 2) - 1);
        BigDecimal right = sorted.get(n / 2);
        return left.add(right).divide(new BigDecimal("2"), 2, RoundingMode.HALF_UP);
    }

    public record PriceHistoryStats(
            BigDecimal avgPrice30d,
            BigDecimal medianPrice30d,
            BigDecimal lowestPrice90d,
            int pointsCount30d,
            int pointsCount90d
    ) {
        public static PriceHistoryStats empty() {
            return new PriceHistoryStats(null, null, null, 0, 0);
        }

        public boolean hasMedian30d() {
            return medianPrice30d != null && medianPrice30d.signum() > 0;
        }
    }
}
