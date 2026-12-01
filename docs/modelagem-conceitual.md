# Modelagem Conceitual de Dados — Achôu (API de Gestão, Busca e Filtros)

Este documento apresenta o **Modelo Conceitual (MER / DER)** do banco de dados do projeto **Achôu**, derivado diretamente das entidades JPA em `src/main/java/com/ecommerce/catalogo/model/` e `api-filtros/src/main/java/com/ecommerce/filtros/model/`, consolidando também as especificações de [pendencias-outros-servicos.md](pendencias-outros-servicos.md) e [arquitetura-banco-filtros.md](arquitetura-banco-filtros.md).

---

## 1. Visão Geral do Domínio e Escopo

O modelo está dividido em dois blocos implementados no banco compartilhado `catalogo`:

1. **Núcleo da API de Gestão e Catálogo (Serviço 1 — 10 entidades JPA):**
   - **Catálogo de Produtos:** Supertipo `Produto` especializado de forma disjunta e total em `ProdutoFisico` e `ProdutoDigital`.
   - **Controle de Estoque:** Entidade fraca/dependente `Estoque`, vinculada em relação 1:1 com `Produto` por chave primária compartilhada (`sku`).
   - **Vitrines/Coleções:** `Catalogo` associado em relação muitos-para-muitos (N:M) a `Produto` por meio da entidade associativa `CatalogoProduto`, que armazena a ordenação (`ordem`) de exibição.
   - **Motor de Promoções (Strategy):** Supertipo `Promocao` especializado em três estratégias de desconto: `DescontoPercentual`, `DescontoQuantidade` e `CupomPromocional`.

2. **Núcleo do Pipeline de Filtros e Auditoria (Serviço 2 `api-filtros/` — 5 entidades JPA + Flyway):**
   - **Lojas Parceiras e Ofertas Externas:** `LojaParceira`, `OfertaExterna` e `HistoricoPrecoOferta`, armazenando ofertas multi-varejistas filtradas e sua série temporal de preços para combate a falsos descontos ("Metade do Dobro").
   - **Auditoria e Idempotência de Lotes:** `LoteAvaliacaoFiltro` e `ItemAvaliacaoFiltro`, garantindo idempotência por `X-Idempotency-Key` e rastreabilidade por lote.

---

## 2. Diagrama Entidade-Relacionamento (MER / DER)

### 2.1 Núcleo da API de Gestão (Implementado)

```mermaid
erDiagram
    PRODUTO {
        string sku PK "Identificador único (até 50 chars)"
        string tipo_produto "Discriminador: FISICO | DIGITAL"
        string nome "Obrigatório"
        decimal preco "Monetário (12,2), >= 0"
        boolean ativo "Padrão: true"
    }

    PRODUTO_FISICO {
        string sku PK, FK "Mesmo SKU de Produto"
        double peso "Obrigatório (> 0)"
        double altura "Obrigatório (> 0)"
        double largura "Obrigatório (> 0)"
        double profundidade "Obrigatório (> 0)"
    }

    PRODUTO_DIGITAL {
        string sku PK, FK "Mesmo SKU de Produto"
        string link_download "Obrigatório"
        string tipo_licenca "Obrigatório"
    }

    ESTOQUE {
        string sku PK, FK "PK compartilhada com Produto"
        int quantidade_disponivel "Obrigatório (>= 0)"
    }

    CATALOGO {
        bigint id_catalogo PK "Identificador surrogate"
        string nome "Obrigatório"
        string descricao "Opcional"
        boolean ativo "Padrão: true"
    }

    CATALOGO_PRODUTO {
        bigint id_catalogo PK, FK "Referência a Catalogo"
        string sku PK, FK "Referência a Produto"
        int ordem "Posição no catálogo (>= 0)"
    }

    PROMOCAO {
        bigint id PK "Identificador surrogate"
        boolean ativa "Padrão: true"
        string sku_produto "Alvo lógico (nulo apenas em cupom global)"
    }

    DESCONTO_PERCENTUAL {
        bigint id PK, FK "Mesmo ID de Promocao"
        decimal percentual "(5,2) em (0, 100]"
    }

    DESCONTO_QUANTIDADE {
        bigint id PK, FK "Mesmo ID de Promocao"
        int qtd_minima "Obrigatório (>= 2)"
        int qtd_gratis "Obrigatório (>= 1 e < qtd_minima)"
    }

    CUPOM_PROMOCIONAL {
        bigint id PK, FK "Mesmo ID de Promocao"
        string codigo UK "Único, obrigatório"
        decimal valor_fixo "(12,2) > 0"
        date validade "Obrigatório"
    }

    PRODUTO ||--o| PRODUTO_FISICO : "especializa (JOINED)"
    PRODUTO ||--o| PRODUTO_DIGITAL : "especializa (JOINED)"
    PRODUTO ||--o| ESTOQUE : "controla (1:1 identificador)"
    CATALOGO ||--o{ CATALOGO_PRODUTO : "possui"
    PRODUTO ||--o{ CATALOGO_PRODUTO : "integra"
    PRODUTO |o..o{ PROMOCAO : "alvo lógico (sem FK física no JPA)"
    PROMOCAO ||--o| DESCONTO_PERCENTUAL : "especializa (JOINED)"
    PROMOCAO ||--o| DESCONTO_QUANTIDADE : "especializa (JOINED)"
    PROMOCAO ||--o| CUPOM_PROMOCIONAL : "especializa (JOINED)"
```

