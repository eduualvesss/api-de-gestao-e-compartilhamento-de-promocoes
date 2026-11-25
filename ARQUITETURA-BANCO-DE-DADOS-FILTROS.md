# Arquitetura do Banco de Dados Compartilhado — Pipeline de Promoções e API de Filtros

Este documento especifica **tudo o que deve ser provisionado, modelado, migrado, indexado, protegido e operado** no banco de dados PostgreSQL 16 (`catalogo`) a partir dos dados recebidos, enriquecidos e persistidos pela **API de Filtragem de Promoções (`api-filtros`)**.

---

## 1. Papel do Banco de Dados no Pipeline de 4 Serviços

No ecossistema completo (`Busca -> Filtros -> Banco de Dados -> Compartilhamento`), o PostgreSQL atua como **fonte única de verdade** para o histórico de preços, curadoria anti-fraude, auditoria de lotes e fila priorizada de publicação:

```mermaid
flowchart LR
    S1["1. API de Busca (:8080)<br/>catalogo-promocoes"] -->|"POST /api/v1/filter/offers:evaluate-batch<br/>Lote UnifiedOffer JSON"| S2["2. API de Filtros (:8081)<br/>api-filtros-promocoes"]
    S2 -->|"Leitura 30d/90d (Mediana & Mínimo)"| DB["3. PostgreSQL 16 (:5432)<br/>Database: catalogo"]
    S2 -->|"UPSERT oferta_externa<br/>INSERT historico_preco_oferta<br/>INSERT lote/item_avaliacao_filtro"| DB
    S2 -->|"POST /api/v1/share/publish<br/>Ofertas APPROVED"| S4["4. API de Compartilhamento (:8082)"]
    DB -->|"Polling / Pull Fila Ready<br/>(status_filtro = APPROVED)"| S4
    S1 -->|"10 Tabelas Legadas JPA<br/>(produto, promocao, catalogo...)"| DB
```

### 1.1 Coexistência de Domínios no Database `catalogo`

O banco `catalogo` abriga **dois subdomínios independentes** que não conflitam em nomes de tabela:

1. **Domínio Interno / Catálogo Próprio (10 tabelas gerenciadas pela API atual `:8080`):**
   - `produto`, `produto_fisico`, `produto_digital`, `promocao`, `desconto_percentual`, `desconto_quantidade`, `cupom_promocional`, `estoque`, `catalogo`, `catalogo_produto`.
2. **Domínio Externo / Curadoria de Ofertas Multi-Varejista (5 tabelas gerenciadas via Flyway pela `api-filtros` `:8081`):**
   - `loja_parceira` — cadastro mestre das 9 lojas/conectores (`SHOPEE`, `ALIEXPRESS`, `MERCADO_LIVRE`, `AMAZON`, `MAGALU`, `KABUM`, `CASAS_BAHIA`, `AMERICANAS`, `NETSHOES`), status ativo, `rate_limit_tps` e overrides de regra.
   - `oferta_externa` — estado consolidado mais recente de cada oferta externa, chaveada naturalmente por `UNIQUE (id_loja, id_externo)`, contendo dados originais da busca + métricas antifraude e `score_qualidade` calculados pelo filtro + máquina de estados de publicação.
   - `historico_preco_oferta` — série temporal append-only de preços observados, permitindo calcular **mediana de 30 dias** (combate a "metade do dobro") e **menor preço de 90 dias**.
   - `lote_avaliacao_filtro` — registro de auditoria e **idempotência** de lotes (`chave_idempotencia` única), armazenando o payload de resposta JSON exato para reentrega idempotente.
   - `item_avaliacao_filtro` — trilha analítica item a item de cada execução de lote (qual mediana 30d foi aplicada naquele instante, qual score foi calculado e por que uma oferta foi aprovada ou rejeitada).

---

## 2. Modelo Entidade-Relacionamento (Domínio de Filtros)

