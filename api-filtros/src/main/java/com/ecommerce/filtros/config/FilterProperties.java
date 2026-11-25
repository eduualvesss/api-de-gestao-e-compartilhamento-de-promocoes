package com.ecommerce.filtros.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Parametros configuraveis de seguranca interna, motor anti-fraude de precos
 * e integracao com a API de Compartilhamento.
 */
@ConfigurationProperties(prefix = "filter")
public class FilterProperties {

    private Security security = new Security();
    private Rules rules = new Rules();
    private ShareApi shareApi = new ShareApi();

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }

    public Rules getRules() {
        return rules;
    }

    public void setRules(Rules rules) {
        this.rules = rules;
    }

    public ShareApi getShareApi() {
        return shareApi;
    }

    public void setShareApi(ShareApi shareApi) {
        this.shareApi = shareApi;
    }

    public static class Security {
        private String internalApiKey = "";

        public String getInternalApiKey() {
            return internalApiKey;
        }

        public void setInternalApiKey(String internalApiKey) {
            this.internalApiKey = internalApiKey;
        }
    }

    public static class Rules {
        private boolean blockSandboxOffers = true;
        private BigDecimal minRealDiscountPct = new BigDecimal("15.00");
        private BigDecimal coldStartMinDiscountPct = new BigDecimal("15.00");
        private BigDecimal maxAnnouncedDiscountPct = new BigDecimal("90.00");
        private BigDecimal minRating = new BigDecimal("4.20");
        private int minStock = 3;
        private int minReviewsWithoutHistory = 5;
        private BigDecimal minEffectivePriceBrl = new BigDecimal("5.00");
        private long defaultExpirationHours = 6L;
        private long historyDedupMinutes = 30L;

        public boolean isBlockSandboxOffers() {
            return blockSandboxOffers;
        }

        public void setBlockSandboxOffers(boolean blockSandboxOffers) {
            this.blockSandboxOffers = blockSandboxOffers;
        }

        public BigDecimal getMinRealDiscountPct() {
            return minRealDiscountPct;
        }

        public void setMinRealDiscountPct(BigDecimal minRealDiscountPct) {
            this.minRealDiscountPct = minRealDiscountPct;
        }

        public BigDecimal getColdStartMinDiscountPct() {
            return coldStartMinDiscountPct;
        }

        public void setColdStartMinDiscountPct(BigDecimal coldStartMinDiscountPct) {
            this.coldStartMinDiscountPct = coldStartMinDiscountPct;
        }

        public BigDecimal getMaxAnnouncedDiscountPct() {
            return maxAnnouncedDiscountPct;
        }

        public void setMaxAnnouncedDiscountPct(BigDecimal maxAnnouncedDiscountPct) {
            this.maxAnnouncedDiscountPct = maxAnnouncedDiscountPct;
        }

        public BigDecimal getMinRating() {
            return minRating;
        }

        public void setMinRating(BigDecimal minRating) {
            this.minRating = minRating;
        }

        public int getMinStock() {
            return minStock;
        }

        public void setMinStock(int minStock) {
            this.minStock = minStock;
        }

        public int getMinReviewsWithoutHistory() {
            return minReviewsWithoutHistory;
        }

        public void setMinReviewsWithoutHistory(int minReviewsWithoutHistory) {
            this.minReviewsWithoutHistory = minReviewsWithoutHistory;
        }

        public BigDecimal getMinEffectivePriceBrl() {
            return minEffectivePriceBrl;
        }

        public void setMinEffectivePriceBrl(BigDecimal minEffectivePriceBrl) {
            this.minEffectivePriceBrl = minEffectivePriceBrl;
        }

        public long getDefaultExpirationHours() {
            return defaultExpirationHours;
        }

        public void setDefaultExpirationHours(long defaultExpirationHours) {
            this.defaultExpirationHours = defaultExpirationHours;
        }

        public long getHistoryDedupMinutes() {
            return historyDedupMinutes;
        }

        public void setHistoryDedupMinutes(long historyDedupMinutes) {
            this.historyDedupMinutes = historyDedupMinutes;
        }
    }

    public static class ShareApi {
        private boolean enabled = false;
        private String baseUrl = "http://localhost:8082";
        private String apiKey = "";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 8000;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }
}
