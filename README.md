# Achôu — Plataforma de Gestão, Busca, Filtragem Antifraude e Vitrine de Promoções

O **Achôu** é um ecossistema completo para coleta multi-varejista, validação antifraude de descontos ("Metade do Dobro") com série temporal de preços e exibição pública de ofertas em vitrine web.

## Arquitetura do Ecossistema

```text
  Varejistas (Shopee, AliExpress, Mercado Livre, Amazon, Lomadee)
          │
          ▼
┌───────────────────────────────┐     POST /api/v1/filter/offers:evaluate-batch
│ 1. API de Catálogo & Busca    │ ──────────────────────────────────────────────┐
│    Spring Boot 3.5 / Java 25  │                                               ▼
│    Porta :8080 (raiz)         │                               ┌───────────────────────────────┐
└───────────────────────────────┘                               │ 2. API de Filtros Antifraude  │
                                                                │    Spring Boot 3.5 / Java 25  │
  PostgreSQL 16 + Flyway (banco compartilhado `catalogo`) ◄────►│    Porta :8081 (api-filtros/) │
                                                                └───────────────┬───────────────┘
                                                                                │ GET /api/v1/filter/offers
                                                                                ▼
                                                                ┌───────────────────────────────┐
                                                                │ 3. Vitrine Achôu              │
                                                                │    Node.js 22+ (sem deps)     │
                                                                │    Porta :3000 (achou-vitrine)│
                                                                └───────────────────────────────┘
```

## Módulos do Repositório

| Módulo | Caminho | Stack | Porta | Responsabilidade |
|---|---|---|---|---|
| **API de Catálogo & Busca** | `./src/` | Java 25 LTS, Spring Boot 3.5.16, JPA | `:8080` | CRUD de produtos (`FISICO`/`DIGITAL`), estoque com lock pessimista, promoções (Strategy), catálogos e orquestrador paralelo de conectores externos com deduplicação, circuit breaker e Remessa Conforme. |
| **API de Filtros Antifraude** | [`api-filtros/`](api-filtros/README.md) | Java 25 LTS, Spring Boot 3.5.16, Flyway | `:8081` | Recebe lotes via `X-Idempotency-Key`, calcula custo efetivo BRL, combate falsos descontos contra mediana de 30 dias, calcula `qualityScore` (`0–100`) e expõe fila e ofertas aprovadas. |
| **Vitrine Achôu** | [`achou-vitrine/`](achou-vitrine/README.md) | Node.js 20+ (ES Modules, zero deps) | `:3000` | Proxy seguro (oculta `API_URL` e `X-Internal-Api-Key`), adaptador tolerante a contratos e interface web responsiva com modo demonstração e modo ao vivo. |

## Como Rodar

### Opção 1: Docker Compose (stack completo)

```powershell
Copy-Item .env.example .env
# Edite POSTGRES_PASSWORD e FILTER_INTERNAL_API_KEY no .env
docker compose up -d --build
```

Serviços expostos:
- **Vitrine Achôu:** http://localhost:3000
- **API de Busca & Catálogo:** http://localhost:8080 (`/actuator/health`)
- **API de Filtros Antifraude:** http://localhost:8081 (`/actuator/health`)

### Opção 2: Local (Windows / PowerShell sem Docker, perfil `local` com H2)

> Requer **JDK 25 LTS** e **Node.js 20+** (22/24 recomendados).

1. **Subir API de Filtros (`:8081`)** — Terminal 1:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.4"
   cd api-filtros
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
2. **Subir API de Busca & Catálogo (`:8080`)** — Terminal 2:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.4"
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
   *(Para simular `:8081`/`:8082` embutidos sem subir `api-filtros/`, defina `$env:LOCAL_SIMULATORS_ENABLED = "true"` antes de iniciar.)*
3. **Subir Vitrine Achôu (`:3000`)** — Terminal 3:
   ```powershell
   cd achou-vitrine
   npm ci
   $env:API_URL = 'http://localhost:8081/api/v1/filter/offers?status=APPROVED&onlyNotExpired=true&size=100'
   npm start
   ```

## Principais Endpoints

### API de Catálogo & Busca (`:8080`)
- **Produtos, Estoque, Promoções e Catálogos:** `/produtos`, `/produtos/{sku}/preco-final`, `/estoque/{sku}`, `/promocoes`, `/catalogos`
- **Busca Multi-varejista e Conectores:** `GET /ofertas/busca`, `POST /ofertas/coletar-e-filtrar`, `GET /ofertas/{loja}/{idExterno}`, `GET /lojas`, `PATCH /lojas/{loja}/ativar`, `PATCH /lojas/{loja}/modo`

### API de Filtros (`:8081`)
- `POST /api/v1/filter/offers:evaluate-batch` — Avaliação em lote idempotente
- `GET /api/v1/filter/offers` — Listagem paginada com filtros (`status`, `retailer`, `mode`, `minScore`, `onlyInStock`, `onlyNotExpired`, `search`)
- `GET /api/v1/filter/offers/{id}/price-history` — Série temporal de preços (30d/90d)
- `GET /api/v1/filter/queue/ready` e `GET /api/v1/filter/metrics/summary`

## Testes Automatizados

```powershell
# 1. API de Busca & Catálogo (Java 25)
.\mvnw.cmd -B test

# 2. API de Filtros (Java 25)
.\mvnw.cmd -f api-filtros/pom.xml -B test

# 3. Vitrine Achôu (Node.js)
cd achou-vitrine; npm run build; npm test
```

## Documentação Técnica (`docs/`)

- [Modelagem Conceitual (MER / DER)](docs/modelagem-conceitual.md)
- [Modelo Físico DDL (PostgreSQL 16+)](docs/modelo-fisico.sql)
- [Arquitetura do Banco de Filtros](docs/arquitetura-banco-filtros.md)
- [Documentação da API de Filtros e Comunicação](docs/api-filtros-comunicacao-banco.md)
- [Requisitos para Rodar e Variáveis de Ambiente](docs/requisitos-para-rodar.md)
- [Pendências de Integração com Outros Serviços](docs/pendencias-outros-servicos.md)
- [Histórico de Expansão](docs/changelog-expansao.md)