```mermaid
erDiagram
    loja_parceira ||--o{ oferta_externa : "id_loja"
    oferta_externa ||--o{ historico_preco_oferta : "id_oferta (CASCADE)"
    lote_avaliacao_filtro ||--o{ item_avaliacao_filtro : "id_lote (CASCADE)"
    oferta_externa ||--o{ item_avaliacao_filtro : "id_oferta (SET NULL)"

    loja_parceira {
        varchar30 id_loja PK
        varchar100 nome_exibicao
        boolean ativa
        numeric rate_limit_tps
        numeric desconto_minimo_override
        numeric confianca_base
        timestamptz criado_em
        timestamptz atualizado_em
    }

    oferta_externa {
        uuid id PK
        varchar30 id_loja FK
        varchar100 id_externo
        varchar15 modo_origem
        varchar120 sku_canonico
        varchar20 ean_gtin
        varchar500 titulo
        numeric preco_atual
        numeric preco_original
        numeric custo_efetivo_brl
        numeric desconto_real_calculado
        boolean desconto_real_verificado
        numeric preco_mediana_30d
        numeric menor_preco_90d
        numeric imposto_estimado
        numeric score_qualidade
        varchar20 status_filtro
        varchar25 status_publicacao
        varchar80 hash_conteudo
        timestamptz expira_em
    }

    historico_preco_oferta {
        bigint id PK
        uuid id_oferta FK
        numeric preco_registrado
        numeric preco_original_informado
        numeric preco_com_cupom
        numeric imposto_estimado
        numeric custo_efetivo_brl
        varchar60 codigo_cupom
        boolean em_estoque
        varchar80 hash_conteudo
        timestamptz registrado_em
    }

    lote_avaliacao_filtro {
        uuid id PK
        varchar64 batch_id
        varchar100 chave_idempotencia UK
        varchar100 correlation_id
        varchar100 instancia_origem
        int total_recebidas
        int total_aprovadas
        int total_rejeitadas
        varchar30 status_encaminhamento_share
        text payload_resposta_json
    }

    item_avaliacao_filtro {
        bigint id PK
        uuid id_lote FK
        uuid id_oferta FK
        varchar64 id_interno_busca
        varchar30 id_loja
        varchar100 id_externo
        numeric custo_efetivo_brl
        numeric mediana_30d_usada
        numeric score_qualidade
        varchar20 status_avaliacao
        boolean desconto_real_verificado
    }
```

---

## 3. Mapeamento Completo: Do Payload `UnifiedOffer` da API de Filtros para o Banco

A tabela abaixo mapeia **cada dado recebido ou calculado pela API de Filtros** para sua respectiva coluna física no PostgreSQL, incluindo decisões de tipagem que corrigem limitações de esboços anteriores:

### 3.1 Tabela `oferta_externa` (Estado Consolidado & Fila de Publicação)

