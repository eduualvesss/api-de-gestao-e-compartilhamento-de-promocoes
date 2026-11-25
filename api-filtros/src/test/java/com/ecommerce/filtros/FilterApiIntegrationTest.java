package com.ecommerce.filtros;

import com.ecommerce.filtros.dto.FilterBatchRequest;
import com.ecommerce.filtros.dto.UnifiedOfferDto;
import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.RetailerId;
import com.ecommerce.filtros.repository.HistoricoPrecoOfertaRepository;
import com.ecommerce.filtros.repository.LoteAvaliacaoFiltroRepository;
import com.ecommerce.filtros.repository.OfertaExternaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "filter.security.internal-api-key=secret-filter-test-key",
        "filter.rules.block-sandbox-offers=true",
        "filter.share-api.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class FilterApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OfertaExternaRepository ofertaRepository;

    @Autowired
    private HistoricoPrecoOfertaRepository historicoRepository;

    @Autowired
    private LoteAvaliacaoFiltroRepository loteRepository;

    @Test
    void deveValidarActuatorFlywayAutenticacaoIdempotenciaEAntiFraudeHistorica() throws Exception {
        // 1. Actuator e lista de 9 lojas populadas pelo Flyway V2
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.filterPipeline.status").value("UP"));

        // 2. Autenticacao interna obrigatoria nas rotas /api/v1/filter/**
        mockMvc.perform(get("/api/v1/filter/stores"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/filter/stores")
                        .header("X-Internal-Api-Key", "secret-filter-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(9)));

        // 3. Primeiro lote: envia oferta valida em modo REAL -> deve aprovar e persistir
        Instant now = Instant.now();
        String batch1Id = "batch-" + UUID.randomUUID();
        FilterBatchRequest batch1 = new FilterBatchRequest(
                batch1Id,
                now,
                "catalogo-promocoes",
                List.of(sampleRealOffer(
                        "SHP-IT-001",
                        new BigDecimal("199.90"),
                        new BigDecimal("299.90"),
                        new BigDecimal("33.34"),
                        "sha256:1111111111111111111111111111111111111111111111111111111111111111",
                        now
                ))
        );

        String idempotencyKey1 = "idem-" + UUID.randomUUID();
        mockMvc.perform(post("/api/v1/filter/offers:evaluate-batch")
                        .header("X-Internal-Api-Key", "secret-filter-test-key")
                        .header("X-Idempotency-Key", idempotencyKey1)
                        .header("X-Correlation-Id", "corr-e2e-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batch1)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "corr-e2e-1"))
                .andExpect(jsonPath("$.summary.received").value(1))
                .andExpect(jsonPath("$.summary.approved").value(1))
                .andExpect(jsonPath("$.summary.rejected").value(0))
                .andExpect(jsonPath("$.results[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.results[0].realDiscountVerified").value(true));

        long lotesAfterFirst = loteRepository.count();
        long historyAfterFirst = historicoRepository.count();

        // 4. Reenvio com mesma X-Idempotency-Key nao deve duplicar historico nem lote
        mockMvc.perform(post("/api/v1/filter/offers:evaluate-batch")
                        .header("X-Internal-Api-Key", "secret-filter-test-key")
                        .header("X-Idempotency-Key", idempotencyKey1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batch1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value(batch1Id))
                .andExpect(jsonPath("$.summary.approved").value(1));

        assertThat(loteRepository.count()).isEqualTo(lotesAfterFirst);
        assertThat(historicoRepository.count()).isEqualTo(historyAfterFirst);

        // Captura UUID gerado no UPSERT 1 e confirma fila pronta
        MvcResult offerRes = mockMvc.perform(get("/api/v1/filter/offers/by-store/SHOPEE/SHP-IT-001")
                        .header("X-Internal-Api-Key", "secret-filter-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filterStatus").value("APPROVED"))
                .andExpect(jsonPath("$.publicationStatus").value("PENDING"))
                .andReturn();
        JsonNode offerJson = objectMapper.readTree(offerRes.getResponse().getContentAsString());
        String persistedUuid = offerJson.get("id").asText();

        mockMvc.perform(get("/api/v1/filter/queue/ready")
                        .header("X-Internal-Api-Key", "secret-filter-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].externalId").value("SHP-IT-001"));

        // 5. Segundo lote: mesma loja+idExterno com preco quase identico (195.00) e originalPrice inflado (399.90)
        // Mediana 30d = 199.90 -> desconto real 2.45% -> REJEITADA por FAKE_DISCOUNT_DETECTED mantendo o mesmo UUID!
        FilterBatchRequest batch2 = new FilterBatchRequest(
                "batch-" + UUID.randomUUID(),
                now.plusSeconds(120),
                "catalogo-promocoes",
                List.of(sampleRealOffer(
                        "SHP-IT-001",
                        new BigDecimal("195.00"),
                        new BigDecimal("399.90"),
                        new BigDecimal("51.24"),
                        "sha256:2222222222222222222222222222222222222222222222222222222222222222",
                        now.plusSeconds(120)
                ))
        );

        mockMvc.perform(post("/api/v1/filter/offers:evaluate-batch")
                        .header("X-Internal-Api-Key", "secret-filter-test-key")
                        .header("X-Idempotency-Key", "idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batch2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.approved").value(0))
                .andExpect(jsonPath("$.summary.rejected").value(1))
                .andExpect(jsonPath("$.results[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.results[0].realDiscountVerified").value(false))
                .andExpect(jsonPath("$.results[0].historicalAvgPrice30d").value(199.90));

        assertThat(ofertaRepository.findByIdLojaAndIdExterno("SHOPEE", "SHP-IT-001"))
                .isPresent()
                .get()
                .satisfies(o -> assertThat(o.getId().toString()).isEqualTo(persistedUuid));

        // 6. Consulta historico de precos e metricas consolidadas
        mockMvc.perform(get("/api/v1/filter/offers/" + persistedUuid + "/price-history")
                        .header("X-Internal-Api-Key", "secret-filter-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPoints").value(2))
                .andExpect(jsonPath("$.medianPrice30d").value(197.45))
                .andExpect(jsonPath("$.lowestPrice90d").value(195.00));

        mockMvc.perform(get("/api/v1/filter/metrics/summary")
                        .header("X-Internal-Api-Key", "secret-filter-test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPriceHistoryPoints").value(2));
    }

    private UnifiedOfferDto sampleRealOffer(
            String externalId,
            BigDecimal currentPrice,
            BigDecimal originalPrice,
            BigDecimal discountPct,
            String contentHash,
            Instant now
    ) {
        return new UnifiedOfferDto(
                UUID.randomUUID().toString(),
                RetailerId.SHOPEE,
                "SHOPEE_OPEN_API",
                DataSourceMode.REAL,
                externalId,
                "7899876543210",
                "EAN-7899876543210",
                "Fone Bluetooth JBL Tune 520BT",
                "https://shopee.com.br/product/1002/" + externalId,
                "https://s.shopee.com.br/" + externalId,
                "https://cf.shopee.com.br/file/jbl.jpg",
                new UnifiedOfferDto.Pricing(
                        "BRL",
                        currentPrice,
                        originalPrice,
                        originalPrice.subtract(currentPrice),
                        discountPct,
                        null,
                        null,
                        false,
                        BigDecimal.ZERO
                ),
                null,
                new UnifiedOfferDto.Category("44", "AUDIO"),
                new UnifiedOfferDto.Rating(new BigDecimal("4.8"), 410, 3890),
                new UnifiedOfferDto.Seller("1002", "JBL Oficial", true, "OFFICIAL_MALL"),
                new UnifiedOfferDto.Shipping(true, BigDecimal.ZERO, "SHOPEE_XPRESS"),
                new UnifiedOfferDto.Stock(true, 25),
                new UnifiedOfferDto.Timestamps(now, now.plusSeconds(21600)),
                contentHash
        );
    }
}
