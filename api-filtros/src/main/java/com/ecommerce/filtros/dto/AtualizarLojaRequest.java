package com.ecommerce.filtros.dto;

import java.math.BigDecimal;

public record AtualizarLojaRequest(
        Boolean ativa,
        BigDecimal rateLimitTps,
        BigDecimal descontoMinimoOverride,
        BigDecimal confiancaBase
) {
}