### 2.2 Expansão do Pipeline Compartilhado (Proposto)

```mermaid
erDiagram
    LOJA_PARCEIRA {
        string id_loja PK "Ex: SHOPEE, ALIEXPRESS, AMAZON"
        string nome_exibicao "Obrigatório"
        boolean ativa "Padrão: true"
        decimal rate_limit_tps "Padrão: 5.0"
        timestamptz criado_em "Obrigatório"
    }

    OFERTA_EXTERNA {
        uuid id PK "Identificador único da oferta"
        string id_loja FK "Referência a LojaParceira"
        string id_externo "ID do anúncio no varejista"
        string modo_origem "REAL | SANDBOX"
        string sku_canonico "Chave de deduplicação"
        string ean_gtin "Código de barras GTIN"
        string titulo "Título da oferta"
        decimal preco_atual "Preço corrente"
        decimal preco_original "Preço de referência"
        decimal imposto_estimado "Estimativa Remessa Conforme"
        string status_filtro "APPROVED | REJECTED"
        string hash_conteudo "SHA-256 de deduplicação"
        timestamptz coletado_em "Timestamp da coleta"
        timestamptz expira_em "TTL da oferta"
    }

    HISTORICO_PRECO_OFERTA {
        bigint id PK "Identificador sequencial"
        uuid id_oferta FK "Referência a OfertaExterna"
        decimal preco_registrado "Preço observado"
        decimal imposto_estimado "Imposto observado"
        boolean em_estoque "Disponibilidade no momento"
        timestamptz registrado_em "Timestamp do registro"
    }

    LOJA_PARCEIRA ||--o{ OFERTA_EXTERNA : "origina"
    OFERTA_EXTERNA ||--o{ HISTORICO_PRECO_OFERTA : "registra série temporal"
```

---

## 3. Dicionário Conceitual de Entidades e Atributos

### 3.1 Entidades Implementadas (Núcleo JPA)

| Entidade | Tipo | Identificador | Atributos Principais e Domínios |
|---|---|---|---|
| **Produto** | Supertipo abstrato | `sku` (Texto, até 50) | `tipo_produto` (`FISICO` \| `DIGITAL`), `nome` (Texto obrigatório), `preco` (Monetário 12,2), `ativo` (Booleano). |
| **ProdutoFisico** | Subtipo de `Produto` | `sku` (herdado) | `peso`, `altura`, `largura`, `profundidade` (Reais obrigatórios). |
| **ProdutoDigital** | Subtipo de `Produto` | `sku` (herdado) | `link_download` (Texto/URL obrigatório), `tipo_licenca` (Texto obrigatório). |
| **Estoque** | Entidade dependente (1:1) | `sku` (herdado de `Produto`) | `quantidade_disponivel` (Inteiro não-negativo). |
| **Catalogo** | Entidade forte | `id_catalogo` (Inteiro longo) | `nome` (Texto obrigatório), `descricao` (Texto opcional), `ativo` (Booleano). |
| **CatalogoProduto** | Entidade associativa | `(id_catalogo, sku)` | `ordem` (Inteiro >= 0 que define a sequência no catálogo). |
| **Promocao** | Supertipo abstrato | `id` (Inteiro longo) | `ativa` (Booleano), `sku_produto` (Texto opcional — nulo apenas em cupons globais). |
| **DescontoPercentual** | Subtipo de `Promocao` | `id` (herdado) | `percentual` (Decimal 5,2 no intervalo `(0, 100]`). |
| **DescontoQuantidade** | Subtipo de `Promocao` | `id` (herdado) | `qtd_minima` (Inteiro >= 2), `qtd_gratis` (Inteiro >= 1 e `< qtd_minima`). |
| **CupomPromocional** | Subtipo de `Promocao` | `id` (herdado) | `codigo` (Texto único obrigatório), `valor_fixo` (Monetário 12,2 > 0), `validade` (Data obrigatória). |

