package com.ecommerce.filtros.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "oferta_externa")
public class OfertaExterna {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "id_loja", length = 30, nullable = false)
    private String idLoja;

    @Column(name = "id_externo", length = 100, nullable = false)
    private String idExterno;

    @Column(name = "fonte_conector", length = 60)
    private String fonteConector;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "modo_origem", length = 15, nullable = false)
    private DataSourceMode modoOrigem = DataSourceMode.REAL;

    @Column(name = "sku_canonico", length = 120)
    private String skuCanonico;

    @Column(name = "ean_gtin", length = 20)
    private String eanGtin;

    @Column(name = "titulo", length = 500, nullable = false)
    private String titulo;

    @Column(name = "url_original", length = 2048, nullable = false)
    private String urlOriginal;

    @Column(name = "url_afiliado", length = 2048, nullable = false)
    private String urlAfiliado;

    @Column(name = "url_imagem", length = 2048)
    private String urlImagem;

    @Column(name = "categoria_externa_id", length = 80)
    private String categoriaExternaId;

    @Column(name = "categoria_canonica", length = 80)
    private String categoriaCanonica;

    @Column(name = "moeda", length = 3, nullable = false)
    private String moeda = "BRL";

    @Column(name = "preco_atual", precision = 12, scale = 2, nullable = false)
    private BigDecimal precoAtual;

    @Column(name = "preco_original", precision = 12, scale = 2)
    private BigDecimal precoOriginal;

    @Column(name = "preco_pix", precision = 12, scale = 2)
    private BigDecimal precoPix;

    @Column(name = "texto_parcelamento", length = 120)
    private String textoParcelamento;

    @Column(name = "desconto_absoluto", precision = 12, scale = 2)
    private BigDecimal descontoAbsoluto;

    @Column(name = "percentual_desconto", precision = 5, scale = 2)
    private BigDecimal percentualDesconto;

    @Column(name = "custo_efetivo_brl", precision = 12, scale = 2, nullable = false)
    private BigDecimal custoEfetivoBrl;

    @Column(name = "desconto_real_calculado", precision = 6, scale = 2)
    private BigDecimal descontoRealCalculado;

    @Column(name = "desconto_real_verificado", nullable = false)
    private boolean descontoRealVerificado;

    @Column(name = "preco_medio_30d", precision = 12, scale = 2)
    private BigDecimal precoMedio30d;

    @Column(name = "preco_mediana_30d", precision = 12, scale = 2)
    private BigDecimal precoMediana30d;

    @Column(name = "menor_preco_90d", precision = 12, scale = 2)
    private BigDecimal menorPreco90d;

    @Column(name = "internacional", nullable = false)
    private boolean internacional;

    @Column(name = "imposto_estimado", precision = 12, scale = 2, nullable = false)
    private BigDecimal impostoEstimado = BigDecimal.ZERO;

    @Column(name = "codigo_cupom", length = 60)
    private String codigoCupom;

    @Column(name = "descricao_cupom", length = 255)
    private String descricaoCupom;

    @Column(name = "tipo_cupom", length = 20)
    private String tipoCupom;

    @Column(name = "valor_cupom", precision = 12, scale = 2)
    private BigDecimal valorCupom;

    @Column(name = "cupom_valido_ate")
    private Instant cupomValidoAte;

    @Column(name = "frete_gratis", nullable = false)
    private boolean freteGratis;

    @Column(name = "custo_frete_minimo", precision = 12, scale = 2)
    private BigDecimal custoFreteMinimo;

    @Column(name = "tipo_fulfillment", length = 40)
    private String tipoFulfillment;

    @Column(name = "avaliacao_media", precision = 3, scale = 2)
    private BigDecimal avaliacaoMedia;

    @Column(name = "total_avaliacoes")
    private Integer totalAvaliacoes;

    @Column(name = "total_vendidos")
    private Integer totalVendidos;

    @Column(name = "vendedor_id_externo", length = 100)
    private String vendedorIdExterno;

    @Column(name = "vendedor_nome", length = 200)
    private String vendedorNome;

    @Column(name = "loja_oficial", nullable = false)
    private boolean lojaOficial;

    @Column(name = "reputacao_vendedor", length = 50)
    private String reputacaoVendedor;

    @Column(name = "estoque_disponivel")
    private Integer estoqueDisponivel;

    @Column(name = "em_estoque", nullable = false)
    private boolean emEstoque = true;

    @Column(name = "score_qualidade", precision = 5, scale = 2)
    private BigDecimal scoreQualidade;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status_filtro", length = 20, nullable = false)
    private FilterStatus statusFiltro;

    @Column(name = "motivos_rejeicao", length = 2048)
    private String motivosRejeicao;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status_publicacao", length = 25, nullable = false)
    private PublicationStatus statusPublicacao = PublicationStatus.PENDING;

    @Column(name = "ultimo_lote_id", length = 64)
    private String ultimoLoteId;

    @Column(name = "hash_conteudo", length = 80, nullable = false)
    private String hashConteudo;

    @Column(name = "coletado_em", nullable = false)
    private Instant coletadoEm;

    @Column(name = "avaliado_em", nullable = false)
    private Instant avaliadoEm;

    @Column(name = "expira_em", nullable = false)
    private Instant expiraEm;

    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getIdLoja() { return idLoja; }
    public void setIdLoja(String idLoja) { this.idLoja = idLoja; }
    public String getIdExterno() { return idExterno; }
    public void setIdExterno(String idExterno) { this.idExterno = idExterno; }
    public String getFonteConector() { return fonteConector; }
    public void setFonteConector(String fonteConector) { this.fonteConector = fonteConector; }
    public DataSourceMode getModoOrigem() { return modoOrigem; }
    public void setModoOrigem(DataSourceMode modoOrigem) { this.modoOrigem = modoOrigem; }
    public String getSkuCanonico() { return skuCanonico; }
    public void setSkuCanonico(String skuCanonico) { this.skuCanonico = skuCanonico; }
    public String getEanGtin() { return eanGtin; }
    public void setEanGtin(String eanGtin) { this.eanGtin = eanGtin; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getUrlOriginal() { return urlOriginal; }
    public void setUrlOriginal(String urlOriginal) { this.urlOriginal = urlOriginal; }
    public String getUrlAfiliado() { return urlAfiliado; }
    public void setUrlAfiliado(String urlAfiliado) { this.urlAfiliado = urlAfiliado; }
    public String getUrlImagem() { return urlImagem; }
    public void setUrlImagem(String urlImagem) { this.urlImagem = urlImagem; }
    public String getCategoriaExternaId() { return categoriaExternaId; }
    public void setCategoriaExternaId(String categoriaExternaId) { this.categoriaExternaId = categoriaExternaId; }
    public String getCategoriaCanonica() { return categoriaCanonica; }
    public void setCategoriaCanonica(String categoriaCanonica) { this.categoriaCanonica = categoriaCanonica; }
    public String getMoeda() { return moeda; }
    public void setMoeda(String moeda) { this.moeda = moeda; }
    public BigDecimal getPrecoAtual() { return precoAtual; }
    public void setPrecoAtual(BigDecimal precoAtual) { this.precoAtual = precoAtual; }
    public BigDecimal getPrecoOriginal() { return precoOriginal; }
    public void setPrecoOriginal(BigDecimal precoOriginal) { this.precoOriginal = precoOriginal; }
    public BigDecimal getPrecoPix() { return precoPix; }
    public void setPrecoPix(BigDecimal precoPix) { this.precoPix = precoPix; }
    public String getTextoParcelamento() { return textoParcelamento; }
    public void setTextoParcelamento(String textoParcelamento) { this.textoParcelamento = textoParcelamento; }
    public BigDecimal getDescontoAbsoluto() { return descontoAbsoluto; }
    public void setDescontoAbsoluto(BigDecimal descontoAbsoluto) { this.descontoAbsoluto = descontoAbsoluto; }
    public BigDecimal getPercentualDesconto() { return percentualDesconto; }
    public void setPercentualDesconto(BigDecimal percentualDesconto) { this.percentualDesconto = percentualDesconto; }
    public BigDecimal getCustoEfetivoBrl() { return custoEfetivoBrl; }
    public void setCustoEfetivoBrl(BigDecimal custoEfetivoBrl) { this.custoEfetivoBrl = custoEfetivoBrl; }
    public BigDecimal getDescontoRealCalculado() { return descontoRealCalculado; }
    public void setDescontoRealCalculado(BigDecimal descontoRealCalculado) { this.descontoRealCalculado = descontoRealCalculado; }
    public boolean isDescontoRealVerificado() { return descontoRealVerificado; }
    public void setDescontoRealVerificado(boolean descontoRealVerificado) { this.descontoRealVerificado = descontoRealVerificado; }
    public BigDecimal getPrecoMedio30d() { return precoMedio30d; }
    public void setPrecoMedio30d(BigDecimal precoMedio30d) { this.precoMedio30d = precoMedio30d; }
    public BigDecimal getPrecoMediana30d() { return precoMediana30d; }
    public void setPrecoMediana30d(BigDecimal precoMediana30d) { this.precoMediana30d = precoMediana30d; }
    public BigDecimal getMenorPreco90d() { return menorPreco90d; }
    public void setMenorPreco90d(BigDecimal menorPreco90d) { this.menorPreco90d = menorPreco90d; }
    public boolean isInternacional() { return internacional; }
    public void setInternacional(boolean internacional) { this.internacional = internacional; }
    public BigDecimal getImpostoEstimado() { return impostoEstimado; }
    public void setImpostoEstimado(BigDecimal impostoEstimado) { this.impostoEstimado = impostoEstimado; }
    public String getCodigoCupom() { return codigoCupom; }
    public void setCodigoCupom(String codigoCupom) { this.codigoCupom = codigoCupom; }
    public String getDescricaoCupom() { return descricaoCupom; }
    public void setDescricaoCupom(String descricaoCupom) { this.descricaoCupom = descricaoCupom; }
    public String getTipoCupom() { return tipoCupom; }
    public void setTipoCupom(String tipoCupom) { this.tipoCupom = tipoCupom; }
    public BigDecimal getValorCupom() { return valorCupom; }
    public void setValorCupom(BigDecimal valorCupom) { this.valorCupom = valorCupom; }
    public Instant getCupomValidoAte() { return cupomValidoAte; }
    public void setCupomValidoAte(Instant cupomValidoAte) { this.cupomValidoAte = cupomValidoAte; }
    public boolean isFreteGratis() { return freteGratis; }
    public void setFreteGratis(boolean freteGratis) { this.freteGratis = freteGratis; }
    public BigDecimal getCustoFreteMinimo() { return custoFreteMinimo; }
    public void setCustoFreteMinimo(BigDecimal custoFreteMinimo) { this.custoFreteMinimo = custoFreteMinimo; }
    public String getTipoFulfillment() { return tipoFulfillment; }
    public void setTipoFulfillment(String tipoFulfillment) { this.tipoFulfillment = tipoFulfillment; }
    public BigDecimal getAvaliacaoMedia() { return avaliacaoMedia; }
    public void setAvaliacaoMedia(BigDecimal avaliacaoMedia) { this.avaliacaoMedia = avaliacaoMedia; }
    public Integer getTotalAvaliacoes() { return totalAvaliacoes; }
    public void setTotalAvaliacoes(Integer totalAvaliacoes) { this.totalAvaliacoes = totalAvaliacoes; }
    public Integer getTotalVendidos() { return totalVendidos; }
    public void setTotalVendidos(Integer totalVendidos) { this.totalVendidos = totalVendidos; }
    public String getVendedorIdExterno() { return vendedorIdExterno; }
    public void setVendedorIdExterno(String vendedorIdExterno) { this.vendedorIdExterno = vendedorIdExterno; }
    public String getVendedorNome() { return vendedorNome; }
    public void setVendedorNome(String vendedorNome) { this.vendedorNome = vendedorNome; }
    public boolean isLojaOficial() { return lojaOficial; }
    public void setLojaOficial(boolean lojaOficial) { this.lojaOficial = lojaOficial; }
    public String getReputacaoVendedor() { return reputacaoVendedor; }
    public void setReputacaoVendedor(String reputacaoVendedor) { this.reputacaoVendedor = reputacaoVendedor; }
    public Integer getEstoqueDisponivel() { return estoqueDisponivel; }
    public void setEstoqueDisponivel(Integer estoqueDisponivel) { this.estoqueDisponivel = estoqueDisponivel; }
    public boolean isEmEstoque() { return emEstoque; }
    public void setEmEstoque(boolean emEstoque) { this.emEstoque = emEstoque; }
    public BigDecimal getScoreQualidade() { return scoreQualidade; }
    public void setScoreQualidade(BigDecimal scoreQualidade) { this.scoreQualidade = scoreQualidade; }
    public FilterStatus getStatusFiltro() { return statusFiltro; }
    public void setStatusFiltro(FilterStatus statusFiltro) { this.statusFiltro = statusFiltro; }
    public String getMotivosRejeicao() { return motivosRejeicao; }
    public void setMotivosRejeicao(String motivosRejeicao) { this.motivosRejeicao = motivosRejeicao; }
    public PublicationStatus getStatusPublicacao() { return statusPublicacao; }
    public void setStatusPublicacao(PublicationStatus statusPublicacao) { this.statusPublicacao = statusPublicacao; }
    public String getUltimoLoteId() { return ultimoLoteId; }
    public void setUltimoLoteId(String ultimoLoteId) { this.ultimoLoteId = ultimoLoteId; }
    public String getHashConteudo() { return hashConteudo; }
    public void setHashConteudo(String hashConteudo) { this.hashConteudo = hashConteudo; }
    public Instant getColetadoEm() { return coletadoEm; }
    public void setColetadoEm(Instant coletadoEm) { this.coletadoEm = coletadoEm; }
    public Instant getAvaliadoEm() { return avaliadoEm; }
    public void setAvaliadoEm(Instant avaliadoEm) { this.avaliadoEm = avaliadoEm; }
    public Instant getExpiraEm() { return expiraEm; }
    public void setExpiraEm(Instant expiraEm) { this.expiraEm = expiraEm; }
    public Instant getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Instant atualizadoEm) { this.atualizadoEm = atualizadoEm; }
}
