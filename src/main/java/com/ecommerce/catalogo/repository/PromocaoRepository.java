package com.ecommerce.catalogo.repository;

import com.ecommerce.catalogo.model.Promocao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PromocaoRepository extends JpaRepository<Promocao, Long> {

    List<Promocao> findByAtivaTrueAndSkuProduto(String skuProduto);

    @Modifying
    @Query("UPDATE Promocao p SET p.ativa = false WHERE p.skuProduto = :sku AND p.ativa = true")
    int desativarPorSku(@Param("sku") String sku);
}
