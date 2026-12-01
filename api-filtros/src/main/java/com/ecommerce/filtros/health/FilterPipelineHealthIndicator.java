package com.ecommerce.filtros.health;

import com.ecommerce.filtros.config.FilterProperties;
import com.ecommerce.filtros.model.FilterStatus;
import com.ecommerce.filtros.repository.LoteAvaliacaoFiltroRepository;
import com.ecommerce.filtros.repository.OfertaExternaRepository;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("filterPipeline")
public class FilterPipelineHealthIndicator implements HealthIndicator {

    private final OfertaExternaRepository ofertaRepository;
    private final LoteAvaliacaoFiltroRepository loteRepository;
    private final FilterProperties properties;

    public FilterPipelineHealthIndicator(
            OfertaExternaRepository ofertaRepository,
            LoteAvaliacaoFiltroRepository loteRepository,
            FilterProperties properties
    ) {
        this.ofertaRepository = ofertaRepository;
        this.loteRepository = loteRepository;
        this.properties = properties;
    }

    @Override
    public Health health() {
        try {
            return Health.up()
                    .withDetail("offersPersisted", ofertaRepository.count())
                    .withDetail("offersApproved", ofertaRepository.countByStatusFiltro(FilterStatus.APPROVED))
                    .withDetail("offersRejected", ofertaRepository.countByStatusFiltro(FilterStatus.REJECTED))
                    .withDetail("batchesProcessed", loteRepository.count())
                    .withDetail("blockSandboxOffers", properties.getRules().isBlockSandboxOffers())
                    .withDetail("minRealDiscountPct", properties.getRules().getMinRealDiscountPct())
                    .withDetail("shareApiEnabled", properties.getShareApi().isEnabled())
                    .build();
        } catch (Exception ex) {
            return Health.down(ex).build();
        }
    }
}
