import test from 'node:test';
import assert from 'node:assert/strict';
import {normalizeOffers, parseMoney, normalizeRisk, extractList, storeName} from '../src/adapter.mjs';
import {pitch, timeLeft, timeAgo, savings, validOffer} from '../public/domain.js';
import {demo} from '../src/demo.mjs';

// ── Fixtures no formato real do repositório api-de-gestao-e-compartilhamento-de-promocoes ──
// API de Filtros (Serviço 2): GET /api/v1/filter/offers → Page<OfertaFiltradaResponse>
const filtrada = {
  id: '7b1f0c3e-1111-4c11-8d2e-112233445566', retailer: 'MERCADO_LIVRE', externalId: 'MLB123', connectorSource: 'MERCADO_LIVRE_API', dataSourceMode: 'REAL',
  title: 'Air Fryer Philco 4L', urlOriginal: 'https://produto.mercadolivre.com.br/MLB123', urlAffiliate: 'https://mercadolivre.com/sec/abc', imageUrl: 'https://http2.mlstatic.com/a.webp',
  canonicalCategory: 'ELETRODOMESTICOS', currency: 'BRL', currentPrice: 329.9, originalPrice: 599.9, pixOrCashPrice: 313.4, discountPercentage: 45.0, effectiveCostBrl: 329.9,
  realDiscountPercentage: 31.2, realDiscountVerified: true, historicalMedianPrice30d: 479.9, historicalLowestPrice90d: 349.9,
  isInternational: false, estimatedImportTax: 0, freeShipping: true, minShippingCost: 0, averageStars: 4.7, reviewsCount: 1234, soldCount: 5000,
  sellerName: 'Philco Oficial', isOfficialStore: true, availableQuantity: 12, inStock: true, qualityScore: 91.5, filterStatus: 'APPROVED', publicationStatus: 'PENDING', rejectionReasons: [],
  collectedAt: '2026-11-30T14:00:00Z', evaluatedAt: '2026-11-30T14:00:05Z', expiresAt: '2026-11-30T20:00:00Z', updatedAt: '2026-11-30T14:00:05Z',
};
const page = {content: [
  filtrada,
  {...filtrada, id: 'b2', externalId: 'MLB124', filterStatus: 'REJECTED', qualityScore: 20, rejectionReasons: ['FAKE_DISCOUNT']},
  {...filtrada, id: 'b3', externalId: 'MLB125', filterStatus: 'EXPIRED'},
  {...filtrada, id: 'b4', externalId: 'MLB126', realDiscountVerified: false, realDiscountPercentage: null, historicalLowestPrice90d: null},
], page: {size: 20, number: 0, totalElements: 4, totalPages: 1}};

// API de Busca (Serviço 1): GET /ofertas/busca → AggregatedSearchResponse {offers: UnifiedOffer[]}
const unified = {
  internalId: '0192d8f4-7a10-7b2c', retailer: 'SHOPEE', connectorSource: 'SHOPEE_OPEN_API', dataSourceMode: 'SANDBOX', externalId: '2481920391',
  title: '[SANDBOX] Smartphone Samsung Galaxy S24 256GB 5G Preto', urlOriginal: 'https://shopee.com.br/product/1001/2481920391', urlAffiliate: 'https://s.shopee.com.br/sandboxS24', imageUrl: 'https://cf.shopee.com.br/file/sandbox-s24.jpg',
  pricing: {currency: 'BRL', currentPrice: 3499.0, originalPrice: 4665.33, discountPercentage: 25, isInternational: false, estimatedImportTax: 0, installmentText: '12x de R$ 291,58'},
  coupon: {code: 'S24OFF', discountValue: 100, discountType: 'FIXED'},
  category: {externalCategoryId: '100013', canonicalCategory: 'Celulares'},
  rating: {averageStars: 4.9, soldCount: 1240}, seller: {externalSellerId: '1001', name: 'Samsung Loja Oficial', isOfficialStore: true},
  shipping: {freeShipping: true}, stock: {inStock: true, availableQuantity: 3},
  timestamps: {collectedAt: '2026-11-30T14:00:00Z', expiresAt: '2026-11-30T20:00:00Z'},
};
const busca = {correlationId: 'c1', executedAt: '2026-11-30T14:00:00Z', sandboxDataIncluded: true, totalReturned: 1, storeStatuses: [{retailer: 'SHOPEE', status: 'UP_SANDBOX'}], offers: [unified]};

