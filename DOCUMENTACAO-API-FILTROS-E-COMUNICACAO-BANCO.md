# Documentação Técnica — Funcionamento da API de Filtros e Comunicação com o Banco de Dados

Este documento descreve **como a API de Filtragem de Promoções (`api-filtros`) opera internamente**, suas regras de avaliação e pontuação, e **como ocorre toda a comunicação entre a aplicação Spring Boot e o banco de dados** (PostgreSQL 16 em produção e H2 em modo PostgreSQL no perfil `local`).

> Para o guia de provisionamento, DDL completo, scripts de roles/permissões, tuning e particionamento do banco, consulte [ARQUITETURA-BANCO-DE-DADOS-FILTROS.md](file:///c:/Users/monitoria/Desktop/API/api-de-gestao-e-compartilhamento-de-promocoes/ARQUITETURA-BANCO-DE-DADOS-FILTROS.md).

---

## 1. Visão Geral da Arquitetura Interna (`api-filtros`)

A `api-filtros` (`com.ecommerce:api-filtros-promocoes`, porta padrão `:8081`) atua como o **Serviço 2** do pipeline (`Busca -> Filtros -> Banco de Dados -> Compartilhamento`). Ela foi construída com **Java 17**, **Spring Boot 3.3.4**, **Spring Web**, **Spring Data JPA (Hibernate)**, **Flyway** e **Spring Boot Actuator**.

```mermaid
flowchart LR
    S1["1. API de Busca (:8080) - FilterServiceClient"] -->|"POST /api/v1/filter/offers:evaluate-batch"| SEC["InternalApiKeyAuthFilter (Auth + Correlation ID)"]
    SEC --> CTRL["FilterEvaluationController (DTOs)"]
    CTRL --> ORCH["FilterBatchEvaluationService (@Transactional)"]
    ORCH <-->|"Idempotencia, Lojas, Ofertas, Historico 90d, UPSERT"| REPO["Spring Data JPA Repositories (ddl-auto=validate)"]
    REPO <-->|"JDBC / HikariCP + Flyway V1..V3"| DB["Banco de Dados (PostgreSQL 16 / H2 Local)"]
    ORCH --> STATS["PriceStatisticsCalculator (Custo Efetivo + Mediana 30d)"]
    ORCH --> ENGINE["OfferQualityFilterEngine (Anti-Fraude + Score)"]
    ORCH -->|"Ofertas APPROVED"| SHARE["ShareServiceClient (POST /api/v1/share/publish :8082)"]
    S4["API de Compartilhamento (:8082)"] -.->|"Pull Opcional (GET /api/v1/filter/queue/ready)"| CTRL
```

### 1.1 Organização dos Pacotes em `api-filtros/src/main/java/com/ecommerce/filtros/`

| Pacote | Responsabilidade | Componentes Principais |
|---|---|---|
| `config` | Propriedades tipadas, timeouts HTTP, autenticação interna e correlação | `FilterProperties`, `HttpConfig`, `InternalApiKeyAuthFilter` |
| `controller` | Exposição da API REST de avaliação, consultas, fila, lojas e métricas | `FilterEvaluationController` |
| `dto` | Contratos JSON de entrada/saída compatíveis com a API de Busca e consultas | `FilterBatchRequest`, `UnifiedOfferDto`, `FilterBatchResponse`, `OfertaFiltradaResponse`, `HistoricoPrecoResponse`, `LoteAvaliacaoResponse`, `MetricasFiltroResponse` |
| `model` | Entidades JPA mapeadas sobre o schema Flyway e enums de domínio | `LojaParceira`, `OfertaExterna`, `HistoricoPrecoOferta`, `LoteAvaliacaoFiltro`, `ItemAvaliacaoFiltro`, `RetailerId`, `DataSourceMode`, `FilterStatus`, `PublicationStatus` |
| `repository` | Acesso SQL/JPQL tipado ao banco via Spring Data JPA | `LojaParceiraRepository`, `OfertaExternaRepository`, `HistoricoPrecoOfertaRepository`, `LoteAvaliacaoFiltroRepository`, `ItemAvaliacaoFiltroRepository` |
| `service` | Motor estatístico, motor de regras anti-fraude, orquestração transacional e cliente de saída | `PriceStatisticsCalculator`, `OfferQualityFilterEngine`, `FilterBatchEvaluationService`, `FilterQueryService`, `ShareServiceClient` |
| `exception` | Tratamento global de erros HTTP (`400`, `401`, `404`, `422`, `500`) | `GlobalExceptionHandler`, `ErroResposta`, `RecursoNaoEncontradoException`, `RegraDeNegocioException` |
| `health` | Indicador customizado de saúde no Spring Boot Actuator | `FilterPipelineHealthIndicator` |

---

## 2. Fluxo Completo de Processamento de um Lote

Quando a API de Busca chama `POST /api/v1/filter/offers:evaluate-batch`, a requisição percorre o fluxo abaixo:

```mermaid
sequenceDiagram
    autonumber
    participant Busca as API de Busca (:8080)
    participant Auth as InternalApiKeyAuthFilter
    participant Svc as FilterBatchEvaluationService
    participant DB as Banco (JPA / HikariCP)
    participant Engine as Calculator + FilterEngine
    participant Share as API Compartilhamento (:8082)

    Busca->>Auth: POST /offers:evaluate-batch + Headers
    Auth->>Auth: Propaga/Gera X-Correlation-Id (MDC)
    alt Chave configurada e invalida/ausente
        Auth-->>Busca: 401 Unauthorized (ErroResposta)
    end
    Auth->>Svc: Inicia transacao (@Transactional)
    Svc->>DB: SELECT lote_avaliacao_filtro WHERE chave_idempotencia = ?
    alt Lote ja processado
        DB-->>Svc: Lote existente com payload_resposta_json
        Svc-->>Busca: 200 OK (Resposta original em cache de banco)
    else Novo lote
        Svc->>DB: Carrega loja_parceira, ofertas existentes (IN) e historico 90d (IN)
        loop Para cada UnifiedOfferDto no lote
            Svc->>Engine: Calcula custoEfetivoBrl + stats 30d/90d
            Engine->>Engine: Executa gates (Sandbox, Loja, URL, Estoque, Nota, Mediana 30d) e Score
            Svc->>Svc: Prepara UPSERT oferta_externa e INSERT condicional historico_preco_oferta
        end
        Svc->>DB: saveAll(oferta_externa) + saveAll(historico_preco_oferta)
        opt Existem ofertas APPROVED
            Svc->>Share: POST /api/v1/share/publish (timeout 3s/8s, fallback gracioso)
            Svc->>DB: Atualiza status_publicacao (DISPATCHED / FAILED_DISPATCH / PENDING)
        end
        Svc->>DB: INSERT lote_avaliacao_filtro + item_avaliacao_filtro
        Svc-->>Busca: 200 OK (FilterBatchResponse + X-Correlation-Id)
    end
```

### 2.1 Camada de Entrada, Segurança e Correlação (`InternalApiKeyAuthFilter`)

1. **Rastreamento (`X-Correlation-Id`):** Se a requisição não trouxer o header `X-Correlation-Id`, o filtro gera um UUID, grava no `MDC` (`correlationId`) para todos os logs da thread e devolve o mesmo valor no header da resposta HTTP.
2. **Autenticação entre serviços (`X-Internal-Api-Key`):** Aplicada a qualquer URI iniciada por `/api/v1/filter`. Quando `filter.security.internal-api-key` está preenchida, a comparação é feita em tempo constante via `MessageDigest.isEqual` para evitar ataques de *timing*. Se ausente ou incorreta, a requisição é barrada antes do controller com HTTP `401` no padrão `ErroResposta`.
3. **Rotas abertas internamente:** `/actuator/**` (monitoramento de saúde) e `/h2-console/**` (perfil `local`) não passam pela exigência da chave interna.

### 2.2 Tolerância a Falhas por Item no Payload (`FilterBatchRequest`)

- A validação estrutural (`@Valid`) no `FilterEvaluationController` exige apenas `batchId` não vazio e lista `offers` não nula.
- Os campos internos de `UnifiedOfferDto` **não** usam anotações Bean Validation bloqueantes para evitar que uma única oferta malformada derrube um lote inteiro de 100 ofertas com HTTP `400`.
- Se uma oferta chegar sem `retailer` ou `externalId`, `FilterBatchEvaluationService` a registra no resultado com `status = "REJECTED"` e motivo `MALFORMED_OFFER_MISSING_RETAILER_OR_EXTERNAL_ID`, seguindo normalmente com as demais ofertas do lote.

### 2.3 Idempotência Persistida (`X-Idempotency-Key`)

- O serviço extrai `X-Idempotency-Key` do header HTTP (ou usa `request.batchId()` caso o header não seja enviado).
- Antes de avaliar qualquer oferta, consulta `lote_avaliacao_filtro.chave_idempotencia`.
- Se o lote já existir no banco, `FilterBatchEvaluationService` desserializa `payload_resposta_json` diretamente para `FilterBatchResponse` e encerra a requisição **sem alterar `oferta_externa`, sem gravar pontos repetidos em `historico_preco_oferta` e sem republicar na API de Compartilhamento**.

---

## 3. Como Funcionam as Regras de Filtragem, Anti-Fraude e Pontuação

### 3.1 Cálculo do Custo Efetivo Real (`PriceStatisticsCalculator`)

Antes de comparar preços ou avaliar descontos, a API calcula o **custo efetivo total em BRL** (`custo_efetivo_brl`) que o consumidor realmente pagará:

$$\text{custoEfetivoBrl} = \max\Big(0,\; \text{currentPrice} + \text{estimatedImportTax} + \text{freteAplicável} - \text{descontoCupomVálido}\Big)$$

- **Imposto internacional:** soma `pricing.estimatedImportTax` (estimativa do *Remessa Conforme* enviada pela API de Busca, ex.: AliExpress).
- **Frete:** soma `shipping.minShippingCost` apenas quando `shipping.freeShipping == false` e o valor for positivo.
- **Cupom aplicável:** ignora cupons cuja data `coupon.validUntil` seja anterior ao instante atual. Se `discountType` for `PERCENTAGE` ou `PERCENT`, aplica o percentual sobre `currentPrice`; caso contrário (`FIXED` ou padrão), subtrai `discountValue` diretamente.

### 3.2 Série Histórica 30d/90d sem Contaminação

As estatísticas históricas são calculadas **antes** de inserir a observação do lote atual no histórico:
- **Janela de 90 dias (`menor_preco_90d`):** menor `custo_efetivo_brl` registrado nos últimos 90 dias.
- **Janela de 30 dias (`preco_medio_30d` e `preco_mediana_30d`):** média aritmética e **mediana exata** (elemento central em listas ímpares ou média dos dois centrais em listas pares) dos pontos de `custo_efetivo_brl` dos últimos 30 dias.
- **Fallback *cross-store* por EAN/GTIN:** se o par `(id_loja, id_externo)` ainda não possui histórico próprio e a oferta informa `eanGtin`, a API consulta o histórico recente dos últimos 90 dias de outras ofertas com o mesmo `ean_gtin` via `HistoricoPrecoOfertaRepository.findRecentByEanGtin`.

### 3.3 Regras de Aprovação e Rejeição (`OfferQualityFilterEngine`)

Todas as verificações são executadas para coletar todos os motivos aplicáveis em `rejectionReasons` (uma oferta só é `APPROVED` quando a lista de motivos é vazia):

| Ordem / Regra | Condição de Rejeição | Código em `rejectionReasons` | Parametrização (`application.properties`) |
|---|---|---|---|
| **1. Bloqueio Sandbox (`P-FIL-02`)** | `blockSandboxOffers == true` e `dataSourceMode == SANDBOX` | `SANDBOX_OFFER_NOT_PUBLISHABLE` | `filter.rules.block-sandbox-offers` (`true` prod / `false` local) |
| **2. Loja Ativa** | `loja_parceira.ativa == false` | `STORE_DISABLED` | Tabela `loja_parceira` (`PATCH /stores/{retailer}`) |
| **3. Validade da Oferta** | `timestamps.expiresAt <= now` | `OFFER_ALREADY_EXPIRED` | — |
| **4. Segurança de Link (SSRF)** | `urlAffiliate` ausente, não HTTP/HTTPS, sem host ou host `169.254.169.254` | `MISSING_OR_INVALID_AFFILIATE_URL` | — |
| **5. Preço Base Válido** | `pricing == null` ou `currentPrice == null` ou `currentPrice <= 0` | `INVALID_PRICE` | — |
| **6. Estoque (`P-FIL-03`)** | `stock == null` ou `!stock.inStock()` | `OUT_OF_STOCK` | — |
| **7. Estoque Mínimo (`P-FIL-03`)** | `availableQuantity != null` e `availableQuantity < minStock` *(aceita `null`, como Shopee/AliExpress)* | `INSUFFICIENT_STOCK: ...` | `filter.rules.min-stock` (`3`) |
| **8. Avaliação Mínima (`P-FIL-03`)** | `rating.averageStars != null` e `averageStars < minRating` | `LOW_PRODUCT_RATING: ...` | `filter.rules.min-rating` (`4.2`) |
| **9. Reputação do Vendedor** | `seller.reputationLevel` em `{RED, ORANGE, LOW, BAD, SUSPENDED, BLOCKED}` | `LOW_SELLER_REPUTATION: ...` | — |
| **10. Piso de Preço Efetivo** | `effectiveCostBrl < minEffectivePriceBrl` | `SUSPECTED_BELOW_MIN_PRICE_THRESHOLD` | `filter.rules.min-effective-price-brl` (`5.00`) |
| **11. Teto de Desconto Suspeito** | `pricing.discountPercentage > maxAnnouncedDiscountPct` | `SUSPECTED_FAKE_DISCOUNT_ABOVE_90PCT` | `filter.rules.max-announced-discount-pct` (`90.00`) |
| **12a. Anti-Fraude Histórico ("Metade do Dobro")** | Quando há `medianPrice30d`: desconto real `(1 - effectiveCostBrl / medianPrice30d) * 100 < minRequired` *(usa `desconto_minimo_override` da loja se configurado)* | `FAKE_DISCOUNT_DETECTED: ...` | `filter.rules.min-real-discount-pct` (`15.00`) |
| **12b. Regra *Cold-Start* (Sem Histórico)** | Compara `effectiveCostBrl` com `originalPrice`: desconto `< coldStartMinDiscountPct` (captura imposto de importação que anula o desconto); sem `originalPrice`, exige `discountPercentage >= coldStartMinDiscountPct` | `EFFECTIVE_DISCOUNT_BELOW_MINIMUM: ...` ou `INSUFFICIENT_DISCOUNT_OR_REFERENCE_PRICE` | `filter.rules.cold-start-min-discount-pct` (`15.00`) |

### 3.4 Fórmula do `qualityScore` (`0.00` a `100.00`)

1. **Desconto real/efetivo (até 40 pts):** `(min(realDiscountPct, 50) / 50) * 40`.
2. **Prova social (até 25 pts):**
   - Estrelas (até 15 pts): `(averageStars / 5.0) * 15` (ou base neutra `9.0` para loja oficial / `6.0` padrão quando não informada).
   - Volume `max(soldCount, reviewsCount)` (até 10 pts): `>= 1000` (`10`), `>= 200` (`7`), `>= 50` (`5`), `>= 10` (`3`), `> 0` (`1.5`).
3. **Confiabilidade da loja e logística (até 20 pts):**
   - Vendedor (até 12 pts): `12` se `isOfficialStore == true`; senão `min(10, loja_parceira.confianca_base / 10)` (padrão `4`).
   - Fulfillment (até 8 pts): `8` para `FULL`, `PRIME`, `SHOPEE_XPRESS`, `ALIEXPRESS_CHOICE`, `MAGALU_ENTREGAS`; `4` para outro valor informado.
4. **Benefícios adicionais e histórico 90d (até 15 pts):** frete grátis (`+6`), cupom (`+4`), preço PIX menor que `currentPrice` (`+2`), e custo efetivo menor ou igual ao menor preço dos últimos 90 dias (`+3`).
5. **Teto em rejeições:** ofertas sem preço válido, sem estoque ou bloqueadas por modo `SANDBOX` recebem `0.00`; demais ofertas `REJECTED` têm o score limitado a no máximo `39.99`.

---

## 4. Como Funciona a Comunicação com o Banco de Dados

### 4.1 Camada de Persistência, Pool e Dialetos

A comunicação com o banco é feita exclusivamente via **Spring Data JPA / Hibernate** sobre o pool **HikariCP**:
- **`spring.jpa.open-in-view=false`:** desativa o *Open Session in View*, garantindo que conexões JDBC não fiquem presas durante a serialização JSON da resposta HTTP.
- **`spring.jpa.hibernate.ddl-auto=validate`:** o Hibernate **nunca** cria ou altera tabelas em tempo de execução; ele valida no startup se as 5 entidades JPA correspondem exatamente ao schema criado pelo Flyway.
- **Suporte dual (PostgreSQL 16 e H2):**
  - **Padrão (Produção):** conecta ao PostgreSQL (`FILTER_DB_URL` com fallback para `DB_URL`, padrão `jdbc:postgresql://localhost:5432/catalogo`).
  - **Perfil `local` (`application-local.properties`):** conecta em H2 em memória com `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE` (`jdbc:h2:mem:filtros_local`) para execução imediata sem PostgreSQL instalado no host.

### 4.2 Gerenciamento de Migrations com Flyway no Banco Compartilhado

Como a `api-filtros` compartilha o mesmo database `catalogo` com a API atual (`catalogo-promocoes`, dona de 10 tabelas legadas), o Flyway foi configurado para coexistência isolada:

- **`spring.flyway.table=flyway_schema_history_filtros`:** cria uma tabela de histórico exclusiva da `api-filtros`, evitando conflito com eventuais migrations futuras de outros serviços.
- **`spring.flyway.baseline-on-migrate=true` e `spring.flyway.baseline-version=0`:** quando a `api-filtros` sobe pela primeira vez em um banco onde `produto`, `promocao`, etc. já existem, o Flyway faz o *baseline* do schema pré-existente na versão **`0`**, permitindo que `V1`, `V2` e `V3` ainda sejam executadas normalmente *(o padrão do Flyway seria versão `1`, o que pularia `V1`)*.
- **Separação por dialeto em `spring.flyway.locations`:**
  - `db/migration/common/V1__create_filter_schema.sql` — cria as 5 tabelas (`loja_parceira`, `oferta_externa`, `historico_preco_oferta`, `lote_avaliacao_filtro`, `item_avaliacao_filtro`) e índices B-Tree portáveis para PostgreSQL e H2.
  - `db/migration/common/V2__seed_partner_stores.sql` — insere de forma idempotente (`WHERE NOT EXISTS`) os 9 varejistas suportados (`SHOPEE`, `ALIEXPRESS`, `MERCADO_LIVRE`, `AMAZON`, `MAGALU`, `KABUM`, `CASAS_BAHIA`, `AMERICANAS`, `NETSHOES`).
  - `db/migration/postgresql/V3__postgresql_extensions_and_indexes.sql` — habilita `pg_trgm`, índices parciais (`WHERE ean_gtin IS NOT NULL`, `WHERE em_estoque = TRUE`, fila de publicação) e índice `GIN` trigram sobre `titulo`. Carregada apenas no perfil padrão PostgreSQL (omitida em `application-local.properties`).

### 4.3 Estratégias de Mapeamento JPA para Compatibilidade Estrita

- **Enums mapeados como `VARCHAR` explícito:** todos os campos enum (`modo_origem`, `status_filtro`, `status_publicacao`, `status_avaliacao`) usam `@Enumerated(EnumType.STRING)` combinados com `@JdbcTypeCode(SqlTypes.VARCHAR)`, evitando discrepâncias do Hibernate 6 entre `VARCHAR` no PostgreSQL e `ENUM` no H2 durante `ddl-auto=validate`.
- **Texto longo sem `@Lob`:** `lote_avaliacao_filtro.payload_resposta_json` utiliza `columnDefinition = "TEXT"` sem `@Lob`, impedindo que o Hibernate mapeie `String` como `OID` (*Large Object*) no PostgreSQL.
- **Chaves estrangeiras escalares sem associações *lazy*:** as entidades usam campos escalares (`idLoja`, `idOferta`, `idLote`) enquanto a integridade referencial e o `ON DELETE CASCADE` permanecem garantidos pelas *constraints* SQL do Flyway. Isso elimina `LazyInitializationException` e consultas N+1 ocultas.
- **Comprimentos alinhados aos dados reais:** `hash_conteudo` usa `VARCHAR(80)` (o hash gerado pela API de Busca possui `"sha256:"` + 64 hex = 71 caracteres) e `moeda` usa `VARCHAR(3)` em vez de `CHAR(3)`.

### 4.4 Operações no Banco Durante `evaluateBatch` (Escopo Transacional)

Toda a execução de `FilterBatchEvaluationService.evaluateBatch` roda dentro de uma única transação `@Transactional`:

1. **Verificação de idempotência (1 `SELECT`):** `loteRepository.findByChaveIdempotencia(idempotencyKey)`.
2. **Pré-carga em lote evitando N+1 (3 `SELECT`s no máximo):**
   - `lojaRepository.findAll()` carrega todas as configurações de lojas em mapa.
   - `ofertaRepository.findByIdExternoIn(externalIds)` busca todas as ofertas já conhecidas de uma só vez, indexadas em memória por `idLoja + ":" + idExterno`.
   - `historicoRepository.findByIdOfertaInAndRegistradoEmAfterOrderByRegistradoEmDesc(ids, now - 90d)` traz os últimos 90 dias de preços de todas as ofertas do lote em uma única consulta.
   - *(Somente se uma oferta for nova e tiver `eanGtin`)*: `historicoRepository.findRecentByEanGtin(ean, now - 90d)` com cache local por EAN dentro do lote.
   - Se uma loja ainda não existir em `loja_parceira`, `ensureStoreExists` cria o registro automaticamente para não violar a FK de `oferta_externa`.
3. ***UPSERT* em `oferta_externa`:**
   - Oferta inédita recebe `UUID.randomUUID()`.
   - Oferta já existente mantém seu **`UUID` original** para preservar o vínculo com todo o histórico em `historico_preco_oferta`.
   - Se o lote contiver duas vezes o mesmo `(id_loja, id_externo)`, o mapa em memória reutiliza a mesma entidade gerenciada pelo Hibernate sem disparar violação de `uq_oferta_loja_externo`.
   - **Regra anti-spam de publicação:** se a oferta já estava `PUBLISHED` e voltou a ser `APPROVED` com o mesmo `hash_conteudo` ou sem queda de preço efetivo $\ge 10\%$, mantém `status_publicacao = PUBLISHED` em vez de recolocar na fila como `PENDING`. Ofertas `REJECTED` recebem `NOT_APPLICABLE`.
4. **Gravação *Append-Only* Condicional em `historico_preco_oferta`:**
   - Um novo ponto de histórico só é inserido se `currentPrice > 0` **e** pelo menos uma condição for verdadeira:
     1. A oferta ainda não tem nenhum ponto no histórico;
     2. O `contentHash` mudou em relação ao ponto mais recente;
     3. Já se passaram mais de `filter.rules.history-dedup-minutes` (padrão `30` minutos) desde o último registro.
5. **Persistência inicial + atualização pós-compartilhamento + auditoria:**
   - Executa `ofertaRepository.saveAll` e `historicoRepository.saveAll`.
   - Despacha as ofertas `APPROVED` ao `ShareServiceClient`:
     - Se retornar `SENT`: atualiza `status_publicacao = DISPATCHED` nas ofertas que estavam `PENDING`;
     - Se retornar `FAILED_DEGRADED`: marca `status_publicacao = FAILED_DISPATCH` (ficam elegíveis para reprocessamento na fila);
     - Se `share-api.enabled=false` (`SKIPPED_DISABLED`): mantém `PENDING`.
   - Salva o registro consolidado em `lote_avaliacao_filtro` (incluindo o JSON completo de resposta) e os detalhes por item em `item_avaliacao_filtro`.

> **Ponto de atenção operacional:** como a chamada HTTP síncrona para a API de Compartilhamento (`ShareServiceClient`) ocorre dentro do método `@Transactional` (limitada pelos timeouts configuráveis de 3s conexão / 8s leitura), em cenários de alto volume futuro recomenda-se desacoplar o envio via *Transactional Outbox* ou evento assíncrono pós-commit para reduzir o tempo de retenção da conexão JDBC.

### 4.5 Leituras e Atualizações via `FilterQueryService`

Todos os endpoints `GET` operam com `@Transactional(readOnly = true)`:
- **Listagem dinâmica (`GET /api/v1/filter/offers`):** usa `JpaSpecificationExecutor` (`OfertaExternaRepository.findAll(spec, pageable)`) combinando filtros opcionais (`status`, `retailer`, `mode`, `minScore`, `onlyInStock`, `onlyNotExpired`, `search` em `titulo`/`skuCanonico`/`eanGtin`) ordenados por `scoreQualidade DESC, coletadoEm DESC`.
- **Fila pronta (`GET /api/v1/filter/queue/ready`):** executa a query JPQL `findReadyForPublicationQueue` retornando ofertas com `statusFiltro = APPROVED`, `emEstoque = true`, `expiraEm > now` e `statusPublicacao IN (PENDING, DISPATCHED, FAILED_DISPATCH)`, ordenadas pelo maior `scoreQualidade`.
- **Histórico (`GET /api/v1/filter/offers/{id}/price-history`):** busca todos os pontos de `historico_preco_oferta` ordenados por `registrado_em DESC` e recalcula as estatísticas de 30d/90d.
- **Escritas administrativas (`PATCH`):** `updatePublicationStatus` atualiza `status_publicacao` e `atualizado_em`; `updateStore` altera `ativa`, `rate_limit_tps`, `desconto_minimo_override` e `confianca_base` em `loja_parceira`.

---

## 5. Catálogo de Endpoints REST (`:8081`)

Exceto `/actuator/health`, todas as rotas abaixo exigem o header `X-Internal-Api-Key` quando `FILTER_INTERNAL_API_KEY` estiver configurada.

| Método e Rota | Finalidade | Parâmetros / Body | Efeito no Banco |
|---|---|---|---|
| `POST /api/v1/filter/offers:evaluate-batch` | Avalia lote vindo da API de Busca | Headers `X-Idempotency-Key`, `X-Correlation-Id`; Body `FilterBatchRequest` | Verifica/grava `lote_avaliacao_filtro`, faz *UPSERT* em `oferta_externa`, *INSERT* condicional em `historico_preco_oferta` e grava `item_avaliacao_filtro` |
| `GET /api/v1/filter/offers` | Busca paginada de ofertas filtradas | `status`, `retailer`, `mode`, `minScore`, `onlyInStock`, `onlyNotExpired`, `search`, `page`, `size` | Consulta paginada via `Specification` em `oferta_externa` |
| `GET /api/v1/filter/offers/{id}` | Consulta oferta pelo `UUID` | Path `id` (`UUID`) | `SELECT` por PK em `oferta_externa` |
| `GET /api/v1/filter/offers/by-store/{retailer}/{externalId}` | Consulta oferta pela chave natural da loja | Path `retailer`, `externalId` | `SELECT` por `(id_loja, id_externo)` |
| `GET /api/v1/filter/offers/{id}/price-history` | Retorna série temporal e estatísticas 30d/90d | Path `id` (`UUID`) | `SELECT` em `oferta_externa` + `historico_preco_oferta` |
| `GET /api/v1/filter/queue/ready` | Lista fila pronta para publicação ordenada por score | `page`, `size` | `SELECT` filtrado em `oferta_externa` |
| `PATCH /api/v1/filter/offers/{id}/publication-status` | Confirma/atualiza status de publicação | Body `{ "statusPublicacao": "PUBLISHED" }` | `UPDATE` em `oferta_externa` |
| `GET /api/v1/filter/batches/{batchId}` | Auditoria de um lote avaliado e seus itens | Path `batchId` | `SELECT` em `lote_avaliacao_filtro` + `item_avaliacao_filtro` |
| `GET /api/v1/filter/stores` | Lista as 9 lojas parceiras e parâmetros | — | `SELECT` em `loja_parceira` |
| `PATCH /api/v1/filter/stores/{retailer}` | Ativa/desativa loja ou ajusta `rateLimitTps`/`descontoMinimoOverride` | Body `AtualizarLojaRequest` | `UPDATE` em `loja_parceira` |
| `GET /api/v1/filter/metrics/summary` | Contadores agregados de ofertas, fila, histórico e lotes | — | `COUNT`s em `oferta_externa`, `historico_preco_oferta` e `lote_avaliacao_filtro` |
| `GET /actuator/health` | Saúde da aplicação, conexão JDBC e indicador `filterPipeline` | — | Validação JDBC + contadores básicos |

---

## 6. Variáveis de Ambiente e Perfis de Execução

Definidas em [application.properties](file:///c:/Users/monitoria/Desktop/API/api-de-gestao-e-compartilhamento-de-promocoes/api-filtros/src/main/resources/application.properties) e [application-local.properties](file:///c:/Users/monitoria/Desktop/API/api-de-gestao-e-compartilhamento-de-promocoes/api-filtros/src/main/resources/application-local.properties):

| Variável | Padrão (`prod` / default) | Padrão (`local`) | Descrição |
|---|---|---|---|
| `FILTER_SERVER_PORT` | `8081` | `8081` | Porta HTTP da API de Filtros |
| `SPRING_PROFILES_ACTIVE` | `prod` *(ou qualquer perfil diferente de `local`; sem definir, `spring.profiles.default=local` ativa H2)* | `local` | Define o perfil ativo; use `prod` em produção para conectar ao PostgreSQL e executar Flyway `V1..V3` |
| `FILTER_DB_URL` / `DB_URL` | `jdbc:postgresql://localhost:5432/catalogo` | `jdbc:h2:mem:filtros_local;...` | URL JDBC do banco compartilhado |
| `FILTER_DB_USERNAME` / `DB_USERNAME` | `postgres` | `sa` | Usuário do banco |
| `FILTER_DB_PASSWORD` / `DB_PASSWORD` | *(vazio)* | *(vazio)* | Senha do banco |
| `FILTER_JPA_DDL_AUTO` | `validate` | `validate` | Validação estrita do schema pelo Hibernate |
| `FILTER_INTERNAL_API_KEY` | *(vazio)* | *(vazio)* | Segredo compartilhado exigido em `X-Internal-Api-Key` |
| `FILTER_BLOCK_SANDBOX_OFFERS` | `true` | `false` | Bloqueia ofertas `SANDBOX` em produção |
| `FILTER_MIN_REAL_DISCOUNT_PCT` | `15.0` | `15.0` | Desconto real mínimo sobre mediana 30d |
| `FILTER_COLD_START_MIN_DISCOUNT_PCT` | `15.0` | `15.0` | Desconto efetivo mínimo sem histórico |
| `FILTER_MAX_ANNOUNCED_DISCOUNT_PCT` | `90.0` | `90.0` | Teto de desconto anunciado aceito |
| `FILTER_MIN_RATING` | `4.2` | `4.2` | Nota mínima do produto |
| `FILTER_MIN_STOCK` | `3` | `3` | Estoque mínimo quando informado |
| `FILTER_MIN_REVIEWS_NO_HISTORY` | `5` | `5` | Parâmetro reservado em `FilterProperties.Rules` (sem corte ativo no motor atual) |
| `FILTER_MIN_EFFECTIVE_PRICE_BRL` | `5.00` | `5.00` | Piso de custo efetivo em BRL |
| `FILTER_DEFAULT_EXPIRATION_HOURS` | `6` | `6` | TTL padrão quando `expiresAt` não vier na oferta |
| `FILTER_HISTORY_DEDUP_MINUTES` | `30` | `30` | Janela mínima para repetir ponto idêntico no histórico |
| `SHARE_API_ENABLED` | `false` | `false` | Ativa envio automático de aprovadas para `:8082` |
| `SHARE_API_BASE_URL` | `http://localhost:8082` | `http://localhost:8082` | URL base da API de Compartilhamento |
| `SHARE_INTERNAL_API_KEY` | *(vazio)* | *(vazio)* | Chave enviada no header `X-Internal-Api-Key` ao Serviço 4 |
| `SHARE_API_CONNECT_TIMEOUT_MS` / `READ_TIMEOUT_MS` | `3000` / `8000` | `3000` / `8000` | Timeouts HTTP de saída para a API de Compartilhamento |

---

## 7. Validações Realizadas até o Momento

- **Suíte automatizada (`api-filtros`):** 5/5 testes passando (`OfferQualityFilterEngineTest` [4/4] + `FilterApiIntegrationTest` [1/1]) cobrindo Flyway + `ddl-auto=validate`, segurança por chave interna, idempotência de lote, regra anti-fraude de 30 dias, custo efetivo com imposto internacional e endpoints de fila/histórico/métricas.
- **Integração ao vivo (`catalogo-promocoes` `:18080` $\rightarrow$ `api-filtros` `:18081`):** validada em perfil `local` com `POST /ofertas/coletar-e-filtrar` enviando 3 ofertas deduplicadas e retornando `filterDispatch.status = "SENT"` (`approved: 2`, `rejected: 1`), persistência em banco e retorno de HTTP `401` sem `X-Internal-Api-Key`.
- **Escopo de validação em PostgreSQL real:** os testes acima rodaram sobre H2 em `MODE=PostgreSQL` por não haver servidor PostgreSQL ativo na máquina local; o script [V3__postgresql_extensions_and_indexes.sql](file:///c:/Users/monitoria/Desktop/API/api-de-gestao-e-compartilhamento-de-promocoes/api-filtros/src/main/resources/db/migration/postgresql/V3__postgresql_extensions_and_indexes.sql) será aplicado automaticamente pelo Flyway quando conectado a uma instância PostgreSQL 16+.
