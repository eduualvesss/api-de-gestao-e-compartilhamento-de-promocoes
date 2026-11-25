package com.ecommerce.filtros.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "historico_preco_oferta")
public class HistoricoPrecoOferta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "id_oferta", nullable = false)
    private UUID idOferta;

    @Column(name = "preco_registrado", precision = 12, scale = 2, nullable = false)
    private BigDecimal precoRegistrado;

    @Column(name = "preco_original_informado", precision = 12, scale = 2)
    private BigDecimal precoOriginalInformado;

    @Column(name = "preco_com_cupom", precision = 12, scale = 2)
    private BigDecimal precoComCupom;

    @Column(name = "imposto_estimado", precision = 12, scale = 2, nullable = false)
    private BigDecimal impostoEstimado = BigDecimal.ZERO;

    @Column(name = "custo_efetivo_brl", precision = 12, scale = 2, nullable = false)
    private BigDecimal custoEfetivoBrl;

    @Column(name = "codigo_cupom", length = 60)
    private String codigoCupom;

    @Column(name = "em_estoque", nullable = false)
    private boolean emEstoque;

    @Column(name = "hash_conteudo", length = 80)
    private String hashConteudo;

    @Column(name = "registrado_em", nullable = false)
    private Instant registradoEm;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public UUID getIdOferta() { return idOferta; }
    public void setIdOferta(UUID idOferta) { this.idOferta = idOferta; }
    public BigDecimal getPrecoRegistrado() { return precoRegistrado; }
    public void setPrecoRegistrado(BigDecimal precoRegistrado) { this.precoRegistrado = precoRegistrado; }
    public BigDecimal getPrecoOriginalInformado() { return precoOriginalInformado; }
    public void setPrecoOriginalInformado(BigDecimal precoOriginalInformado) { this.precoOriginalInformado = precoOriginalInformado; }
    public BigDecimal getPrecoComCupom() { return precoComCupom; }
    public void setPrecoComCupom(BigDecimal precoComCupom) { this.precoComCupom = precoComCupom; }
    public BigDecimal getImpostoEstimado() { return impostoEstimado; }
    public void setImpostoEstimado(BigDecimal impostoEstimado) { this.impostoEstimado = impostoEstimado; }
    public BigDecimal getCustoEfetivoBrl() { return custoEfetivoBrl; }
    public void setCustoEfetivoBrl(BigDecimal custoEfetivoBrl) { this.custoEfetivoBrl = custoEfetivoBrl; }
    public String getCodigoCupom() { return codigoCupom; }
    public void setCodigoCupom(String codigoCupom) { this.codigoCupom = codigoCupom; }
    public boolean isEmEstoque() { return emEstoque; }
    public void setEmEstoque(boolean emEstoque) { this.emEstoque = emEstoque; }
    public String getHashConteudo() { return hashConteudo; }
    public void setHashConteudo(String hashConteudo) { this.hashConteudo = hashConteudo; }
    public Instant getRegistradoEm() { return registradoEm; }
    public void setRegistradoEm(Instant registradoEm) { this.registradoEm = registradoEm; }
}