test('API de Filtros: Page<OfertaFiltradaResponse> vira ofertas da vitrine', () => {
  const {offers, rejected, blocked} = normalizeOffers(page);
  assert.equal(rejected, 0);
  assert.equal(blocked, 2, 'REJECTED e EXPIRED nunca são exibidas');
  assert.equal(offers.length, 2);
  const [o] = offers;
  assert.ok(validOffer(o));
  assert.equal(o.store, 'Mercado Livre');
  assert.equal(o.category, 'Eletrodomésticos', 'categoria canônica acentuada');
  assert.equal(o.price, 329.9);
  assert.equal(o.originalPrice, 599.9);
  assert.equal(o.heat, 91.5, 'qualityScore alimenta o calor');
  assert.equal(o.url, 'https://mercadolivre.com/sec/abc', 'link de afiliado tem prioridade');
  assert.equal(o.updatedAt, '2026-11-30T14:00:05.000Z');
  assert.equal(o.expiresAt, '2026-11-30T20:00:00.000Z');
  assert.equal(o.seller, 'Philco Oficial');
  assert.equal(o.officialStore, true);
  assert.equal(o.freeShipping, true);
  assert.equal(o.rating, 4.7);
  assert.equal(o.pixPrice, 313.4);
  assert.equal(o.lowestPrice90d, 349.9);
});

test('risco vem dos critérios do filtro antifraude', () => {
  const [verificada, semHistorico] = normalizeOffers(page).offers;
  assert.equal(verificada.risk, 'BAIXO');
  assert.match(verificada.riskReason, /Aprovada pelo filtro antifraude \(nota de qualidade 92\/100\)/);
  assert.match(verificada.riskReason, /31,2%/);
  assert.equal(semHistorico.risk, 'MODERADO');
  assert.match(semHistorico.riskReason, /sem histórico suficiente/);
});

test('API de Busca: UnifiedOffer aninhado e dados SANDBOX sinalizados', () => {
  const {offers, rejected} = normalizeOffers(busca);
  assert.equal(rejected, 0);
  const [o] = offers;
  assert.ok(validOffer(o));
  assert.equal(o.title, 'Smartphone Samsung Galaxy S24 256GB 5G Preto');
  assert.equal(o.sandbox, true);
  assert.equal(o.store, 'Shopee');
  assert.equal(o.category, 'Celulares');
  assert.equal(o.price, 3499);
  assert.equal(o.type, 'Cupom');
  assert.equal(o.couponCode, 'S24OFF');
  assert.equal(o.risk, 'INDETERMINADO', 'sem veredito do filtro não há como afirmar risco');
  assert.equal(o.heat, 0);
  assert.equal(o.stock, 3);
  assert.equal(o.installment, '12x de R$ 291,58');
  assert.equal(o.updatedAt, '2026-11-30T14:00:00.000Z');
});

test('simulador local da API de Filtros ({totalApproved, offers})', () => {
  const {offers} = normalizeOffers({totalApproved: 1, offers: [{...unified, dataSourceMode: 'REAL', title: 'Fone JBL Tune 520BT'}]});
  assert.equal(offers.length, 1);
  assert.equal(offers[0].sandbox, undefined);
  assert.equal(offers[0].title, 'Fone JBL Tune 520BT');
});

test('nomes em português e registros inválidos', () => {
  const row = {codigo: 42, titulo: 'Air Fryer 4L', loja: {nome: 'Magalu'}, categoria: 'Casa', tipoOferta: 'Cupom', precoOriginal: 'R$ 1.299,90', precoAtual: '899,90', risco: 'médio', justificativa: 'Vendedor novo', calor: 120, atualizadoEm: [2026, 11, 30, 15, 0, 0]};
  const {offers, rejected} = normalizeOffers({promocoes: [row, row, {titulo: 'Sem preço', loja: 'X'}, {...row, codigo: 43, precoAtual: 2000}]});
  assert.equal(offers.length, 1);
  assert.equal(rejected, 3, 'duplicado, sem preço e preço maior que o original');
  assert.equal(offers[0].risk, 'MODERADO');
  assert.equal(offers[0].heat, 100);
  assert.equal(offers[0].originalPrice, 1299.9);
});

test('resposta sem lista retorna null (502 no servidor)', () => {
  assert.equal(normalizeOffers({status: 'ok'}), null);
  assert.equal(extractList({data: {content: [1]}}).length, 1);
});

test('preços, lojas e riscos em formatos variados', () => {
  assert.equal(parseMoney('R$ 1.299,90'), 1299.9);
  assert.equal(parseMoney('1.299'), 1299);
  assert.equal(parseMoney('59.9'), 59.9);
  assert.ok(Number.isNaN(parseMoney('grátis')));
  assert.equal(storeName('CASAS_BAHIA'), 'Casas Bahia');
  assert.equal(storeName('Loja X'), 'Loja X');
  assert.equal(normalizeRisk('LOW'), 'BAIXO');
  assert.equal(normalizeRisk('Risco Alto'), 'ALTO');
  assert.equal(normalizeRisk(undefined), 'INDETERMINADO');
  assert.equal(normalizeRisk('???'), 'INDETERMINADO');
});

test('o formato nativo da vitrine (demo) passa intacto pelo adaptador', () => {
  const {offers, rejected} = normalizeOffers({offers: demo});
  assert.equal(rejected, 0);
  assert.equal(offers.length, demo.length);
  for (const [i, o] of offers.entries()) {
    const {icon, ...expected} = demo[i];
    for (const [k, v] of Object.entries(expected)) assert.deepEqual(o[k], v, `${demo[i].id}.${k}`);
  }
});

