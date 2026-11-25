package com.ecommerce.filtros.service;

import com.ecommerce.filtros.config.FilterProperties;
import com.ecommerce.filtros.dto.UnifiedOfferDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP de saida da API de Filtros (Servico 2) para a API de Compartilhamento (Servico 4),
 * com degradacao graciosa caso o servico de publicacao esteja desabilitado ou indisponivel.
 */
@Component
public class ShareServiceClient {

    public static final String PUBLISH_PATH = "/api/v1/share/publish";

    private static final Logger log = LoggerFactory.getLogger(ShareServiceClient.class);

    private final FilterProperties properties;
    private final RestClient restClient;

    public ShareServiceClient(FilterProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    public String publishApprovedOffers(String batchId, String correlationId, List<UnifiedOfferDto> approvedOffers) {
        if (approvedOffers == null || approvedOffers.isEmpty()) {
            return "SKIPPED_NO_APPROVED";
        }
        FilterProperties.ShareApi cfg = properties.getShareApi();
        if (!cfg.isEnabled()) {
            return "SKIPPED_DISABLED";
        }
        try {
            RestClient.RequestBodySpec req = restClient.post()
                    .uri(cfg.getBaseUrl() + PUBLISH_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Correlation-Id", correlationId);

            if (cfg.getApiKey() != null && !cfg.getApiKey().isBlank()) {
                req.header("X-Internal-Api-Key", cfg.getApiKey());
            }

            req.body(Map.of(
                    "batchId", batchId,
                    "offers", approvedOffers
            )).retrieve().toBodilessEntity();

            return "SENT";
        } catch (Exception ex) {
            log.warn("Falha ao encaminhar {} ofertas aprovadas do lote {} para API de Compartilhamento ({}): {}",
                    approvedOffers.size(), batchId, cfg.getBaseUrl(), ex.getMessage());
            return "FAILED_DEGRADED";
        }
    }
}
