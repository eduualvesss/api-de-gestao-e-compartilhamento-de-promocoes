package com.ecommerce.filtros.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "item_avaliacao_filtro")
public class ItemAvaliacaoFiltro {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "id_lote", nullable = false)
    private UUID idLote;

    @Column(name = "id_oferta")
    private UUID idOferta;

    @Column(name = "id_interno_busca", length = 64)
    private String idInternoBusca;

    @Column(name = "id_loja", length = 30, nullable = false)
    private String idLoja;

    @Column(name = "id_externo", length = 100, nullable = false)
    private String idExterno;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "modo_origem", length = 15, nullable = false)
    private DataSourceMode modoOrigem;

    @Column(name = "preco_atual", precision = 12, scale = 2)
    private BigDecimal precoAtual;

    @Column(name = "custo_efetivo_brl", precision = 12, scale = 2)
    private BigDecimal custoEfetivoBrl;

    @Column(name = "mediana_30d_usada", precision = 12, scale = 2)
    private BigDecimal mediana30dUsada;

    @Column(name = "menor_90d_usado", precision = 12, scale = 2)
    private BigDecimal menor90dUsado;

    @Column(name = "score_qualidade", precision = 5, scale = 2)
    private BigDecimal scoreQualidade;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status_avaliacao", length = 20, nullable = false)
    private FilterStatus statusAvaliacao;

    @Column(name = "desconto_real_verificado", nullable = false)
    private boolean descontoRealVerificado;

    @Column(name = "motivos_rejeicao", length = 2048)
    private String motivosRejeicao;

    @Column(name = "avaliado_em", nullable = false)
    private Instant avaliadoEm;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public UUID getIdLote() { return idLote; }
    public void setIdLote(UUID idLote) { this.idLote = idLote; }
    public UUID getIdOferta() { return idOferta; }
    public void setIdOferta(UUID idOferta) { this.idOferta = idOferta; }
    public String getIdInternoBusca() { return idInternoBusca; }
    public void setIdInternoBusca(String idInternoBusca) { this.idInternoBusca = idInternoBusca; }
    public String getIdLoja() { return idLoja; }
    public void setIdLoja(String idLoja) { this.idLoja = idLoja; }
    public String getIdExterno() { return idExterno; }
    public void setIdExterno(String idExterno) { this.idExterno = idExterno; }
    public DataSourceMode getModoOrigem() { return modoOrigem; }
    public void setModoOrigem(DataSourceMode modoOrigem) { this.modoOrigem = modoOrigem; }
    public BigDecimal getPrecoAtual() { return precoAtual; }
    public void setPrecoAtual(BigDecimal precoAtual) { this.precoAtual = precoAtual; }
    public BigDecimal getCustoEfetivoBrl() { return custoEfetivoBrl; }
    public void setCustoEfetivoBrl(BigDecimal custoEfetivoBrl) { this.custoEfetivoBrl = custoEfetivoBrl; }
    public BigDecimal getMediana30dUsada() { return mediana30dUsada; }
    public void setMediana30dUsada(BigDecimal mediana30dUsada) { this.mediana30dUsada = mediana30dUsada; }
    public BigDecimal getMenor90dUsado() { return menor90dUsado; }
    public void setMenor90dUsado(BigDecimal menor90dUsado) { this.menor90dUsado = menor90dUsado; }
    public BigDecimal getScoreQualidade() { return scoreQualidade; }
    public void setScoreQualidade(BigDecimal scoreQualidade) { this.scoreQualidade = scoreQualidade; }
    public FilterStatus getStatusAvaliacao() { return statusAvaliacao; }
    public void setStatusAvaliacao(FilterStatus statusAvaliacao) { this.statusAvaliacao = statusAvaliacao; }
    public boolean isDescontoRealVerificado() { return descontoRealVerificado; }
    public void setDescontoRealVerificado(boolean descontoRealVerificado) { this.descontoRealVerificado = descontoRealVerificado; }
    public String getMotivosRejeicao() { return motivosRejeicao; }
    public void setMotivosRejeicao(String motivosRejeicao) { this.motivosRejeicao = motivosRejeicao; }
    public Instant getAvaliadoEm() { return avaliadoEm; }
    public void setAvaliadoEm(Instant avaliadoEm) { this.avaliadoEm = avaliadoEm; }
}
