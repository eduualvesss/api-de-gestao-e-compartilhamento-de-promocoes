package com.ecommerce.filtros.repository;

import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.FilterStatus;
import com.ecommerce.filtros.model.OfertaExterna;
import com.ecommerce.filtros.model.PublicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfertaExternaRepository extends JpaRepository<OfertaExterna, UUID>, JpaSpecificationExecutor<OfertaExterna> {

    Optional<OfertaExterna> findByIdLojaAndIdExterno(String idLoja, String idExterno);

    List<OfertaExterna> findByIdExternoIn(Collection<String> idsExternos);

    @Query("""
            SELECT o FROM OfertaExterna o
            WHERE o.statusFiltro = :statusFiltro
              AND o.emEstoque = true
              AND o.expiraEm > :now
              AND o.statusPublicacao IN :publicationStatuses
            ORDER BY o.scoreQualidade DESC, o.coletadoEm DESC
            """)
    Page<OfertaExterna> findReadyForPublicationQueue(
            @Param("statusFiltro") FilterStatus statusFiltro,
            @Param("publicationStatuses") Collection<PublicationStatus> publicationStatuses,
            @Param("now") Instant now,
            Pageable pageable
    );

    long countByStatusFiltro(FilterStatus statusFiltro);

    long countByStatusFiltroAndEmEstoqueTrueAndExpiraEmAfter(FilterStatus statusFiltro, Instant now);

    long countByStatusPublicacao(PublicationStatus statusPublicacao);

    long countByModoOrigem(DataSourceMode modoOrigem);
}
