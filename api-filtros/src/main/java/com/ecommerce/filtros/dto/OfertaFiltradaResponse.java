package com.ecommerce.filtros.dto;

import com.ecommerce.filtros.model.DataSourceMode;
import com.ecommerce.filtros.model.FilterStatus;
import com.ecommerce.filtros.model.OfertaExterna;
import com.ecommerce.filtros.model.PublicationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OfertaFiltradaResponse(
        UUID id,
        String retailer,
        String externalId,
        String connectorSource,
        DataSourceMode dataSourceMode,
        String skuCanonical,
        String eanGtin,
        String title,
        String urlOriginal,
        String urlAffiliate,
        String imageUrl,
        String canonicalCategory,
        String currency,
        BigDecimal currentPrice,
        BigDecimal originalPrice,
        BigDecimal pixOrCashPrice,
        String installmentText,
        BigDecimal discountPercentage,
        BigDecimal effectiveCostBrl,
        BigDecimal realDiscountPercentage,
        boolean realDiscountVerified,
        BigDecimal historicalAvgPrice30d,
        BigDecimal historicalMedianPrice30d,
        BigDecimal historicalLowestPrice90d,
        boolean isInternational,
        BigDecimal estimatedImportTax,
        String couponCode,
        BigDecimal couponDiscountValue,
        boolean freeShipping,
        BigDecimal minShippingCost,
        BigDecimal averageStars,
        Integer reviewsCount,
        Integer soldCount,
        String sellerName,
        boolean isOfficialStore,
        Integer availableQuantity,
        boolean inStock,
        BigDecimal qualityScore,
        FilterStatus filterStatus,
        PublicationStatus publicationStatus,
        List<String> rejectionReasons,
        String lastBatchId,
        Instant collectedAt,
        Instant evaluatedAt,
        Instant expiresAt,
        Instant updatedAt
) {
    public static OfertaFiltradaResponse fromEntity(OfertaExterna e) {
        List<String> reasons = (e.getMotivosRejeicao() == null || e.getMotivosRejeicao().isBlank())
                ? List.of()
                : Arrays.stream(e.getMotivosRejeicao().split("\\s*\\|\\s*"))
                .filter(s -> !s.isBlank())
                .toList();

        return new OfertaFiltradaResponse(
                e.getId(),
                e.getIdLoja(),
                e.getIdExterno(),
                e.getFonteConector(),
                e.getModoOrigem(),
                e.getSkuCanonico(),
                e.getEanGtin(),
                e.getTitulo(),
                e.getUrlOriginal(),
                e.getUrlAfiliado(),
                e.getUrlImagem(),
                e.getCategoriaCanonica(),
                e.getMoeda(),
                e.getPrecoAtual(),
                e.getPrecoOriginal(),
                e.getPrecoPix(),
                e.getTextoParcelamento(),
                e.getPercentualDesconto(),
                e.getCustoEfetivoBrl(),
                e.getDescontoRealCalculado(),
                e.isDescontoRealVerificado(),
                e.getPrecoMedio30d(),
                e.getPrecoMediana30d(),
                e.getMenorPreco90d(),
                e.isInternacional(),
                e.getImpostoEstimado(),
                e.getCodigoCupom(),
                e.getValorCupom(),
                e.isFreteGratis(),
                e.getCustoFreteMinimo(),
                e.getAvaliacaoMedia(),
                e.getTotalAvaliacoes(),
                e.getTotalVendidos(),
                e.getVendedorNome(),
                e.isLojaOficial(),
                e.getEstoqueDisponivel(),
                e.isEmEstoque(),
                e.getScoreQualidade(),
                e.getStatusFiltro(),
                e.getStatusPublicacao(),
                reasons,
                e.getUltimoLoteId(),
                e.getColetadoEm(),
                e.getAvaliadoEm(),
                e.getExpiraEm(),
                e.getAtualizadoEm()
        );
    }
}