test('mensagem atrativa: desconto, histórico, cupom e benefícios reais', () => {
  for (const o of demo) {
    const p = pitch(o);
    assert.ok(p.headline.length > 0);
    assert.deepEqual(pitch(o), p, 'estável entre renderizações');
  }
  const big = pitch({...demo[0], originalPrice: 200, price: 80});
  assert.match(big.headline, /60%/);
  assert.equal(big.savings, `Economize ${new Intl.NumberFormat('pt-BR', {style: 'currency', currency: 'BRL'}).format(120)}`);
  assert.equal(pitch({...demo[0], type: 'Oferta relâmpago'}).kicker.icon, 'bolt');
  assert.equal(pitch({...demo[0], risk: 'BAIXO'}).caution, '');
  assert.ok(pitch({...demo[0], risk: 'ALTO'}).caution.length > 0);
  assert.equal(savings({originalPrice: 10, price: 10}), 0);

  const [filtro] = normalizeOffers(page).offers;
  assert.equal(pitch(filtro).headline, 'Menor preço dos últimos 90 dias!');
  assert.match(pitch(filtro).priceNote, /no Pix/);
  const [buscaOffer] = normalizeOffers(busca).offers;
  const p = pitch(buscaOffer);
  assert.equal(p.kicker.text, 'Use o cupom S24OFF');
  assert.deepEqual(p.perks.map(k => k.icon), ['truck', 'seal', 'star', 'bag']);
  assert.equal(p.priceNote, '12x de R$ 291,58');
  const intl = pitch({...demo[0], international: true, importTax: 27.5});
  assert.equal(intl.perks[0].tone, 'warn', 'imposto de importação aparece primeiro');
  assert.equal(pitch({...demo[0], discountVerified: true, realDiscount: 31.2}).headline, 'Desconto real de 31%, confirmado pelo histórico');
});

test('contagem regressiva e tempo relativo', () => {
  const now = Date.parse('2026-11-30T12:00:00Z');
  assert.equal(timeLeft('2026-11-30T12:30:00Z', now), 'Termina em 30 min');
  assert.equal(timeLeft('2026-11-30T14:05:00Z', now), 'Termina em 2h 05min');
  assert.equal(timeLeft('2026-12-02T12:00:00Z', now), 'Termina em 2 dias');
  assert.equal(timeLeft('2026-11-30T11:00:00Z', now), '');
  assert.equal(timeLeft(null, now), '');
  assert.equal(timeAgo('2026-11-30T11:55:00Z', now), 'há 5 min');
  assert.equal(timeAgo('2026-11-30T09:00:00Z', now), 'há 3h');
});

test('categorias genéricas dos conectores, originalPrice 0 e installmentText na API de Filtros', () => {
  const {offers} = normalizeOffers({
    content: [
      {...filtrada, id: 'c1', canonicalCategory: 'MLB_CATALOGO', title: 'Smartphone Xiaomi Redmi Note 13', installmentText: '10x de R$ 32,99 sem juros', originalPrice: 0, historicalMedianPrice30d: 450},
      {...filtrada, id: 'c2', canonicalCategory: 'AMAZON_BR', title: 'SSD NVMe Kingston 1TB'},
      {...filtrada, id: 'c3', canonicalCategory: 'VAREJO_NACIONAL', title: 'Console PlayStation 5 Slim'},
      {...filtrada, id: 'c4', canonicalCategory: 'HARDWARE', title: 'Placa de vídeo RTX 4060'},
    ],
  });
  assert.equal(offers.length, 4);
  assert.equal(offers[0].category, 'Celulares');
  assert.equal(offers[0].originalPrice, 450);
  assert.equal(offers[0].installment, '10x de R$ 32,99 sem juros');
  assert.equal(offers[1].category, 'Informática');
  assert.equal(offers[2].category, 'Games');
  assert.equal(offers[3].category, 'Informática');
});

test('risco ALTO quando APPROVED sem histórico, vendedor não oficial e sinais fracos', () => {
  const {offers} = normalizeOffers({
    content: [
      {
        ...filtrada,
        id: 'hr1',
        externalId: 'HR-1',
        isOfficialStore: false,
        sellerName: 'Loja Terceira',
        realDiscountVerified: false,
        realDiscountPercentage: null,
        historicalLowestPrice90d: null,
        qualityScore: 50.4,
        reviewsCount: 12,
        averageStars: 4.2,
      },
      {
        ...filtrada,
        id: 'mod1',
        externalId: 'MOD-1',
        isOfficialStore: false,
        sellerName: 'Indicado Confiável',
        realDiscountVerified: false,
        realDiscountPercentage: null,
        historicalLowestPrice90d: null,
        qualityScore: 79,
        reviewsCount: 410,
        averageStars: 4.7,
      },
    ],
  });
  assert.equal(offers.length, 2);
  assert.equal(offers[0].risk, 'ALTO');
  assert.match(offers[0].riskReason, /pontuação de qualidade baixa/);
  assert.match(offers[0].riskReason, /poucas avaliações/);
  assert.match(offers[0].riskReason, /avaliação no limite mínimo/);
  assert.equal(offers[1].risk, 'MODERADO');
});