| Origem (`UnifiedOffer` / Motor do Filtro) | Coluna SQL | Tipo PostgreSQL | Restrições / Default | Regra de Negócio / Observação |
|---|---|---|---|---|
| Gerado pela API de Filtros no `INSERT` | `id` | `UUID` | `PRIMARY KEY` | Preservado nos `UPDATE`s subsequentes (`UPSERT`) para não quebrar FKs em `historico_preco_oferta`. |
| `offer.retailer` | `id_loja` | `VARCHAR(30)` | `NOT NULL REFERENCES loja_parceira` | Parte 1 da chave natural única `uq_oferta_loja_externo`. |
| `offer.externalId` | `id_externo` | `VARCHAR(100)` | `NOT NULL` | Parte 2 da chave natural única `uq_oferta_loja_externo`. |
| `offer.connectorSource` | `fonte_conector` | `VARCHAR(60)` | `NULL` | Ex.: `SHOPEE_OPEN_API`, `ALIEXPRESS_SANDBOX`. |
| `offer.dataSourceMode` | `modo_origem` | `VARCHAR(15)` | `NOT NULL DEFAULT 'REAL'` | `REAL` ou `SANDBOX` (permite bloquear/auditar dados sintéticos). |
| `offer.skuCanonical` | `sku_canonico` | `VARCHAR(120)` | `NULL` | Chave de agrupamento *cross-store* (ex.: `EAN-7891234567890`). |
| `offer.eanGtin` | `ean_gtin` | `VARCHAR(20)` | `NULL` | Código de barras universal; indexado parcialmente quando `NOT NULL`. |
| `offer.title` | `titulo` | `VARCHAR(500)` | `NOT NULL` | Título normalizado; indexado via `pg_trgm` (`GIN`) para busca textual. |
| `offer.urlOriginal` | `url_original` | `VARCHAR(2048)` | `NOT NULL` | URL limpa na loja de origem. |
| `offer.urlAffiliate` | `url_afiliado` | `VARCHAR(2048)` | `NOT NULL` | Link monetizado; validado contra SSRF e protocolo HTTP(S). |
| `offer.imageUrl` | `url_imagem` | `VARCHAR(2048)` | `NULL` | Thumbnail de alta resolução para cards do Telegram/WhatsApp. |
| `offer.category.externalCategoryId` | `categoria_externa_id` | `VARCHAR(80)` | `NULL` | ID de categoria na loja de origem. |
| `offer.category.canonicalCategory` | `categoria_canonica` | `VARCHAR(80)` | `NULL` | Categoria normalizada (ex.: `SMARTPHONES`, `AUDIO`). |
| `offer.pricing.currency` | `moeda` | `VARCHAR(3)` | `NOT NULL DEFAULT 'BRL'` | Uso de `VARCHAR(3)` em vez de `CHAR(3)` evita divergência de `bpchar` com Hibernate `ddl-auto=validate`. |
| `offer.pricing.currentPrice` | `preco_atual` | `NUMERIC(12,2)` | `NOT NULL` | Preço vigente em BRL normalizado pela API de Busca. |
| `offer.pricing.originalPrice` | `preco_original` | `NUMERIC(12,2)` | `NULL` | Preço "De" informado pelo varejista (não confiável isoladamente). |
| `offer.pricing.pixOrCashPrice` | `preco_pix` | `NUMERIC(12,2)` | `NULL` | Preço à vista no PIX quando disponibilizado pelo conector. |
| `offer.pricing.installmentText` | `texto_parcelamento` | `VARCHAR(120)` | `NULL` | Ex.: `10x de R$ 429,90 sem juros`. |
| `offer.pricing.discountAbsolute` | `desconto_absoluto` | `NUMERIC(12,2)` | `NULL` | Diferença nominal anunciada em BRL. |
| `offer.pricing.discountPercentage` | `percentual_desconto` | `NUMERIC(5,2)` | `NULL` | Percentual anunciado pelo varejista. |
| **Calculado (`PriceStatisticsCalculator`)** | `custo_efetivo_brl` | `NUMERIC(12,2)` | `NOT NULL` | `currentPrice + estimatedImportTax + minShippingCost - cupomAplicavel`. Base oficial de comparação. |
| **Calculado (`OfferQualityFilterEngine`)** | `desconto_real_calculado` | `NUMERIC(6,2)` | `NULL` | `(1 - custo_efetivo_brl / mediana_30d) * 100` (ou vs `preco_original` em *cold-start*). |
| **Calculado (`OfferQualityFilterEngine`)** | `desconto_real_verificado` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | `TRUE` somente quando o desconto real supera o limiar mínimo sem fraude. |
| **Calculado (Consulta `historico_preco_oferta`)** | `preco_medio_30d` | `NUMERIC(12,2)` | `NULL` | Média dos últimos 30 dias usada nos metadados de resposta. |
| **Calculado (Consulta `historico_preco_oferta`)** | `preco_mediana_30d` | `NUMERIC(12,2)` | `NULL` | Mediana de 30 dias resistente a picos atípicos (*outliers*). |
| **Calculado (Consulta `historico_preco_oferta`)** | `menor_preco_90d` | `NUMERIC(12,2)` | `NULL` | Piso histórico de 90 dias (exibido nos templates de compartilhamento). |
| `offer.pricing.isInternational` | `internacional` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Indica compra internacional sujeita a tributos aduaneiros. |
| `offer.pricing.estimatedImportTax` | `imposto_estimado` | `NUMERIC(12,2)` | `NOT NULL DEFAULT 0.00` | Estimativa do *Remessa Conforme* (20%/60% II + 17% ICMS por dentro). |
| `offer.coupon.*` | `codigo_cupom`, `descricao_cupom`, `tipo_cupom`, `valor_cupom`, `cupom_valido_ate` | `VARCHAR` / `NUMERIC(12,2)` / `TIMESTAMPTZ` | `NULL` | Metadados completos de cupom (`FIXED` ou `PERCENTAGE`). |
| `offer.shipping.*` | `frete_gratis`, `custo_frete_minimo`, `tipo_fulfillment` | `BOOLEAN` / `NUMERIC(12,2)` / `VARCHAR(40)` | `frete_gratis NOT NULL` | Logística (`FULL`, `PRIME`, `SHOPEE_XPRESS`, `ALIEXPRESS_CHOICE`). |
| `offer.rating.*` | `avaliacao_media`, `total_avaliacoes`, `total_vendidos` | `NUMERIC(3,2)` / `INT` / `INT` | `NULL` | Corte mínimo `avaliacao_media >= 4.2` quando informado. |
| `offer.seller.*` | `vendedor_id_externo`, `vendedor_nome`, `loja_oficial`, `reputacao_vendedor` | `VARCHAR` / `BOOLEAN` | `loja_oficial NOT NULL` | Peso de confiabilidade no cálculo do `score_qualidade`. |
| `offer.stock.*` | `estoque_disponivel`, `em_estoque` | `INT` / `BOOLEAN` | `em_estoque NOT NULL DEFAULT TRUE` | Corte `estoque_disponivel >= 3` quando informado; `em_estoque = FALSE` bloqueia publicação. |
| **Calculado (`OfferQualityFilterEngine`)** | `score_qualidade` | `NUMERIC(5,2)` | `NULL` | Nota `0.00` a `100.00` (40% desconto real, 25% prova social, 20% loja/logística, 15% bônus). |
| **Calculado (`OfferQualityFilterEngine`)** | `status_filtro` | `VARCHAR(20)` | `NOT NULL` | `APPROVED`, `REJECTED` ou `EXPIRED`. |
| **Calculado (`OfferQualityFilterEngine`)** | `motivos_rejeicao` | `VARCHAR(2048)` | `NULL` | Códigos concatenados por ` \| ` (ex.: `FAKE_DISCOUNT_DETECTED`, `SANDBOX_OFFER_NOT_PUBLISHABLE`). |
| **Máquina de Estados (`FilterBatchEvaluationService`)** | `status_publicacao` | `VARCHAR(25)` | `NOT NULL DEFAULT 'PENDING'` | `PENDING` -> `DISPATCHED` -> `PUBLISHED` (ou `FAILED_DISPATCH` / `NOT_APPLICABLE`). |
| `batchRequest.batchId` | `ultimo_lote_id` | `VARCHAR(64)` | `NULL` | Rastreabilidade do último lote que atualizou o registro. |
| `offer.contentHash` | `hash_conteudo` | `VARCHAR(80)` | `NOT NULL` | **Ajuste crítico:** `catalogo-promocoes` gera `"sha256:" + 64 hex = 71 chars`, portanto `VARCHAR(64)` truncaria; usar `VARCHAR(80)`. |
| `offer.timestamps.*` + relógio do filtro | `coletado_em`, `avaliado_em`, `expira_em`, `atualizado_em` | `TIMESTAMPTZ` | `NOT NULL` | Controle de TTL (padrão +6h se `expiresAt` não vier preenchido). |

