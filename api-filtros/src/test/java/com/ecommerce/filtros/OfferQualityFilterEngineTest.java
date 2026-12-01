package com.ecommerce.filtros;

import com.ecommerce.filtros.config.FilterProperties;
import com.ecommerce.filtros.dto.UnifiedOfferDto;
import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.LojaParceira;
import com.ecommerce.filtros.model.RetailerId;
import com.ecommerce.filtros.service.OfferQualityFilterEngine;
import com.ecommerce.filtros.service.PriceStatisticsCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class OfferQualityFilterEngineTest {

    private FilterProperties properties;
    private PriceStatisticsCalculator calculator;
    private OfferQualityFilterEngine engine;
    private Instant now;
    private LojaParceira store;

    @BeforeEach
    void setUp() {
        properties = new FilterProperties();
        properties.getRules().setBlockSandboxOffers(true);
        calculator = new PriceStatisticsCalculator();
        engine = new OfferQualityFilterEngine(properties, calculator);
        now = Instant.parse("2026-11-25T15:00:00Z");

        store = new LojaParceira();
        store.setIdLoja("SHOPEE");
        store.setAtiva(true);
        store.setConfiancaBase(new BigDecimal("82.00"));
    }

    @Test
    void deveAprovarOfertaRealComDescontoVerificadoECalcularQualityScore() {
        UnifiedOfferDto offer = buildOffer(
                RetailerId.SHOPEE,
                DataSourceMode.REAL,
                new BigDecimal("3499.00"),
                new BigDecimal("4699.00"),
                new BigDecimal("25.54"),
                false,
                BigDecimal.ZERO,
                null,
                new BigDecimal("4.9"),
                true,
                15,
                true,
                "https://s.shopee.com.br/ofertaOk"
        );

        OfferQualityFilterEngine.EvaluationOutcome outcome = engine.evaluate(
                offer, store, PriceStatisticsCalculator.PriceHistoryStats.empty(), now
        );

        assertThat(outcome.approved()).isTrue();
        assertThat(outcome.realDiscountVerified()).isFalse();
        assertThat(outcome.qualityScore()).isGreaterThan(new BigDecimal("60.00"));
        assertThat(outcome.rejectionReasons()).isEmpty();

        // Com mediana historica de 30 dias favoravel, realDiscountVerified passa a true
        PriceStatisticsCalculator.PriceHistoryStats historyStats = new PriceStatisticsCalculator.PriceHistoryStats(
                new BigDecimal("4699.00"),
                new BigDecimal("4599.00"),
                new BigDecimal("3599.00"),
                8,
                12
        );
        OfferQualityFilterEngine.EvaluationOutcome verifiedOutcome = engine.evaluate(
                offer, store, historyStats, now
        );
        assertThat(verifiedOutcome.approved()).isTrue();
        assertThat(verifiedOutcome.realDiscountVerified()).isTrue();
        assertThat(verifiedOutcome.realDiscountPercentage()).isEqualByComparingTo("23.92");
    }

    @Test
    void deveDetectarFalsoDescontoMetadeDoDobroContraMediana30Dias() {
        // Vendedor anuncia "De 399.00 por 195.00" (51% anunciado), mas mediana de 30 dias foi 199.90 (2.45% real)
        UnifiedOfferDto offer = buildOffer(
                RetailerId.MERCADO_LIVRE,
                DataSourceMode.REAL,
                new BigDecimal("195.00"),
                new BigDecimal("399.00"),
                new BigDecimal("51.13"),
                false,
                BigDecimal.ZERO,
                null,
                new BigDecimal("4.8"),
                true,
                20,
                true,
                "https://mercadolivre.com.br/oferta?matt_tool=123"
        );

        PriceStatisticsCalculator.PriceHistoryStats historyStats = new PriceStatisticsCalculator.PriceHistoryStats(
                new BigDecimal("201.00"),
                new BigDecimal("199.90"),
                new BigDecimal("179.90"),
                10,
                15
        );

        OfferQualityFilterEngine.EvaluationOutcome outcome = engine.evaluate(offer, store, historyStats, now);

        assertThat(outcome.approved()).isFalse();
        assertThat(outcome.realDiscountVerified()).isFalse();
        assertThat(outcome.rejectionReasons()).anyMatch(r -> r.startsWith("FAKE_DISCOUNT_DETECTED"));
    }

    @Test
    void deveRejeitarOfertaInternacionalQuandoImpostoRemessaConformeCorroiODesconto() {
        // Preco 240 vs original 399 parece 39.8% OFF, mas com 106.99 de imposto fica 346.99 (apenas 13.04% OFF)
        UnifiedOfferDto corrodedOffer = buildOffer(
                RetailerId.ALIEXPRESS,
                DataSourceMode.REAL,
                new BigDecimal("240.00"),
                new BigDecimal("399.00"),
                new BigDecimal("39.85"),
                true,
                new BigDecimal("106.99"),
                null,
                new BigDecimal("4.8"),
                false,
                null,
                true,
                "https://s.click.aliexpress.com/e/_ssd"
        );

        OfferQualityFilterEngine.EvaluationOutcome corrodedOutcome = engine.evaluate(
                corrodedOffer, store, PriceStatisticsCalculator.PriceHistoryStats.empty(), now
        );
        assertThat(corrodedOutcome.approved()).isFalse();
        assertThat(corrodedOutcome.effectiveCostBrl()).isEqualByComparingTo("346.99");
        assertThat(corrodedOutcome.rejectionReasons()).anyMatch(r -> r.startsWith("EFFECTIVE_DISCOUNT_BELOW_MINIMUM"));

        // Com cupom de 15 e preco 145 + imposto 64.64 = 194.64 vs 260.00 -> 25.14% OFF -> APROVADO
        UnifiedOfferDto goodOffer = buildOffer(
                RetailerId.ALIEXPRESS,
                DataSourceMode.REAL,
                new BigDecimal("145.00"),
                new BigDecimal("260.00"),
                new BigDecimal("44.23"),
                true,
                new BigDecimal("64.64"),
                new UnifiedOfferDto.Coupon("BRJBL15", "R$ 15 OFF", new BigDecimal("15.00"), "FIXED", null),
                new BigDecimal("4.8"),
                false,
                null,
                true,
                "https://s.click.aliexpress.com/e/_jbl"
        );

        OfferQualityFilterEngine.EvaluationOutcome goodOutcome = engine.evaluate(
                goodOffer, store, PriceStatisticsCalculator.PriceHistoryStats.empty(), now
        );
        assertThat(goodOutcome.approved()).isTrue();
        assertThat(goodOutcome.effectiveCostBrl()).isEqualByComparingTo("194.64");
        assertThat(goodOutcome.realDiscountVerified()).isFalse();
    }

    @Test
    void deveRejeitarVendedorNaoOficialNoColdStartComPoucasAvaliacoes() {
        UnifiedOfferDto lowReviews = buildOffer(
                RetailerId.SHOPEE,
                DataSourceMode.REAL,
                new BigDecimal("199.00"),
                new BigDecimal("299.00"),
                new BigDecimal("33.44"),
                false,
                BigDecimal.ZERO,
                null,
                new BigDecimal("4.9"),
                false,
                10,
                true,
                "https://s.shopee.com.br/poucas-avaliacoes"
        );
        UnifiedOfferDto withTwoReviews = new UnifiedOfferDto(
                lowReviews.internalId(), lowReviews.retailer(), lowReviews.connectorSource(),
                lowReviews.dataSourceMode(), lowReviews.externalId(), lowReviews.eanGtin(),
                lowReviews.skuCanonical(), lowReviews.title(), lowReviews.urlOriginal(),
                lowReviews.urlAffiliate(), lowReviews.imageUrl(), lowReviews.pricing(),
                lowReviews.coupon(), lowReviews.category(),
                new UnifiedOfferDto.Rating(new BigDecimal("4.9"), 2, 10),
                lowReviews.seller(), lowReviews.shipping(), lowReviews.stock(),
                lowReviews.timestamps(), lowReviews.contentHash()
        );

        OfferQualityFilterEngine.EvaluationOutcome outcome = engine.evaluate(
                withTwoReviews, store, PriceStatisticsCalculator.PriceHistoryStats.empty(), now
        );
        assertThat(outcome.approved()).isFalse();
        assertThat(outcome.rejectionReasons()).anyMatch(r -> r.startsWith("INSUFFICIENT_REVIEWS_WITHOUT_HISTORY"));
    }

    @Test
    void deveBloquearOfertaSandboxEmModoProducaoERejeitarViolacoesDeEstoqueNotaELink() {
        UnifiedOfferDto badOffer = buildOffer(
                RetailerId.SHOPEE,
                DataSourceMode.SANDBOX,
                new BigDecimal("100.00"),
                new BigDecimal("1200.00"),
                new BigDecimal("91.67"),
                false,
                BigDecimal.ZERO,
                null,
                new BigDecimal("3.8"),
                false,
                2,
                true,
                "http://169.254.169.254/latest"
        );

        OfferQualityFilterEngine.EvaluationOutcome outcome = engine.evaluate(
                badOffer, store, PriceStatisticsCalculator.PriceHistoryStats.empty(), now
        );

        assertThat(outcome.approved()).isFalse();
        assertThat(outcome.rejectionReasons()).contains(
                "SANDBOX_OFFER_NOT_PUBLISHABLE",
                "MISSING_OR_INVALID_AFFILIATE_URL",
                "SUSPECTED_FAKE_DISCOUNT_ABOVE_90PCT"
        );
        assertThat(outcome.rejectionReasons()).anyMatch(r -> r.startsWith("INSUFFICIENT_STOCK"));
        assertThat(outcome.rejectionReasons()).anyMatch(r -> r.startsWith("LOW_PRODUCT_RATING"));
    }

    private UnifiedOfferDto buildOffer(
            RetailerId retailer,
            DataSourceMode mode,
            BigDecimal currentPrice,
            BigDecimal originalPrice,
            BigDecimal discountPct,
            boolean isInternational,
            BigDecimal estimatedTax,
            UnifiedOfferDto.Coupon coupon,
            BigDecimal averageStars,
            boolean officialStore,
            Integer availableQty,
            boolean inStock,
            String urlAffiliate
    ) {
        return new UnifiedOfferDto(
                "internal-1",
                retailer,
                retailer.name() + "_CONNECTOR",
                mode,
                "EXT-123",
                "7891234567890",
                "EAN-7891234567890",
                "Produto Teste",
                "https://loja.example.com/p/EXT-123",
                urlAffiliate,
                "https://cdn.example.com/img.jpg",
                new UnifiedOfferDto.Pricing(
                        "BRL",
                        currentPrice,
                        originalPrice,
                        originalPrice.subtract(currentPrice),
                        discountPct,
                        null,
                        null,
                        isInternational,
                        estimatedTax
                ),
                coupon,
                new UnifiedOfferDto.Category("10", "AUDIO"),
                new UnifiedOfferDto.Rating(averageStars, 120, 500),
                new UnifiedOfferDto.Seller("seller-1", "Loja Teste", officialStore, "PLATINUM"),
                new UnifiedOfferDto.Shipping(true, BigDecimal.ZERO, "FULL"),
                new UnifiedOfferDto.Stock(inStock, availableQty),
                new UnifiedOfferDto.Timestamps(now, now.plusSeconds(21600)),
                "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        );
    }
}
