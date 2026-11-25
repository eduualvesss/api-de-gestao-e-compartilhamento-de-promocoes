package com.ecommerce.filtros.config;

import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;

/**
 * Configuracao de timeouts HTTP para chamadas outbound (API de Compartilhamento).
 */
@Configuration
public class HttpConfig {

    @Bean
    public RestClientCustomizer shareClientTimeoutCustomizer(FilterProperties properties) {
        return builder -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofMillis(properties.getShareApi().getConnectTimeoutMs()));
            factory.setReadTimeout(Duration.ofMillis(properties.getShareApi().getReadTimeoutMs()));
            builder.requestFactory(factory);
        };
    }
}
