package com.ecommerce.filtros.config;

import com.ecommerce.filtros.exception.ErroResposta;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.UUID;

/**
 * Filtro HTTP que propaga X-Correlation-Id e valida X-Internal-Api-Key
 * em tempo constante para rotas /api/v1/filter/** quando uma chave estiver configurada.
 */
@Component
public class InternalApiKeyAuthFilter extends OncePerRequestFilter {

    public static final String HEADER_API_KEY = "X-Internal-Api-Key";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";

    private final FilterProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public InternalApiKeyAuthFilter(FilterProperties properties, ObjectMapper objectMapper, Clock clock) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String correlationId = request.getHeader(HEADER_CORRELATION_ID);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        MDC.put("correlationId", correlationId);
        response.setHeader(HEADER_CORRELATION_ID, correlationId);

        try {
            if (requiresInternalAuth(request.getRequestURI())) {
                String expectedKey = properties.getSecurity().getInternalApiKey();
                if (expectedKey != null && !expectedKey.isBlank()) {
                    String providedKey = request.getHeader(HEADER_API_KEY);
                    if (providedKey == null || !constantTimeEquals(expectedKey, providedKey)) {
                        writeUnauthorized(request, response);
                        return;
                    }
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private boolean requiresInternalAuth(String uri) {
        return uri != null && uri.startsWith("/api/v1/filter");
    }

    private boolean constantTimeEquals(String expected, String provided) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        ErroResposta body = new ErroResposta(
                clock.instant(),
                HttpStatus.UNAUTHORIZED.value(),
                "Nao autorizado",
                "Header X-Internal-Api-Key ausente ou invalido",
                request.getRequestURI()
        );
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), body);
    }
}
