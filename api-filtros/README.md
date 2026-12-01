# API de Filtragem de Promoções (`api-filtros-promocoes`)

Serviço 2 do pipeline **Achôu** (`Busca -> Filtros -> Banco de Dados -> Vitrine / Compartilhamento`), construído em **Java 25 LTS + Spring Boot 3.5.16 + Spring Data JPA + Flyway**.

## Responsabilidades no Pipeline
1. Receber lotes normalizados (`UnifiedOffer`) da API de Busca (`POST /api/v1/filter/offers:evaluate-batch`), autenticando `X-Internal-Api-Key` e garantindo idempotência via `X-Idempotency-Key`.
2. Bloquear dados `SANDBOX` em produção (`SANDBOX_OFFER_NOT_PUBLISHABLE` quando `FILTER_BLOCK_SANDBOX_OFFERS=true`).
3. Calcular custo efetivo total em BRL (`currentPrice + estimatedImportTax + frete - cupom`) e aplicar regra anti-fraude **"Metade do Dobro"** contra a **mediana dos últimos 30 dias** na tabela `historico_preco_oferta`.
4. Aplicar cortes de estoque mínimo (`stock.availableQuantity >= 3` quando informado), nota mínima (`rating.averageStars >= 4.2`) e reputação do vendedor, calculando `qualityScore` (`0.00` a `100.00`).
5. Persistir ofertas (`UPSERT` por `(id_loja, id_externo)`), série temporal de preços e auditoria de lotes via **Flyway** (`ddl-auto=validate`).
6. Encaminhar ofertas `APPROVED` para a API de Compartilhamento (`POST /api/v1/share/publish`) com degradação graciosa e expor fila de consumo (`GET /api/v1/filter/queue/ready`).

## Endpoints Principais (`:8081`)
- `POST /api/v1/filter/offers:evaluate-batch` — Avalia e persiste lote `FilterBatchRequest` e devolve `FilterBatchResponse`.
- `GET /api/v1/filter/offers` — Consulta paginada por `status`, `retailer`, `mode`, `minScore`, `onlyInStock`, `onlyNotExpired` e `search`.
- `GET /api/v1/filter/offers/{id}` — Detalhes da oferta persistida.
- `GET /api/v1/filter/offers/{id}/price-history` — Série temporal de preços + média/mediana 30d + menor preço 90d.
- `GET /api/v1/filter/offers/by-store/{retailer}/{externalId}` — Lookup por chave natural da loja.
- `GET /api/v1/filter/queue/ready` — Fila ordenada por `score_qualidade DESC` para a API de Compartilhamento.
- `PATCH /api/v1/filter/offers/{id}/publication-status` — Atualiza status de publicação (`PENDING`, `DISPATCHED`, `PUBLISHED`, `FAILED_DISPATCH`, `NOT_APPLICABLE`).
- `GET /api/v1/filter/batches/{batchId}` — Auditoria detalhada do lote processado.
- `GET /api/v1/filter/stores` e `PATCH /api/v1/filter/stores/{retailer}` — Gestão de `loja_parceira` (ativa, `rateLimitTps`, `descontoMinimoOverride`).
- `GET /api/v1/filter/metrics/summary` — Contadores operacionais consolidados.
- `GET /actuator/health` — Saúde do serviço e indicador `filterPipeline`.

## Como Executar Localmente (PowerShell)
```powershell
# Perfil local (H2 em modo PostgreSQL + Flyway)
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.4"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"

# Build e testes automatizados
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.4"
.\mvnw.cmd clean test package
```

Para detalhes completos da modelagem, DDL PostgreSQL 16, índices e segurança do banco, consulte [docs/arquitetura-banco-filtros.md](../docs/arquitetura-banco-filtros.md).
