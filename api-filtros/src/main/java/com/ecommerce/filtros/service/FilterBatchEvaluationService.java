package com.ecommerce.filtros.service;

import com.ecommerce.filtros.config.FilterProperties;
import com.ecommerce.filtros.dto.FilterBatchRequest;
import com.ecommerce.filtros.dto.FilterBatchResponse;
import com.ecommerce.filtros.dto.UnifiedOfferDto;
import com.ecommerce.filtros.model.*;
import com.ecommerce.filtros.repository.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Orquestrador principal de avaliacao em lote da API de Filtros:
 * garante idempotencia por X-Idempotency-Key, consulta serie historica 30d/90d,
 * aplica o motor anti-fraude, executa UPSERT em oferta_externa, grava historico e auditoria.
 */
@Service
public class FilterBatchEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(FilterBatchEvaluationService.class);
    private static final BigDecimal TEN_PERCENT = new BigDecimal("0.90");
    private static final BigDecimal ZERO_2 = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal MAX_SCORE = new BigDecimal("100.00");
    private static final BigDecimal MIN_PCT_5_2 = new BigDecimal("-999.99");
    private static final BigDecimal MAX_PCT_5_2 = new BigDecimal("999.99");
    private static final BigDecimal MIN_PCT_6_2 = new BigDecimal("-9999.99");
    private static final BigDecimal MAX_PCT_6_2 = new BigDecimal("9999.99");
    private static final BigDecimal MAX_STARS = new BigDecimal("5.00");

    private final FilterProperties properties;
    private final LojaParceiraRepository lojaRepository;
    private final OfertaExternaRepository ofertaRepository;
    private final HistoricoPrecoOfertaRepository historicoRepository;
    private final LoteAvaliacaoFiltroRepository loteRepository;
    private final ItemAvaliacaoFiltroRepository itemAvaliacaoRepository;
    private final PriceStatisticsCalculator priceCalculator;
    private final OfferQualityFilterEngine filterEngine;
    private final ShareServiceClient shareServiceClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public FilterBatchEvaluationService(
            FilterProperties properties,
            LojaParceiraRepository lojaRepository,
            OfertaExternaRepository ofertaRepository,
            HistoricoPrecoOfertaRepository historicoRepository,
            LoteAvaliacaoFiltroRepository loteRepository,
            ItemAvaliacaoFiltroRepository itemAvaliacaoRepository,
            PriceStatisticsCalculator priceCalculator,
            OfferQualityFilterEngine filterEngine,
            ShareServiceClient shareServiceClient,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.properties = properties;
        this.lojaRepository = lojaRepository;
        this.ofertaRepository = ofertaRepository;
        this.historicoRepository = historicoRepository;
        this.loteRepository = loteRepository;
        this.itemAvaliacaoRepository = itemAvaliacaoRepository;
        this.priceCalculator = priceCalculator;
        this.filterEngine = filterEngine;
        this.shareServiceClient = shareServiceClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public FilterBatchResponse evaluateBatch(
            FilterBatchRequest request,
            String idempotencyKeyHeader,
            String correlationIdHeader
    ) {
        String idempotencyKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : request.batchId();
        String correlationId = (correlationIdHeader != null && !correlationIdHeader.isBlank())
                ? correlationIdHeader.trim()
                : request.batchId();

        Optional<LoteAvaliacaoFiltro> existingBatch = loteRepository.findByChaveIdempotencia(idempotencyKey);
        if (existingBatch.isPresent()) {
            log.info("Lote idempotente reutilizado (key={}, batchId={})", idempotencyKey, request.batchId());
            return deserializeBatchResponse(existingBatch.get());
        }

        Instant now = clock.instant();
        Instant cutoff30d = now.minus(30, ChronoUnit.DAYS);
        Instant cutoff90d = now.minus(90, ChronoUnit.DAYS);

        List<UnifiedOfferDto> offers = request.offers() != null ? request.offers() : List.of();
        Map<String, LojaParceira> storeMap = loadStoreMap();
        Map<String, OfertaExterna> existingOffersByKey = preloadExistingOffers(offers);
        Map<UUID, List<HistoricoPrecoOferta>> historyByOfferId = preloadOfferHistory(existingOffersByKey.values(), cutoff90d);
        Map<String, List<HistoricoPrecoOferta>> eanHistoryCache = new HashMap<>();

        List<FilterBatchResponse.OfferEvaluationResult> evaluationResults = new ArrayList<>(offers.size());
        List<ItemAvaliacaoFiltro> auditItems = new ArrayList<>(offers.size());
        Map<String, OfertaExterna> offersToPersistByKey = new LinkedHashMap<>();
        List<HistoricoPrecoOferta> historyToInsert = new ArrayList<>();
        Map<String, OfertaExterna> approvedEntitiesByKey = new LinkedHashMap<>();
        Map<String, UnifiedOfferDto> approvedDtosByKey = new LinkedHashMap<>();

        UUID loteUuid = UUID.randomUUID();
        int approvedCount = 0;
        int rejectedCount = 0;

        for (UnifiedOfferDto offer : offers) {
            if (offer == null || offer.retailer() == null || offer.externalId() == null || offer.externalId().isBlank()) {
                rejectedCount++;
                evaluationResults.add(new FilterBatchResponse.OfferEvaluationResult(
                        offer != null ? offer.internalId() : null,
                        offer != null ? offer.externalId() : null,
                        offer != null ? offer.retailer() : null,
                        FilterStatus.REJECTED.name(),
                        BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                        false,
                        null,
                        null,
                        List.of("MALFORMED_OFFER_MISSING_RETAILER_OR_EXTERNAL_ID")
                ));
                continue;
            }

            String storeCode = offer.retailer().name();
            LojaParceira storeConfig = ensureStoreExists(storeMap, offer.retailer(), now);
            String compositeKey = storeCode + ":" + offer.externalId();
            OfertaExterna existingOffer = existingOffersByKey.get(compositeKey);

            List<HistoricoPrecoOferta> offerHistory = existingOffer != null
                    ? historyByOfferId.getOrDefault(existingOffer.getId(), List.of())
                    : List.of();

            if (offerHistory.isEmpty() && offer.eanGtin() != null && !offer.eanGtin().isBlank()) {
                offerHistory = eanHistoryCache.computeIfAbsent(
                        offer.eanGtin().trim(),
                        ean -> historicoRepository.findRecentByEanGtin(ean, cutoff90d)
                );
            }

            PriceStatisticsCalculator.PriceHistoryStats historyStats = priceCalculator.computeStats(offerHistory, cutoff30d);
            OfferQualityFilterEngine.EvaluationOutcome outcome = filterEngine.evaluate(offer, storeConfig, historyStats, now);

            if (outcome.approved()) {
                approvedCount++;
            } else {
                rejectedCount++;
            }

            OfertaExterna entity = upsertOfferEntity(existingOffer, offer, request.batchId(), outcome, historyStats, now);
            existingOffersByKey.put(compositeKey, entity);
            offersToPersistByKey.put(compositeKey, entity);

            if (shouldAppendHistory(offer, outcome, offerHistory, now)) {
                HistoricoPrecoOferta historyPoint = buildHistoryPoint(entity.getId(), offer, outcome, now);
                historyToInsert.add(historyPoint);
                historyByOfferId.computeIfAbsent(entity.getId(), k -> new ArrayList<>()).add(0, historyPoint);
            }

            if (outcome.approved()) {
                approvedEntitiesByKey.put(compositeKey, entity);
                approvedDtosByKey.put(compositeKey, offer);
            } else {
                approvedEntitiesByKey.remove(compositeKey);
                approvedDtosByKey.remove(compositeKey);
            }

            auditItems.add(buildAuditItem(loteUuid, entity.getId(), offer, outcome, historyStats, now));
            evaluationResults.add(new FilterBatchResponse.OfferEvaluationResult(
                    offer.internalId(),
                    offer.externalId(),
                    offer.retailer(),
                    outcome.status().name(),
                    outcome.qualityScore(),
                    outcome.realDiscountVerified(),
                    historyStats.avgPrice30d(),
                    historyStats.lowestPrice90d(),
                    outcome.rejectionReasons()
            ));
        }

        if (!offersToPersistByKey.isEmpty()) {
            ofertaRepository.saveAll(offersToPersistByKey.values());
        }
        if (!historyToInsert.isEmpty()) {
            historicoRepository.saveAll(historyToInsert);
        }

        List<OfertaExterna> approvedEntities = new ArrayList<>(approvedEntitiesByKey.values());
        List<UnifiedOfferDto> approvedDtosForShare = new ArrayList<>(approvedDtosByKey.values());
        String shareStatus = shareServiceClient.publishApprovedOffers(request.batchId(), correlationId, approvedDtosForShare);
        if (!approvedEntities.isEmpty()) {
            updatePublicationStatusAfterDispatch(approvedEntities, shareStatus, now);
            ofertaRepository.saveAll(approvedEntities);
        }

        FilterBatchResponse response = new FilterBatchResponse(
                request.batchId(),
                now,
                new FilterBatchResponse.Summary(offers.size(), approvedCount, rejectedCount),
                evaluationResults
        );

        persistBatchAudit(loteUuid, request, idempotencyKey, correlationId, shareStatus, response, auditItems, now);
        return response;
    }

    private Map<String, LojaParceira> loadStoreMap() {
        Map<String, LojaParceira> map = new HashMap<>();
        for (LojaParceira loja : lojaRepository.findAll()) {
            map.put(loja.getIdLoja(), loja);
        }
        return map;
    }

    private LojaParceira ensureStoreExists(Map<String, LojaParceira> storeMap, RetailerId retailer, Instant now) {
        LojaParceira existing = storeMap.get(retailer.name());
        if (existing != null) {
            return existing;
        }
        LojaParceira created = new LojaParceira();
        created.setIdLoja(retailer.name());
        created.setNomeExibicao(retailer.getDisplayName());
        created.setAtiva(true);
        created.setRateLimitTps(new BigDecimal("5.00"));
        created.setConfiancaBase(new BigDecimal("80.00"));
        created.setCriadoEm(now);
        created.setAtualizadoEm(now);
        LojaParceira saved = lojaRepository.save(created);
        storeMap.put(saved.getIdLoja(), saved);
        return saved;
    }

    private Map<String, OfertaExterna> preloadExistingOffers(List<UnifiedOfferDto> offers) {
        Set<String> externalIds = new LinkedHashSet<>();
        for (UnifiedOfferDto offer : offers) {
            if (offer != null && offer.externalId() != null && !offer.externalId().isBlank()) {
                externalIds.add(offer.externalId());
            }
        }
        Map<String, OfertaExterna> map = new HashMap<>();
        if (externalIds.isEmpty()) {
            return map;
        }
        for (OfertaExterna existing : ofertaRepository.findByIdExternoIn(externalIds)) {
            map.put(existing.getIdLoja() + ":" + existing.getIdExterno(), existing);
        }
        return map;
    }

    private Map<UUID, List<HistoricoPrecoOferta>> preloadOfferHistory(Collection<OfertaExterna> existingOffers, Instant since) {
        if (existingOffers.isEmpty()) {
            return new HashMap<>();
        }
        List<UUID> ids = existingOffers.stream().map(OfertaExterna::getId).toList();
        List<HistoricoPrecoOferta> points = historicoRepository.findByIdOfertaInAndRegistradoEmAfterOrderByRegistradoEmDesc(ids, since);
        Map<UUID, List<HistoricoPrecoOferta>> grouped = new HashMap<>();
        for (HistoricoPrecoOferta p : points) {
            grouped.computeIfAbsent(p.getIdOferta(), k -> new ArrayList<>()).add(p);
        }
        return grouped;
    }

    private OfertaExterna upsertOfferEntity(
            OfertaExterna existing,
            UnifiedOfferDto dto,
            String batchId,
            OfferQualityFilterEngine.EvaluationOutcome outcome,
            PriceStatisticsCalculator.PriceHistoryStats historyStats,
            Instant now
    ) {
        BigDecimal previousCost = existing != null ? existing.getCustoEfetivoBrl() : null;
        String previousHash = existing != null ? existing.getHashConteudo() : null;
        PublicationStatus previousPubStatus = existing != null ? existing.getStatusPublicacao() : null;

        OfertaExterna entity = existing != null ? existing : new OfertaExterna();
        if (entity.getId() == null) {
            entity.setId(UUID.randomUUID());
        }
        entity.setIdLoja(dto.retailer().name());
        entity.setIdExterno(dto.externalId());
        entity.setFonteConector(truncate(dto.connectorSource(), 60));
        entity.setModoOrigem(dto.dataSourceMode() != null ? dto.dataSourceMode() : DataSourceMode.REAL);
        entity.setSkuCanonico(truncate(dto.skuCanonical(), 120));
        entity.setEanGtin(truncate(dto.eanGtin(), 20));
        entity.setTitulo(truncate(nonBlankOrDefault(dto.title(), "Oferta " + dto.externalId()), 500));
        String safeOrigUrl = nonBlankOrDefault(dto.urlOriginal(), "https://invalid.local/offer/" + dto.externalId());
        entity.setUrlOriginal(truncate(safeOrigUrl, 2048));
        entity.setUrlAfiliado(truncate(nonBlankOrDefault(dto.urlAffiliate(), safeOrigUrl), 2048));
        entity.setUrlImagem(truncate(dto.imageUrl(), 2048));

        if (dto.category() != null) {
            entity.setCategoriaExternaId(truncate(dto.category().externalCategoryId(), 80));
            entity.setCategoriaCanonica(truncate(dto.category().canonicalCategory(), 80));
        }

        UnifiedOfferDto.Pricing p = dto.pricing();
        entity.setMoeda(p != null && p.currency() != null ? truncate(p.currency(), 3) : "BRL");
        entity.setPrecoAtual(p != null && p.currentPrice() != null ? p.currentPrice() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        entity.setPrecoOriginal(p != null ? p.originalPrice() : null);
        entity.setPrecoPix(p != null ? p.pixOrCashPrice() : null);
        entity.setTextoParcelamento(p != null ? truncate(p.installmentText(), 120) : null);
        entity.setDescontoAbsoluto(p != null ? p.discountAbsolute() : null);
        entity.setPercentualDesconto(p != null ? clampDecimal(p.discountPercentage(), MIN_PCT_5_2, MAX_PCT_5_2) : null);
        entity.setInternacional(p != null && p.isInternational());
        entity.setImpostoEstimado(p != null && p.estimatedImportTax() != null ? p.estimatedImportTax() : ZERO_2);

        entity.setCustoEfetivoBrl(outcome.effectiveCostBrl());
        entity.setDescontoRealCalculado(clampDecimal(outcome.realDiscountPercentage(), MIN_PCT_6_2, MAX_PCT_6_2));
        entity.setDescontoRealVerificado(outcome.realDiscountVerified());
        entity.setPrecoMedio30d(historyStats.avgPrice30d());
        entity.setPrecoMediana30d(historyStats.medianPrice30d());
        entity.setMenorPreco90d(historyStats.lowestPrice90d());

        if (dto.coupon() != null) {
            entity.setCodigoCupom(truncate(dto.coupon().code(), 60));
            entity.setDescricaoCupom(truncate(dto.coupon().discountDescription(), 255));
            entity.setTipoCupom(truncate(dto.coupon().discountType(), 20));
            entity.setValorCupom(dto.coupon().discountValue());
            entity.setCupomValidoAte(dto.coupon().validUntil());
        } else {
            entity.setCodigoCupom(null);
            entity.setDescricaoCupom(null);
            entity.setTipoCupom(null);
            entity.setValorCupom(null);
            entity.setCupomValidoAte(null);
        }

        if (dto.shipping() != null) {
            entity.setFreteGratis(dto.shipping().freeShipping());
            entity.setCustoFreteMinimo(dto.shipping().minShippingCost());
            entity.setTipoFulfillment(truncate(dto.shipping().fulfillmentType(), 40));
        }

        if (dto.rating() != null) {
            entity.setAvaliacaoMedia(clampDecimal(dto.rating().averageStars(), ZERO_2, MAX_STARS));
            entity.setTotalAvaliacoes(dto.rating().reviewsCount());
            entity.setTotalVendidos(dto.rating().soldCount());
        }

        if (dto.seller() != null) {
            entity.setVendedorIdExterno(truncate(dto.seller().externalSellerId(), 100));
            entity.setVendedorNome(truncate(dto.seller().name(), 200));
            entity.setLojaOficial(dto.seller().isOfficialStore());
            entity.setReputacaoVendedor(truncate(dto.seller().reputationLevel(), 50));
        }

        if (dto.stock() != null) {
            entity.setEstoqueDisponivel(dto.stock().availableQuantity());
            entity.setEmEstoque(dto.stock().inStock());
        } else {
            entity.setEmEstoque(false);
        }

        entity.setScoreQualidade(clampDecimal(outcome.qualityScore(), ZERO_2, MAX_SCORE));
        entity.setStatusFiltro(outcome.status());
        entity.setMotivosRejeicao(outcome.rejectionReasons().isEmpty() ? null : truncate(String.join(" | ", outcome.rejectionReasons()), 2048));
        entity.setUltimoLoteId(truncate(batchId, 64));

        String newHash = truncate(nonBlankOrDefault(dto.contentHash(), "hash-absent:" + dto.externalId()), 80);
        entity.setHashConteudo(newHash);

        Instant collectedAt = (dto.timestamps() != null && dto.timestamps().collectedAt() != null)
                ? dto.timestamps().collectedAt() : now;
        Instant expiresAt = (dto.timestamps() != null && dto.timestamps().expiresAt() != null)
                ? dto.timestamps().expiresAt() : now.plus(properties.getRules().getDefaultExpirationHours(), ChronoUnit.HOURS);

        entity.setColetadoEm(collectedAt);
        entity.setAvaliadoEm(now);
        entity.setExpiraEm(expiresAt);
        entity.setAtualizadoEm(now);

        if (!outcome.approved()) {
            entity.setStatusPublicacao(PublicationStatus.NOT_APPLICABLE);
        } else if (previousPubStatus == PublicationStatus.PUBLISHED && Objects.equals(previousHash, newHash)) {
            entity.setStatusPublicacao(PublicationStatus.PUBLISHED);
        } else if (previousPubStatus == PublicationStatus.PUBLISHED && previousCost != null
                && outcome.effectiveCostBrl().compareTo(previousCost.multiply(TEN_PERCENT)) > 0) {
            // Se ja publicada e nao houve queda de >= 10%, mantem status PUBLISHED (anti-spam)
            entity.setStatusPublicacao(PublicationStatus.PUBLISHED);
        } else {
            entity.setStatusPublicacao(PublicationStatus.PENDING);
        }

        return entity;
    }

    private boolean shouldAppendHistory(
            UnifiedOfferDto dto,
            OfferQualityFilterEngine.EvaluationOutcome outcome,
            List<HistoricoPrecoOferta> existingHistory,
            Instant now
    ) {
        if (dto.pricing() == null || dto.pricing().currentPrice() == null || dto.pricing().currentPrice().signum() <= 0) {
            return false;
        }
        if (existingHistory == null || existingHistory.isEmpty()) {
            return true;
        }
        HistoricoPrecoOferta latest = existingHistory.get(0);
        String newHash = dto.contentHash();
        if (newHash != null && !newHash.equals(latest.getHashConteudo())) {
            return true;
        }
        Instant dedupThreshold = now.minus(properties.getRules().getHistoryDedupMinutes(), ChronoUnit.MINUTES);
        return latest.getRegistradoEm() != null && latest.getRegistradoEm().isBefore(dedupThreshold);
    }

    private HistoricoPrecoOferta buildHistoryPoint(
            UUID offerId,
            UnifiedOfferDto dto,
            OfferQualityFilterEngine.EvaluationOutcome outcome,
            Instant now
    ) {
        HistoricoPrecoOferta point = new HistoricoPrecoOferta();
        point.setIdOferta(offerId);
        point.setPrecoRegistrado(dto.pricing().currentPrice());
        point.setPrecoOriginalInformado(dto.pricing().originalPrice());
        point.setPrecoComCupom(outcome.priceWithCoupon());
        point.setImpostoEstimado(dto.pricing().estimatedImportTax() != null ? dto.pricing().estimatedImportTax() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        point.setCustoEfetivoBrl(outcome.effectiveCostBrl());
        point.setCodigoCupom(dto.coupon() != null ? truncate(dto.coupon().code(), 60) : null);
        point.setEmEstoque(dto.stock() != null && dto.stock().inStock());
        point.setHashConteudo(truncate(dto.contentHash(), 80));
        point.setRegistradoEm(now);
        return point;
    }

    private void updatePublicationStatusAfterDispatch(List<OfertaExterna> approvedEntities, String shareStatus, Instant now) {
        for (OfertaExterna entity : approvedEntities) {
            if ("SENT".equals(shareStatus) && entity.getStatusPublicacao() == PublicationStatus.PENDING) {
                entity.setStatusPublicacao(PublicationStatus.DISPATCHED);
                entity.setAtualizadoEm(now);
            } else if ("FAILED_DEGRADED".equals(shareStatus) && entity.getStatusPublicacao() == PublicationStatus.PENDING) {
                entity.setStatusPublicacao(PublicationStatus.FAILED_DISPATCH);
                entity.setAtualizadoEm(now);
            }
        }
    }

    private ItemAvaliacaoFiltro buildAuditItem(
            UUID loteId,
            UUID offerId,
            UnifiedOfferDto dto,
            OfferQualityFilterEngine.EvaluationOutcome outcome,
            PriceStatisticsCalculator.PriceHistoryStats historyStats,
            Instant now
    ) {
        ItemAvaliacaoFiltro item = new ItemAvaliacaoFiltro();
        item.setIdLote(loteId);
        item.setIdOferta(offerId);
        item.setIdInternoBusca(truncate(dto.internalId(), 64));
        item.setIdLoja(dto.retailer().name());
        item.setIdExterno(truncate(dto.externalId(), 100));
        item.setModoOrigem(dto.dataSourceMode() != null ? dto.dataSourceMode() : DataSourceMode.REAL);
        item.setPrecoAtual(dto.pricing() != null ? dto.pricing().currentPrice() : null);
        item.setCustoEfetivoBrl(outcome.effectiveCostBrl());
        item.setMediana30dUsada(historyStats.medianPrice30d());
        item.setMenor90dUsado(historyStats.lowestPrice90d());
        item.setScoreQualidade(clampDecimal(outcome.qualityScore(), ZERO_2, MAX_SCORE));
        item.setStatusAvaliacao(outcome.status());
        item.setDescontoRealVerificado(outcome.realDiscountVerified());
        item.setMotivosRejeicao(outcome.rejectionReasons().isEmpty() ? null : truncate(String.join(" | ", outcome.rejectionReasons()), 2048));
        item.setAvaliadoEm(now);
        return item;
    }

    private static BigDecimal clampDecimal(BigDecimal value, BigDecimal min, BigDecimal max) {
        if (value == null) {
            return null;
        }
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(min) < 0) {
            return min;
        }
        if (scaled.compareTo(max) > 0) {
            return max;
        }
        return scaled;
    }

    private void persistBatchAudit(
            UUID loteUuid,
            FilterBatchRequest request,
            String idempotencyKey,
            String correlationId,
            String shareStatus,
            FilterBatchResponse response,
            List<ItemAvaliacaoFiltro> auditItems,
            Instant now
    ) {
        LoteAvaliacaoFiltro lote = new LoteAvaliacaoFiltro();
        lote.setId(loteUuid);
        lote.setBatchId(truncate(request.batchId(), 64));
        lote.setChaveIdempotencia(truncate(idempotencyKey, 100));
        lote.setCorrelationId(truncate(correlationId, 100));
        lote.setInstanciaOrigem(truncate(nonBlankOrDefault(request.sourceInstance(), "catalogo-promocoes"), 100));
        lote.setColetadoEm(request.collectedAt());
        lote.setProcessadoEm(now);
        lote.setTotalRecebidas(response.summary().received());
        lote.setTotalAprovadas(response.summary().approved());
        lote.setTotalRejeitadas(response.summary().rejected());
        lote.setStatusEncaminhamentoShare(shareStatus);
        lote.setPayloadRespostaJson(serializeBatchResponse(response));
        loteRepository.save(lote);

        if (!auditItems.isEmpty()) {
            itemAvaliacaoRepository.saveAll(auditItems);
        }
    }

    private String serializeBatchResponse(FilterBatchResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao serializar resposta do lote para auditoria", ex);
        }
    }

    private FilterBatchResponse deserializeBatchResponse(LoteAvaliacaoFiltro lote) {
        try {
            return objectMapper.readValue(lote.getPayloadRespostaJson(), FilterBatchResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao recuperar resposta idempotente do lote " + lote.getBatchId(), ex);
        }
    }

    private static String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