### 3.2 Entidades Propostas (Pipeline Compartilhado)

| Entidade | Tipo | Identificador | Papel no Domínio |
|---|---|---|---|
| **LojaParceira** | Entidade forte | `id_loja` (Texto, 30) | Catálogo de varejistas integrados (`SHOPEE`, `ALIEXPRESS`, `AMAZON`, etc.) e seu limite de requisições (`rate_limit_tps`). |
| **OfertaExterna** | Entidade forte | `id` (`UUID`) | Oferta normalizada e avaliada pela API de Filtros; possui chave natural única `(id_loja, id_externo)`. |
| **HistoricoPrecoOferta** | Entidade fraca / série temporal | `id` (Inteiro longo) | Registro histórico de preço e disponibilidade vinculado a `OfertaExterna` para cálculo da mediana de 30/90 dias. |

---

## 4. Relacionamentos e Cardinalidades `(min, max)`

| Relacionamento | Origem -> Destino | Cardinalidade Origem | Cardinalidade Destino | Natureza / Observação |
|---|---|---|---|---|
| **Especialização de Produto** | `Produto` -> `ProdutoFisico` / `ProdutoDigital` | `(1, 1)` | `(0, 1)` por subtipo | Especialização **total e disjunta** (`FISICO` ou `DIGITAL`). |
| **Controle de Estoque** | `Produto` -> `Estoque` | `(0, 1)` | `(1, 1)` | Relacionamento **identificador** (`@MapsId`): `Estoque` compartilha a PK `sku` de `Produto`. |
| **Composição de Catálogo** | `Catalogo` <-> `Produto` (via `CatalogoProduto`) | `(0, N)` em `Catalogo` | `(0, M)` em `Produto` | Associação **N:M** identificada pelo par `(id_catalogo, sku)` com atributo próprio `ordem`. |
| **Aplicação de Promoção** | `Produto` -> `Promocao` | `(0, 1)` | `(0, N)` | Associação **lógica** por `sku_produto`: `sku_produto` é obrigatório para descontos por percentual/quantidade e opcional (nulo = global) para `CupomPromocional`. No mapeamento JPA atual não há `FOREIGN KEY` física. |
| **Especialização de Promoção** | `Promocao` -> `DescontoPercentual` / `DescontoQuantidade` / `CupomPromocional` | `(1, 1)` | `(0, 1)` por subtipo | Especialização **total e disjunta** via estratégia `JOINED`. |
| **Origem da Oferta** *(proposto)* | `LojaParceira` -> `OfertaExterna` | `(0, N)` | `(1, 1)` | Toda oferta externa pertence a uma única loja parceira. |
| **Série de Preços** *(proposto)* | `OfertaExterna` -> `HistoricoPrecoOferta` | `(0, N)` | `(1, 1)` | Entidade dependente com exclusão em cascata (`ON DELETE CASCADE`). |

---

## 5. Regras de Negócio e Restrições Conceituais

1. **Tipos de Produto (`ProdutoRequest`):** `tipo_produto` aceita exclusivamente `FISICO` ou `DIGITAL`. Produtos físicos exigem dimensões e peso válidos; produtos digitais exigem `link_download` e `tipo_licenca`.
2. **Preço e Estoque:** `preco` não pode ser negativo (`preco >= 0`), `quantidade_disponivel` em `Estoque` nunca pode ficar negativa (`quantidade_disponivel >= 0`), e reservas/reposições aceitam apenas quantidades maiores que zero.
3. **Desconto Percentual (`DescontoPercentualRequest`):** `percentual` deve ser estritamente maior que `0.00` e menor ou igual a `100.00` (`0 < percentual <= 100`).
4. **Desconto por Quantidade (`DescontoQuantidadeRequest`):** regra *"Leve `qtd_minima`, pague `(qtd_minima - qtd_gratis)`"* exige `qtd_minima >= 2`, `qtd_gratis >= 1` e `qtd_gratis < qtd_minima`.
5. **Cupom Promocional (`CupomRequest`):** `codigo` deve ser único em toda a base; `valor_fixo > 0`; `validade` determina expiração (`validade < data atual`); `sku_produto` pode ser `NULL` (cupom aplicável a qualquer produto) ou apontar para um `sku` específico.
6. **Ordenação em Catálogo (`CatalogoItemRequest`):** cada par `(id_catalogo, sku)` é único na tabela associativa e possui `ordem >= 0`.
7. **Unicidade de Oferta Externa *(proposto)*:** uma mesma loja não pode duplicar o mesmo anúncio externo (`UNIQUE (id_loja, id_externo)`), e `modo_origem` distingue explicitamente registros `REAL` de registros `SANDBOX`.
