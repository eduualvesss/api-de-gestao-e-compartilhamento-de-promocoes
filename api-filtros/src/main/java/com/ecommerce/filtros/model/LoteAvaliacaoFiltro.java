package com.ecommerce.filtros.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "lote_avaliacao_filtro")
public class LoteAvaliacaoFiltro {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "batch_id", length = 64, nullable = false)
    private String batchId;

    @Column(name = "chave_idempotencia", length = 100, nullable = false, unique = true)
    private String chaveIdempotencia;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "instancia_origem", length = 100, nullable = false)
    private String instanciaOrigem;

    @Column(name = "coletado_em")
    private Instant coletadoEm;

    @Column(name = "processado_em", nullable = false)
    private Instant processadoEm;

    @Column(name = "total_recebidas", nullable = false)
    private int totalRecebidas;

    @Column(name = "total_aprovadas", nullable = false)
    private int totalAprovadas;

    @Column(name = "total_rejeitadas", nullable = false)
    private int totalRejeitadas;

    @Column(name = "status_encaminhamento_share", length = 30, nullable = false)
    private String statusEncaminhamentoShare;

    @Column(name = "payload_resposta_json", nullable = false, columnDefinition = "TEXT")
    private String payloadRespostaJson;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }
    public String getChaveIdempotencia() { return chaveIdempotencia; }
    public void setChaveIdempotencia(String chaveIdempotencia) { this.chaveIdempotencia = chaveIdempotencia; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public String getInstanciaOrigem() { return instanciaOrigem; }
    public void setInstanciaOrigem(String instanciaOrigem) { this.instanciaOrigem = instanciaOrigem; }
    public Instant getColetadoEm() { return coletadoEm; }
    public void setColetadoEm(Instant coletadoEm) { this.coletadoEm = coletadoEm; }
    public Instant getProcessadoEm() { return processadoEm; }
    public void setProcessadoEm(Instant processadoEm) { this.processadoEm = processadoEm; }
    public int getTotalRecebidas() { return totalRecebidas; }
    public void setTotalRecebidas(int totalRecebidas) { this.totalRecebidas = totalRecebidas; }
    public int getTotalAprovadas() { return totalAprovadas; }
    public void setTotalAprovadas(int totalAprovadas) { this.totalAprovadas = totalAprovadas; }
    public int getTotalRejeitadas() { return totalRejeitadas; }
    public void setTotalRejeitadas(int totalRejeitadas) { this.totalRejeitadas = totalRejeitadas; }
    public String getStatusEncaminhamentoShare() { return statusEncaminhamentoShare; }
    public void setStatusEncaminhamentoShare(String statusEncaminhamentoShare) { this.statusEncaminhamentoShare = statusEncaminhamentoShare; }
    public String getPayloadRespostaJson() { return payloadRespostaJson; }
    public void setPayloadRespostaJson(String payloadRespostaJson) { this.payloadRespostaJson = payloadRespostaJson; }
}