### 3.2 Tabela `historico_preco_oferta` (Série Temporal Anti-Fraude)

Cada registro representa um ponto temporal válido (`preco_atual > 0`) gravado apenas quando a oferta é inédita, houve variação no `hash_conteudo`, ou o último ponto tem mais de `FILTER_HISTORY_DEDUP_MINUTES` (padrão `30` minutos), evitando inchaço redundante:

- `id` (`BIGSERIAL` / `BIGINT GENERATED BY DEFAULT AS IDENTITY`), `id_oferta` (`UUID FK -> oferta_externa.id ON DELETE CASCADE`), `preco_registrado`, `preco_original_informado`, `preco_com_cupom`, `imposto_estimado`, `custo_efetivo_brl`, `codigo_cupom`, `em_estoque`, `hash_conteudo`, `registrado_em`.

### 3.3 Tabelas `lote_avaliacao_filtro` e `item_avaliacao_filtro` (Idempotência e Auditoria)

- **`lote_avaliacao_filtro`:** garante que reenvios com o mesmo header `X-Idempotency-Key` devolvam o `payload_resposta_json` original sem reprocessar regras, sem duplicar histórico de preços e sem disparar notificações duplicadas na API de Compartilhamento.
- **`item_avaliacao_filtro`:** fotografa a decisão exata de cada item no momento do lote (`mediana_30d_usada`, `menor_90d_usado`, `custo_efetivo_brl`, `score_qualidade`, `status_avaliacao`, `motivos_rejeicao`), viabilizando auditoria e ajuste fino de limiares sem perda de contexto histórico quando `oferta_externa` for sobrescrita por coletas futuras.

