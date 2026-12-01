package com.ecommerce.filtros.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;

public record AtualizarLojaRequest(
        Boolean ativa,
        @DecimalMin(value = "0.1", message = "rateLimitTps deve ser >= 0.1")
        @DecimalMax(value = "1000.0", message = "rateLimitTps deve ser <= 1000.0")
        BigDecimal rateLimitTps,
        @DecimalMin(value = "0.0", message = "descontoMinimoOverride deve ser >= 0.0")
        @DecimalMax(value = "95.0", message = "descontoMinimoOverride deve ser <= 95.0")
        BigDecimal descontoMinimoOverride,
        @DecimalMin(value = "0.0", message = "confiancaBase deve ser >= 0.0")
        @DecimalMax(value = "100.0", message = "confiancaBase deve ser <= 100.0")
        BigDecimal confiancaBase
) {
}
