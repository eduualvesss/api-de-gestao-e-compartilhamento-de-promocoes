# Achôu — vitrine de promoções (v3)

## 1. Objetivo
Vitrine pública das promoções coletadas pelo pipeline deste repositório (Serviço 1, API de Busca; Serviço 2, API de Filtros). Não tem checkout próprio: mostra a oferta, explica o risco recebido do back-end e encaminha o consumidor à loja (link de afiliado quando existir). Sem `API_URL`, roda em **modo demonstração** com oito ofertas fictícias claramente identificadas.

## 2. Executar no Windows (VS Code)
Requisitos: Node.js 20 ou superior (testado com 22 e 24) e um navegador. Não há dependências externas.

```powershell
cd achou-vitrine
npm ci
npm run dev        # recarrega o servidor ao salvar; ou: npm start
```

Abra http://localhost:3000. Para outra porta: `$env:PORT = '3001'` antes de iniciar.

## 3. Integração com as APIs do pipeline
O navegador fala só com o servidor da vitrine (`GET /api/offers`). O servidor consulta a API configurada, **adapta** a resposta (`src/adapter.mjs`) e nunca expõe ao navegador a URL nem a chave do back-end.

| Variável | Para quê | Padrão |
|---|---|---|
| `API_URL` | Endpoint completo de onde ler as ofertas | vazio = modo demo |
| `API_KEY` | Enviada como `X-Internal-Api-Key` (exigida pela API de Filtros quando `FILTER_INTERNAL_API_KEY` está definida) | vazio |
| `CACHE_MS` | Cache da resposta no servidor, para que o polling dos navegadores não sobrecarregue os conectores | `20000` |
| `PORT` | Porta da vitrine | `3000` |

> Também está disponível o endpoint leve `GET /health` para checagens de saúde em container/CI.

**Recomendado: ofertas aprovadas pela API de Filtros (Serviço 2, porta 8081).**
```powershell
$env:API_URL = 'http://localhost:8081/api/v1/filter/offers?status=APPROVED&onlyNotExpired=true&onlyInStock=true&size=100'
$env:API_KEY = '<mesma chave de FILTER_INTERNAL_API_KEY>'
npm start
```

**Alternativa: ofertas brutas da API de Busca (Serviço 1, porta 8080), sem crivo antifraude.**
```powershell
$env:API_URL = 'http://localhost:8080/ofertas/busca?limite=50'
npm start
```

No perfil `local` da API de Busca, o simulador de contrato da API de Filtros também responde em `:8081/api/v1/filter/offers` (formato `{totalApproved, offers}`). A vitrine aceita esse formato. Para voltar ao modo demo: `Remove-Item Env:API_URL` e reinicie.

### Formatos aceitos (detectados registro a registro)
- `Page<OfertaFiltradaResponse>` da API de Filtros (`content: [...]`, campos planos);
- `AggregatedSearchResponse` da API de Busca e o simulador (`offers: UnifiedOffer[]`, campos aninhados);
- o contrato nativo da vitrine e nomes em português (`precoAtual`, `titulo`, `loja`…), preços como `"R$ 1.299,90"`, datas ISO, epoch ou `LocalDateTime` em array.

### Mapeamento principal
| Vitrine | API de Filtros | API de Busca (`UnifiedOffer`) |
|---|---|---|
| `price` / `originalPrice` | `currentPrice` / `originalPrice` | `pricing.currentPrice` / `pricing.originalPrice` |
| `store` | `retailer` (`MERCADO_LIVRE` → "Mercado Livre") | `retailer` |
| `category` | `canonicalCategory` (normalizada: `ELETRONICOS` → "Eletrônicos") | `category.canonicalCategory` |
| `heat` (calor) | `qualityScore` (0–100) | não informado (medidor oculto) |
| `url` | `urlAffiliate`, senão `urlOriginal` | idem |
| `updatedAt` / `expiresAt` | `updatedAt`, `evaluatedAt`, `collectedAt` / `expiresAt` | `timestamps.collectedAt` / `timestamps.expiresAt` |
| extras | `pixOrCashPrice`, `freeShipping`, `averageStars`, `reviewsCount`, `soldCount`, `sellerName`, `isOfficialStore`, `couponCode`, `historicalLowestPrice90d`, `historicalMedianPrice30d`, `realDiscountPercentage`, `realDiscountVerified`, `isInternational`, `estimatedImportTax`, `effectiveCostBrl`, `availableQuantity` | equivalentes em `pricing`, `coupon`, `rating`, `seller`, `shipping`, `stock` |

