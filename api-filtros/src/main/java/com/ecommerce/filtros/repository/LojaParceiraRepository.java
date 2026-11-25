package com.ecommerce.filtros.repository;

import com.ecommerce.filtros.model.LojaParceira;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LojaParceiraRepository extends JpaRepository<LojaParceira, String> {

    List<LojaParceira> findAllByOrderByIdLojaAsc();
}
