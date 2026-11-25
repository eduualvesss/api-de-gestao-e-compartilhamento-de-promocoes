package com.ecommerce.filtros.repository;

import com.ecommerce.filtros.model.HistoricoPrecoOferta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface HistoricoPrecoOfertaRepository extends JpaRepository<HistoricoPrecoOferta, Long> {

    List<HistoricoPrecoOferta> findByIdOfertaOrderByRegistradoEmDesc(UUID idOferta);

    List<HistoricoPrecoOferta> findByIdOfertaAndRegistradoEmAfterOrderByRegistradoEmDesc(UUID idOferta, Instant since);

    List<HistoricoPrecoOferta> findByIdOfertaInAndRegistradoEmAfterOrderByRegistradoEmDesc(
            Collection<UUID> idsOferta,
            Instant since
    );

    @Query("""
            SELECT h FROM HistoricoPrecoOferta h
            JOIN OfertaExterna o ON h.idOferta = o.id
            WHERE o.eanGtin = :eanGtin
              AND h.registradoEm > :since
            ORDER BY h.registradoEm DESC
            """)
    List<HistoricoPrecoOferta> findRecentByEanGtin(@Param("eanGtin") String eanGtin, @Param("since") Instant since);
}
