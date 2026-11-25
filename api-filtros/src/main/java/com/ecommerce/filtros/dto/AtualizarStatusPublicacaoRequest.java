package com.ecommerce.filtros.dto;

import com.ecommerce.filtros.model.PublicationStatus;
import jakarta.validation.constraints.NotNull;

public record AtualizarStatusPublicacaoRequest(
        @NotNull(message = "statusPublicacao e obrigatorio")
        PublicationStatus statusPublicacao
) {
}
