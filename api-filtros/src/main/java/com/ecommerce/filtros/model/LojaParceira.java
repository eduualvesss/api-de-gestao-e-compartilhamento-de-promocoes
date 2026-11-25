package com.ecommerce.filtros.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "loja_parceira")
public class LojaParceira {

    @Id
    @Column(name = "id_loja", length = 30, nullable = false)
    private String idLoja;

    @Column(name = "nome_exibicao", length = 100, nullable = false)
    private String nomeExibicao;

    @Column(name = "ativa", nullable = false)
    private boolean ativa = true;

    @Column(name = "rate_limit_tps", precision = 6, scale = 2)
    private BigDecimal rateLimitTps;

    @Column(name = "desconto_minimo_override", precision = 5, scale = 2)
    private BigDecimal descontoMinimoOverride;

    @Column(name = "confianca_base", precision = 5, scale = 2, nullable = false)
    private BigDecimal confiancaBase = new BigDecimal("80.00");

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    public String getIdLoja() {
        return idLoja;
    }

    public void setIdLoja(String idLoja) {
        this.idLoja = idLoja;
    }

    public String getNomeExibicao() {
        return nomeExibicao;
    }

    public void setNomeExibicao(String nomeExibicao) {
        this.nomeExibicao = nomeExibicao;
    }

    public boolean isAtiva() {
        return ativa;
    }

    public void setAtiva(boolean ativa) {
        this.ativa = ativa;
    }

    public BigDecimal getRateLimitTps() {
        return rateLimitTps;
    }

    public void setRateLimitTps(BigDecimal rateLimitTps) {
        this.rateLimitTps = rateLimitTps;
    }

    public BigDecimal getDescontoMinimoOverride() {
        return descontoMinimoOverride;
    }

    public void setDescontoMinimoOverride(BigDecimal descontoMinimoOverride) {
        this.descontoMinimoOverride = descontoMinimoOverride;
    }

    public BigDecimal getConfiancaBase() {
        return confiancaBase;
    }

    public void setConfiancaBase(BigDecimal confiancaBase) {
        this.confiancaBase = confiancaBase;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public void setCriadoEm(Instant criadoEm) {
        this.criadoEm = criadoEm;
    }

    public Instant getAtualizadoEm() {
        return atualizadoEm;
    }

    public void setAtualizadoEm(Instant atualizadoEm) {
        this.atualizadoEm = atualizadoEm;
    }
}