---

## 4. Passo a Passo para Arquitetar e Provisionar o PostgreSQL 16

### Etapa 1 — Provisionamento da Instância e Extensões

No PostgreSQL 16+ (container `postgres:16-alpine` do `docker-compose.proposto.yml` ou instalação nativa), criar o banco `catalogo` em `UTF8` e habilitar `pg_trgm`:

```sql
CREATE DATABASE catalogo WITH ENCODING 'UTF8';
\c catalogo;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
```

### Etapa 2 — Controle de Versão de Schema com Flyway (Coexistência Segura)

A `api-filtros` é a **dona oficial das migrations** do domínio de ofertas externas e utiliza **Flyway** com `spring.jpa.hibernate.ddl-auto=validate`:

1. **Tabela de histórico isolada:** `spring.flyway.table=flyway_schema_history_filtros` impede colisão caso a API de Gestão/Busca ou outro serviço adote Flyway próprio no mesmo schema `public`.
2. **Baseline em versão `0` (`baseline-on-migrate=true`, `baseline-version=0`):** Como as 10 tabelas legadas da API de Gestão (`produto`, `promocao`, etc.) podem já existir no banco `catalogo` quando a `api-filtros` subir pela primeira vez, `baseline-version=0` garante que o Flyway faça o baseline do schema pré-existente na versão `0` e **ainda execute** `V1`, `V2` e `V3`. *(Atenção: o padrão do Flyway é `baseline-version=1`, o que pularia `V1__create_filter_schema.sql`!)*
3. **Separação de dialeto nas migrations:**
   - `db/migration/common/V1__create_filter_schema.sql` — DDL ANSI/PostgreSQL portável para produção e H2 `MODE=PostgreSQL` nos testes automatizados.
   - `db/migration/common/V2__seed_partner_stores.sql` — Carga inicial idempotente das 9 lojas parceiras.
   - `db/migration/postgresql/V3__postgresql_extensions_and_indexes.sql` — Recursos nativos do PostgreSQL 16 (`CREATE EXTENSION IF NOT EXISTS pg_trgm`, índices parciais `WHERE` e índice `GIN` trigram).

### Etapa 3 — Índices Críticos de Performance

Implementados em `V1` e `V3`:

