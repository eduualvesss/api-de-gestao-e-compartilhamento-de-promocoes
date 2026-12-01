package com.ecommerce.filtros.controller;

import com.ecommerce.filtros.dto.*;
import com.ecommerce.filtros.model.*;
import com.ecommerce.filtros.service.FilterBatchEvaluationService;
import com.ecommerce.filtros.service.FilterQueryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Endpoints REST da API de Filtros de Promocoes (Servico 2):
 * avaliacao em lote vinda da API de Busca, consulta de ofertas filtradas,
 * historico temporal de precos e fila de publicacao para a API de Compartilhamento.
 */
@RestController
@RequestMapping("/api/v1/filter")
public class FilterEvaluationController {

    private final FilterBatchEvaluationService evaluationService;
    private final FilterQueryService queryService;

    public FilterEvaluationController(
            FilterBatchEvaluationService evaluationService,
            FilterQueryService queryService
    ) {
        this.evaluationService = evaluationService;
        this.queryService = queryService;
    }

    @PostMapping("/offers:evaluate-batch")
    public ResponseEntity<FilterBatchResponse> evaluateBatch(
            @Valid @RequestBody FilterBatchRequest request,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId
    ) {
        return ResponseEntity.ok(evaluationService.evaluateBatch(request, idempotencyKey, correlationId));
    }

    @GetMapping("/offers")
    public Page<OfertaFiltradaResponse> listOffers(
            @RequestParam(required = false) FilterStatus status,
            @RequestParam(required = false) String retailer,
            @RequestParam(required = false) DataSourceMode mode,
            @RequestParam(required = false) BigDecimal minScore,
            @RequestParam(required = false) Boolean onlyInStock,
            @RequestParam(required = false) Boolean onlyNotExpired,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        RetailerId retailerId = (retailer != null && !retailer.isBlank())
                ? RetailerId.fromPathOrParam(retailer)
                : null;
        return queryService.listOffers(status, retailerId, mode, minScore, onlyInStock, onlyNotExpired, search, page, size);
    }

    @GetMapping("/offers/{id}")
    public OfertaFiltradaResponse getOffer(@PathVariable UUID id) {
        return queryService.getOfferById(id);
    }

    @GetMapping("/offers/{id}/price-history")
    public HistoricoPrecoResponse getPriceHistory(@PathVariable UUID id) {
        return queryService.getPriceHistory(id);
    }

    @GetMapping("/offers/by-store/{retailer}/{externalId}")
    public OfertaFiltradaResponse getByStoreAndExternalId(
            @PathVariable String retailer,
            @PathVariable String externalId
    ) {
        return queryService.getOfferByStoreAndExternalId(RetailerId.fromPathOrParam(retailer), externalId);
    }

    @GetMapping("/queue/ready")
    public Page<OfertaFiltradaResponse> getReadyPublicationQueue(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return queryService.getReadyPublicationQueue(page, size);
    }

    @PatchMapping("/offers/{id}/publication-status")
    public OfertaFiltradaResponse updatePublicationStatus(
            @PathVariable UUID id,
            @Valid @RequestBody AtualizarStatusPublicacaoRequest request
    ) {
        return queryService.updatePublicationStatus(id, request.statusPublicacao());
    }

    @GetMapping("/batches/{batchId}")
    public LoteAvaliacaoResponse getBatch(@PathVariable String batchId) {
        return queryService.getBatchById(batchId);
    }

    @GetMapping("/stores")
    public List<LojaParceira> listStores() {
        return queryService.listStores();
    }

    @PatchMapping("/stores/{retailer}")
    public LojaParceira updateStore(
            @PathVariable String retailer,
            @Valid @RequestBody AtualizarLojaRequest request
    ) {
        return queryService.updateStore(RetailerId.fromPathOrParam(retailer), request);
    }

    @GetMapping("/metrics/summary")
    public MetricasFiltroResponse getMetricsSummary() {
        return queryService.getMetricsSummary();
    }
}
