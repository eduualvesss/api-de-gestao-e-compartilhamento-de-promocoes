package com.ecommerce.filtros.repository;

import com.ecommerce.filtros.model.LoteAvaliacaoFiltro;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface LoteAvaliacaoFiltroRepository extends JpaRepository<LoteAvaliacaoFiltro, UUID> {

    Optional<LoteAvaliacaoFiltro> findByChaveIdempotencia(String chaveIdempotencia);

    Optional<LoteAvaliacaoFiltro> findFirstByBatchIdOrderByProcessadoEmDesc(String batchId);
}