| Índice | Tabela | Definição | Finalidade |
|---|---|---|---|
| `uq_oferta_loja_externo` | `oferta_externa` | `UNIQUE (id_loja, id_externo)` | Garantir unicidade por varejista/ID externo e viabilizar `UPSERT` atômico (`ON CONFLICT`). |
| `idx_oferta_ean_gtin` | `oferta_externa` | `(ean_gtin) WHERE ean_gtin IS NOT NULL` | Busca *cross-store* e fallback histórico por código de barras sem indexar nulos. |
| `idx_oferta_sku_canonico` | `oferta_externa` | `(sku_canonico)` | Agrupamento de ofertas equivalentes entre lojas. |
| `idx_oferta_status_score` | `oferta_externa` | `(status_filtro, score_qualidade DESC, coletado_em DESC) WHERE em_estoque = TRUE` | Vitrine/listagem paginada ordenada por qualidade. |
| `idx_oferta_fila_publicacao` | `oferta_externa` | `(status_publicacao, score_qualidade DESC, expira_em ASC) WHERE status_filtro = 'APPROVED' AND em_estoque = TRUE` | Leitura ultrarrápida da fila pela API de Compartilhamento. |
| `idx_oferta_titulo_trgm` | `oferta_externa` | `USING gin (titulo gin_trgm_ops)` | Buscas parciais `ILIKE '%termo%'` sem *Sequential Scan*. |
| `idx_historico_oferta_data` | `historico_preco_oferta` | `(id_oferta, registrado_em DESC)` | Index-only/range scan para janelas de 30d e 90d. |
| `idx_lote_batch_id` / `idx_item_avaliacao_lote` | `lote_avaliacao_filtro` / `item_avaliacao_filtro` | `(batch_id)` / `(id_lote)` | Auditoria rápida por lote. |

### Etapa 4 — Segurança e Segregação de Privilégios (`P-DB-02`: Least Privilege)

Em produção, os microsserviços **não devem** compartilhar o superusuário `postgres`. Execute o script de provisionamento de roles abaixo após as migrations:

```sql
-- 1. Criacao das roles dedicadas por servico (substitua as senhas via Vault/Secrets)
CREATE ROLE role_busca NOINHERIT LOGIN PASSWORD '<SENHA_FORTE_BUSCA>';
CREATE ROLE role_filtros NOINHERIT LOGIN PASSWORD '<SENHA_FORTE_FILTROS>';
CREATE ROLE role_compartilhamento NOINHERIT LOGIN PASSWORD '<SENHA_FORTE_SHARE>';

GRANT CONNECT ON DATABASE catalogo TO role_busca, role_filtros, role_compartilhamento;
GRANT USAGE ON SCHEMA public TO role_busca, role_filtros, role_compartilhamento;

-- 2. API de Busca (Servico 1): dona apenas das 10 tabelas internas; leitura opcional em oferta_externa
GRANT SELECT, INSERT, UPDATE, DELETE ON
    produto, produto_fisico, produto_digital, promocao,
    desconto_percentual, desconto_quantidade, cupom_promocional,
    estoque, catalogo, catalogo_produto
TO role_busca;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO role_busca;
GRANT SELECT ON loja_parceira, oferta_externa TO role_busca;

-- 3. API de Filtros (Servico 2): leitura/escrita apenas nas 5 tabelas de curadoria e historico
GRANT SELECT, INSERT, UPDATE ON loja_parceira, oferta_externa TO role_filtros;
GRANT SELECT, INSERT ON historico_preco_oferta, lote_avaliacao_filtro, item_avaliacao_filtro TO role_filtros;
GRANT USAGE, SELECT ON SEQUENCE historico_preco_oferta_id_seq, item_avaliacao_filtro_id_seq TO role_filtros;
-- Em CI/CD de deploy que roda Flyway com usuario migrador dedicado, manter CREATE/ALTER separado do runtime

-- 4. API de Compartilhamento (Servico 4): leitura da fila/historico e atualizacao exclusiva do status de publicacao
GRANT SELECT ON loja_parceira, oferta_externa, historico_preco_oferta TO role_compartilhamento;
GRANT UPDATE (status_publicacao, atualizado_em) ON oferta_externa TO role_compartilhamento;
```

---

## 5. Queries Operacionais e Analíticas de Referência (PostgreSQL)

### 5.1 Cálculo SQL Nativo da Mediana de 30 Dias e Mínimo de 90 Dias

```sql
SELECT
    PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY custo_efetivo_brl)
        FILTER (WHERE registrado_em >= NOW() - INTERVAL '30 days') AS mediana_30d,
    AVG(custo_efetivo_brl)
        FILTER (WHERE registrado_em >= NOW() - INTERVAL '30 days') AS media_30d,
    MIN(custo_efetivo_brl) AS menor_90d
FROM historico_preco_oferta
WHERE id_oferta = :idOferta
  AND registrado_em >= NOW() - INTERVAL '90 days';
```

