package com.ecommerce.filtros.repository;

import com.ecommerce.filtros.model.ItemAvaliacaoFiltro;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ItemAvaliacaoFiltroRepository extends JpaRepository<ItemAvaliacaoFiltro, Long> {

    List<ItemAvaliacaoFiltro> findByIdLoteOrderByIdAsc(UUID idLote);
}
