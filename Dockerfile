# Multi-stage Dockerfile — API de Catálogo e Busca de Promoções (Achôu — Serviço 1)
FROM maven:3.9-eclipse-temurin-25-alpine AS build
WORKDIR /app

COPY pom.xml ./
RUN mvn -B dependency:go-offline

COPY src src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup \
    && apk add --no-cache curl

COPY --from=build /app/target/catalogo-promocoes-*.jar app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN sed -i 's/\r$//' /app/docker-entrypoint.sh \
    && chmod 755 /app/docker-entrypoint.sh \
    && chown appuser:appgroup /app/app.jar /app/docker-entrypoint.sh

USER appuser
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=5 \
  CMD sh -c 'curl -fsS "http://127.0.0.1:${PORT:-8080}/actuator/health" || exit 1'

ENTRYPOINT ["/app/docker-entrypoint.sh"]