### Risco (regra provisória, a confirmar com o time do back-end)
A vitrine não inventa reputação: o risco sai dos critérios auditáveis do próprio filtro.

| Situação no back-end | Risco exibido |
|---|---|
| `filterStatus = APPROVED` e `realDiscountVerified = true` | Baixo |
| `APPROVED` sem histórico, vendedor não oficial e sinais fracos (nota < 60, < 50 avaliações ou avaliação < 4,3) | Alto |
| `APPROVED` sem histórico para verificar o desconto (demais casos em cold start) | Moderado |
| Sem veredito do filtro (ex.: API de Busca) | Indeterminado |
| `REJECTED` ou `EXPIRED` | **não é exibida** |
| Campo `risk`/`risco` explícito na resposta | usa o valor informado |

A justificativa é montada com os dados recebidos (nota de qualidade, desconto real, vendedor, avaliações). Ofertas `dataSourceMode = SANDBOX` recebem o selo "Sandbox" e o aviso de que não são reais. Registros inválidos são descartados individualmente (`rejected`), sem derrubar a vitrine. Se nenhum registro for válido, ou a API estiver fora do ar, o proxy responde 502 e a tela mostra o erro com "Tentar novamente".

## 4. Arquivos
| Arquivo | Responsabilidade |
|---|---|
| `server.mjs` | HTTP, arquivos estáticos, CSP, proxy de leitura com timeout, chave interna e cache |
| `src/adapter.mjs` | Adaptação dos formatos do pipeline para o contrato da vitrine |
| `src/demo.mjs` | Dados fictícios do modo demonstração |
| `public/domain.js` | Validação, descontos, filtros, ordenação, links e mensagens atrativas |
| `public/app.js` | Estado, cards, modal, animações, favoritos e atualização ao vivo |
| `public/style.css` | Identidade visual, skeletons, animações e responsividade |
| `public/index.html` | Estrutura semântica (hero, filtros, vitrine, modal) |
| `tests/*.test.mjs` | Testes de domínio e do adaptador com os formatos reais |

## 5. Interface
- **Identidade:** o verde-lima `#B7FF3C` é a cor protagonista (hero, botões principais, selos de desconto). O roxo `#5A0E5E` é o contraste do verde e entra como elemento: títulos do hero, preços em destaque, mensagens e ícones. Base off-white, coral `#FF7A59` para calor e urgência.
- **Mensagem atrativa por oferta**, derivada só de dados recebidos: "Menor preço dos últimos 90 dias!" (histórico), "Desconto real de X%, confirmado pelo histórico", variações por faixa de desconto, "Use o cupom CÓDIGO", "Últimas N unidades", frete grátis, loja oficial, nota, vendidos, preço no Pix ou parcelamento e imposto de importação estimado (em destaque).
- **Movimento:** skeleton com shimmer durante a carga; cards entrando em cascata; reordenação suave ao filtrar (View Transitions); imagens com fade-in; modal animado (bottom sheet no celular); toasts; contadores animados; contagem regressiva de expiração; aviso "N novas ofertas" quando a API traz novidades (consulta a cada 60 s, pausada com a aba oculta).
- **Acessibilidade:** respeita `prefers-reduced-motion`, foco visível, `/` foca a busca, `Esc` fecha o modal, rótulos ARIA, contraste AA nos textos.

## 6. Testes e verificação
`npm test` roda 22 testes (domínio, mensagens, adaptador com fixtures no formato de `OfertaFiltradaResponse` e `UnifiedOffer`). `npm run build` faz a verificação sintática. Antes do PR, a vitrine também foi exercitada no Chrome (desktop e mobile emulado em 390 px) contra mocks com os formatos reais das duas APIs: carga com skeleton, filtros, busca, favoritos, modal, nova oferta ao vivo, sandbox e API fora do ar, sem erros de console nem violações de CSP. **Ainda não foi testada com os serviços Java rodando de verdade.**

## 7. Próximos passos
- Confirmar com o back-end a regra de risco acima, ou expor um campo de risco explícito.
- Paginação e busca no servidor quando o volume de ofertas crescer (hoje lê uma página de até 100).
- Validar domínios permitidos de `url`/`imageUrl` no back-end e no proxy (hoje só se exige HTTPS).
- Não publicar dados fictícios ou SANDBOX como reais; configurar HTTPS, limites de requisição e monitoramento em produção.