### 5.2 Consumo Concorrente da Fila pela API de Compartilhamento (Sem Duplicidade)

Caso múltiplas réplicas da API de Compartilhamento consumam o banco diretamente (padrão *Transactional Worker*), usar `FOR UPDATE SKIP LOCKED`:

```sql
WITH selecionadas AS (
    SELECT id
    FROM oferta_externa
    WHERE status_filtro = 'APPROVED'
      AND em_estoque = TRUE
      AND expira_em > NOW()
      AND status_publicacao IN ('PENDING', 'FAILED_DISPATCH')
    ORDER BY score_qualidade DESC, coletado_em DESC
    LIMIT 20
    FOR UPDATE SKIP LOCKED
)
UPDATE oferta_externa o
SET status_publicacao = 'DISPATCHED',
    atualizado_em = NOW()
FROM selecionadas s
WHERE o.id = s.id
RETURNING o.*;
```

### 5.3 Busca Textual Fuzzy com `pg_trgm` (Deduplicação / Pesquisa)

```sql
SELECT id, id_loja, id_externo, titulo, custo_efetivo_brl, score_qualidade,
       similarity(titulo, :termo) AS sim
FROM oferta_externa
WHERE status_filtro = 'APPROVED'
  AND titulo % :termo
ORDER BY sim DESC, score_qualidade DESC
LIMIT 20;
```

---

## 6. Estratégia de Escala, Retenção, Particionamento e Manutenção

1. **Particionamento Mensal de `historico_preco_oferta` (quando > 5M linhas):**
   - Converter `historico_preco_oferta` para `PARTITION BY RANGE (registrado_em)` com partições mensais (`historico_preco_oferta_2026_11`, `2026_12`, etc.) e `PRIMARY KEY (id, registrado_em)`.
   - Isso permite descartar históricos com mais de 180/365 dias via `DROP TABLE historico_preco_oferta_YYYY_MM` instantaneamente sem gerar *bloat* ou lock de `DELETE`.
2. **Job de Expiração e Retenção (`TTL`):**
   - Marcar ofertas vencidas: `UPDATE oferta_externa SET status_filtro = 'EXPIRED', atualizado_em = NOW() WHERE status_filtro = 'APPROVED' AND expira_em < NOW();`
   - Limpeza de auditoria antiga: arquivar/purgar `lote_avaliacao_filtro` e `item_avaliacao_filtro` após 90 dias (o `payload_resposta_json` pode crescer e não é necessário além da janela de idempotência/auditoria).
3. **Tuning de `autovacuum` para `oferta_externa`:**
   - Como `oferta_externa` sofre alto volume de `UPDATE` (`UPSERT` por coleta contínua), reduzir `autovacuum_vacuum_scale_factor = 0.05` e `autovacuum_analyze_scale_factor = 0.02` nesta tabela para evitar degradação dos índices parciais e acúmulo de *dead tuples*.
4. **Backup & PITR:**
   - Configurar `pg_dump` diário lógico + arquivamento contínuo de WAL (*Point-in-Time Recovery*) em produção.

---

## 7. Checklist de Verificação de Prontidão do Banco de Dados

- [ ] Instância PostgreSQL 16 ativa na porta `5432` com database `catalogo` em `UTF8` e timezone `America/Sao_Paulo`.
- [ ] Extensão `pg_trgm` habilitada no schema `public`.
- [ ] Migrations Flyway da `api-filtros` (`V1`, `V2`, `V3`) aplicadas com sucesso e registradas em `flyway_schema_history_filtros`.
- [ ] `spring.jpa.hibernate.ddl-auto=validate` validado sem divergências no startup da `api-filtros`.
- [ ] Roles segregadas (`role_busca`, `role_filtros`, `role_compartilhamento`) configuradas em produção no lugar do superusuário `postgres`.
- [ ] Rotina agendada de expiração (`expira_em < NOW()`) e retenção de lotes/histórico configurada.
