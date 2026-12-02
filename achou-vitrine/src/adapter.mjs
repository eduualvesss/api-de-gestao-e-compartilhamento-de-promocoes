// Adaptador das APIs do pipeline de promoções para o contrato da vitrine.
//
// Formatos aceitos (detectados automaticamente, registro a registro):
//  • API de Filtros (Serviço 2): GET /api/v1/filter/offers → Page<OfertaFiltradaResponse>
//    (campos planos: currentPrice, retailer, qualityScore, filterStatus, realDiscountVerified…)
//  • Simulador local da API de Filtros: {totalApproved, offers: UnifiedOffer[]}
//  • API de Busca (Serviço 1): GET /ofertas/busca → AggregatedSearchResponse {offers: UnifiedOffer[]}
//    (campos aninhados: pricing.currentPrice, category.canonicalCategory, timestamps.collectedAt…)
//  • Contrato nativo da vitrine e nomes em português (precoAtual, titulo, loja…).
//
// Cada registro é validado individualmente: inválidos são descartados e contados
// (`rejected`) e ofertas reprovadas/expiradas pelo filtro antifraude nunca são
// exibidas (`blocked`), em vez de derrubar a vitrine inteira.
import {validOffer, risks} from '../public/domain.js';

const has = v => v !== undefined && v !== null && v !== '';
const get = (o, path) => path.split('.').reduce((v, k) => (v == null ? undefined : v[k]), o);
const pick = (o, paths) => { for (const p of paths) { const v = get(o, p); if (has(v)) return v; } };
const plain = s => String(s).normalize('NFD').replace(/\p{Diacritic}/gu, '').trim();
const slug = s => plain(s).toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

function text(v) {
  if (v && typeof v === 'object' && !Array.isArray(v)) v = pick(v, ['nome', 'name', 'titulo', 'title', 'descricao', 'canonicalCategory']);
  return has(v) && typeof v !== 'object' ? String(v).trim() || undefined : undefined;
}
function num(v) { const n = parseMoney(v); return Number.isFinite(n) && n >= 0 ? n : undefined; }
function int(v) { const n = num(v); return n === undefined ? undefined : Math.round(n); }
function bool(v) { if (typeof v === 'boolean') return v; if (v === 'true') return true; if (v === 'false') return false; }

export function parseMoney(v) {
  if (typeof v === 'number') return v;
  if (typeof v !== 'string') return NaN;
  let s = v.replace(/[^\d,.-]/g, '');
  if (s.includes(',')) s = s.replace(/\./g, '').replace(',', '.');        // 1.299,90
  else if (/^\d{1,3}(\.\d{3})+$/.test(s)) s = s.replace(/\./g, '');      // 1.299
  return s ? Number(s) : NaN;
}

// Identificadores de RetailerId do back-end → nome curto exibido na vitrine.
const retailers = {SHOPEE: 'Shopee', ALIEXPRESS: 'AliExpress', MERCADO_LIVRE: 'Mercado Livre', MERCADOLIVRE: 'Mercado Livre', AMAZON: 'Amazon', MAGALU: 'Magalu', MAGAZINE_LUIZA: 'Magalu', KABUM: 'KaBuM!', CASAS_BAHIA: 'Casas Bahia', AMERICANAS: 'Americanas', NETSHOES: 'Netshoes'};
export function storeName(v) {
  const t = text(v);
  if (!t) return undefined;
  return retailers[plain(t).toUpperCase().replace(/[\s-]+/g, '_')] || t;
}

// Categorias canônicas acentuadas: "ELETRONICOS", "eletronicos" e "Eletrônicos" viram a mesma categoria.
const categoryNames = {ELETRONICOS: 'Eletrônicos', ELETRODOMESTICOS: 'Eletrodomésticos', ELETROPORTATEIS: 'Eletroportáteis', INFORMATICA: 'Informática', HARDWARE: 'Informática', IMPORTADOS: 'Importados', CELULARES: 'Celulares', CELULARES_E_SMARTPHONES: 'Celulares e smartphones', SMARTPHONES: 'Smartphones', GAMES: 'Games', CASA: 'Casa', CASA_E_DECORACAO: 'Casa e decoração', MOVEIS: 'Móveis', MODA: 'Moda', CALCADOS: 'Calçados', BELEZA: 'Beleza', BELEZA_E_PERFUMARIA: 'Beleza e perfumaria', SAUDE: 'Saúde', ESPORTES: 'Esportes', ESPORTE_E_LAZER: 'Esporte e lazer', BRINQUEDOS: 'Brinquedos', BEBES: 'Bebês', PET: 'Pet', PET_SHOP: 'Pet shop', LIVROS: 'Livros', AUTOMOTIVO: 'Automotivo', FERRAMENTAS: 'Ferramentas', MERCADO: 'Mercado', SUPERMERCADO: 'Supermercado', AUDIO: 'Áudio', TV_E_VIDEO: 'TV e vídeo', CAMERAS: 'Câmeras', ACESSORIOS: 'Acessórios', OUTROS: 'Outros'};
const genericConnectorCategories = new Set(['GERAL', 'MLB_CATALOGO', 'AMAZON_BR', 'VAREJO_NACIONAL']);
const titleCategoryHints = [
  [/\b(smartphone|celular|iphone|galaxy|redmi|motorola|xiaomi|moto\s?g)\b/, 'Celulares'],
  [/\b(fone|jbl|caixa de som|headset|earbuds|airpods|soundbar|microfone)\b/, 'Áudio'],
  [/\b(smart\s?tv|oled|qled|televisor|tv\s+\d+)\b/, 'TV e vídeo'],
  [/\b(notebook|monitor|ssd|teclado|mouse|placa de video|rtx|ryzen|processador|memoria ram|roteador)\b/, 'Informática'],
  [/\b(console|playstation|ps5|xbox|nintendo|switch|controle)\b/, 'Games'],
  [/\b(air\s?fryer|cafeteira|aspirador|fritadeira|liquidificador|batedeira|robo aspirador)\b/, 'Eletroportáteis'],
];

function inferCategoryFromTitle(title) {
  if (!title) return 'Outros';
  const norm = plain(title).toLowerCase();
  for (const [re, cat] of titleCategoryHints) {
    if (re.test(norm)) return cat;
  }
  return 'Outros';
}

// "CELULARES_E_SMARTPHONES" → "Celulares e smartphones"; códigos internos genéricos viram categoria inferida pelo título.
function prettyCategory(v, title) {
  const t = text(v);
  if (!t) return inferCategoryFromTitle(title);
  const key = plain(t).toUpperCase().replace(/[\s-]+/g, '_');
  if (genericConnectorCategories.has(key)) return inferCategoryFromTitle(title);
  const known = categoryNames[key];
  if (known) return known;
  if (!/^[A-Z0-9_\s-]+$/.test(t)) return t;
  const s = t.replace(/[_-]+/g, ' ').toLowerCase().trim();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

const riskAliases = {LOW: 'BAIXO', BAIXA: 'BAIXO', MEDIUM: 'MODERADO', MEDIO: 'MODERADO', MODERADA: 'MODERADO', HIGH: 'ALTO', ALTA: 'ALTO', UNKNOWN: 'INDETERMINADO', DESCONHECIDO: 'INDETERMINADO'};
export function normalizeRisk(v) {
  if (!has(v)) return 'INDETERMINADO';
  const key = plain(v).toUpperCase().replace(/^RISCO[_\s-]*/, '');
  const risk = riskAliases[key] || key;
  return risks.includes(risk) ? risk : 'INDETERMINADO';
}

function isoDate(v) {
  if (!has(v)) return undefined;
  let t;
  if (Array.isArray(v)) { const [y, mo = 1, d = 1, h = 0, mi = 0, s = 0] = v; t = new Date(y, mo - 1, d, h, mi, s).getTime(); }
  else if (typeof v === 'number') t = v < 1e12 ? v * 1000 : v;
  else t = Date.parse(v);
  return Number.isFinite(t) ? new Date(t).toISOString() : undefined;
}

const fmt = n => n.toLocaleString('pt-BR', {maximumFractionDigits: 1});

/**
 * Risco a partir dos critérios auditáveis do próprio back-end (regra documentada no README):
 *  - APPROVED + desconto real verificado pelo histórico                          → BAIXO
 *  - APPROVED sem histórico, vendedor não oficial e sinais fracos de confiança
 *    (nota de qualidade < 60, < 50 avaliações ou nota < 4,3)                     → ALTO
 *  - APPROVED sem histórico suficiente para verificar (demais casos)             → MODERADO
 *  - sem veredito do filtro na resposta                                          → INDETERMINADO
 * REJECTED/EXPIRED não chegam aqui (são bloqueadas antes).
 */
function deriveRisk(status, x) {
  const facts = [];
  if (x.seller) facts.push(`Vendedor: ${x.seller}${x.officialStore ? ' (loja oficial)' : ''}.`);
  else if (x.officialStore) facts.push('Loja oficial.');
  if (x.rating) facts.push(`Nota ${fmt(x.rating)} de 5${x.reviews ? ` em ${x.reviews.toLocaleString('pt-BR')} avaliações` : ''}.`);
  const score = x.qualityScore !== undefined ? ` (nota de qualidade ${Math.round(x.qualityScore)}/100)` : '';
  if (status === 'APPROVED' && x.discountVerified)
    return {risk: 'BAIXO', reason: [`Aprovada pelo filtro antifraude${score}. Desconto real${x.realDiscount ? ` de ${fmt(x.realDiscount)}%` : ''} confirmado pelo histórico de preços.`, ...facts].join(' ')};
  if (status === 'APPROVED') {
    const lowScore = x.qualityScore !== undefined && x.qualityScore < 60;
    const lowReviews = x.reviews !== undefined && x.reviews < 50;
    const borderlineRating = x.rating !== undefined && x.rating < 4.3;
    if (!x.officialStore && (lowScore || lowReviews || borderlineRating)) {
      const alerts = [];
      if (lowScore) alerts.push('pontuação de qualidade baixa');
      if (lowReviews) alerts.push('poucas avaliações');
      if (borderlineRating) alerts.push('avaliação no limite mínimo');
      return {
        risk: 'ALTO',
        reason: [`Aprovada no limite pelo filtro antifraude${score}, sem histórico de preços e de vendedor não oficial (${alerts.join(', ')}).`, ...facts].join(' '),
      };
    }
    return {risk: 'MODERADO', reason: [`Aprovada pelo filtro antifraude${score}, mas ainda sem histórico suficiente para confirmar o desconto anunciado.`, ...facts].join(' ')};
  }
  return {risk: 'INDETERMINADO', reason: ['Oferta coletada na loja, ainda sem avaliação do filtro antifraude.', ...facts].join(' ')};
}

/** Converte um registro de qualquer formato aceito. Retorna null, ou {blocked:true} para reprovadas/expiradas. */
export function adaptOffer(raw, fetchedAt = new Date().toISOString()) {
  if (!raw || typeof raw !== 'object') return null;
  const status = text(pick(raw, ['filterStatus', 'status', 'statusFiltro']))?.toUpperCase();
  if (status === 'REJECTED' || status === 'EXPIRED') return {blocked: true};

  const sandbox = plain(pick(raw, ['dataSourceMode', 'modoOrigem']) ?? '').toUpperCase() === 'SANDBOX' || raw.sandbox === true;
  const price = parseMoney(pick(raw, ['price', 'pricing.currentPrice', 'currentPrice', 'precoAtual', 'preco_atual', 'precoPromocional', 'preco', 'valor', 'salePrice']));
  const originalRaw = pick(raw, ['originalPrice', 'pricing.originalPrice', 'precoOriginal', 'preco_original', 'precoAntigo', 'precoDe', 'valorOriginal', 'oldPrice', 'listPrice']);
  let title = text(pick(raw, ['title', 'titulo', 'nome', 'name', 'produto', 'product']));
  if (title && sandbox) title = title.replace(/^\[SANDBOX\]\s*/i, '');
  const store = storeName(pick(raw, ['store', 'loja', 'retailer', 'idLoja', 'marketplace', 'site']));
  const externalId = text(pick(raw, ['externalId', 'idExterno']));
  const rawId = pick(raw, ['id', 'internalId', 'codigo', '_id', 'uuid']);
  const couponCode = text(pick(raw, ['couponCode', 'coupon.code', 'codigoCupom', 'cupom']));
  const international = bool(pick(raw, ['international', 'isInternational', 'pricing.isInternational', 'internacional']));

  // Dados extras opcionais: alimentam a mensagem atrativa e os detalhes.
  const x = {
    sandbox: sandbox || undefined,
    seller: text(pick(raw, ['seller.name', 'sellerName', 'vendedorNome', 'vendedor', 'seller'])),
    officialStore: bool(pick(raw, ['seller.isOfficialStore', 'isOfficialStore', 'officialStore', 'lojaOficial'])),
    rating: num(pick(raw, ['rating.averageStars', 'averageStars', 'avaliacaoMedia', 'rating'])),
    reviews: int(pick(raw, ['rating.reviewsCount', 'reviewsCount', 'totalAvaliacoes', 'reviews'])),
    sold: int(pick(raw, ['rating.soldCount', 'soldCount', 'totalVendidos', 'sold'])),
    freeShipping: bool(pick(raw, ['shipping.freeShipping', 'freeShipping', 'freteGratis'])),
    shippingCost: num(pick(raw, ['shipping.minShippingCost', 'minShippingCost', 'custoFreteMinimo', 'shippingCost'])),
    stock: int(pick(raw, ['stock.availableQuantity', 'availableQuantity', 'estoqueDisponivel', 'stock'])),
    pixPrice: num(pick(raw, ['pricing.pixOrCashPrice', 'pixOrCashPrice', 'precoPix', 'pixPrice'])),
    installment: text(pick(raw, ['pricing.installmentText', 'installmentText', 'parcelamento', 'installment'])),
    international,
    importTax: num(pick(raw, ['pricing.estimatedImportTax', 'estimatedImportTax', 'impostoEstimado', 'importTax'])),
    effectiveCost: num(pick(raw, ['effectiveCostBrl', 'custoEfetivoBrl', 'effectiveCost'])),
    couponCode,
    couponValue: num(pick(raw, ['coupon.discountValue', 'couponDiscountValue', 'valorCupom', 'couponValue'])),
    lowestPrice90d: num(pick(raw, ['historicalLowestPrice90d', 'menorPreco90d', 'lowestPrice90d'])),
    medianPrice30d: num(pick(raw, ['historicalMedianPrice30d', 'precoMediana30d', 'medianPrice30d'])),
    realDiscount: num(pick(raw, ['realDiscountPercentage', 'descontoRealCalculado', 'realDiscount'])),
    discountVerified: bool(pick(raw, ['realDiscountVerified', 'descontoRealVerificado', 'discountVerified'])),
    qualityScore: num(pick(raw, ['qualityScore', 'scoreQualidade'])),
  };
  for (const k of Object.keys(x)) if (x[k] === undefined) delete x[k];

  const explicitRisk = pick(raw, ['risk', 'risco', 'nivelRisco', 'nivel_risco', 'riskLevel']);
  const derived = deriveRisk(status, x);
  const heat = Number(pick(raw, ['heat', 'qualityScore', 'scoreQualidade', 'calor', 'temperatura', 'score', 'pontuacao']));
  delete x.qualityScore;

  const explicitOriginal = has(originalRaw) ? parseMoney(originalRaw) : NaN;
  const fallbackOriginal = x.medianPrice30d > price ? x.medianPrice30d : price;
  const originalPrice = Number.isFinite(explicitOriginal) && explicitOriginal > 0 ? explicitOriginal : fallbackOriginal;

  return {
    id: has(rawId) ? String(rawId) : store && (externalId || title) ? slug(store + '-' + (externalId || title)) : undefined,
    title,
    store,
    category: prettyCategory(pick(raw, ['category.canonicalCategory', 'canonicalCategory', 'categoriaCanonica', 'category', 'categoria']), title) || 'Outros',
    type: text(pick(raw, ['type', 'tipo', 'tipoOferta', 'tipo_oferta', 'offerType'])) || (couponCode ? 'Cupom' : international ? 'Internacional' : 'Desconto direto'),
    originalPrice,
    price,
    risk: has(explicitRisk) ? normalizeRisk(explicitRisk) : derived.risk,
    riskReason: text(pick(raw, ['riskReason', 'justificativaRisco', 'justificativa', 'motivoRisco', 'motivo'])) || derived.reason,
    heat: Number.isFinite(heat) ? Math.max(0, Math.min(100, heat)) : 0,
    updatedAt: isoDate(pick(raw, ['updatedAt', 'atualizadoEm', 'evaluatedAt', 'avaliadoEm', 'timestamps.collectedAt', 'collectedAt', 'coletadoEm', 'dataAtualizacao', 'updated_at', 'dataColeta', 'createdAt'])) || fetchedAt,
    expiresAt: isoDate(pick(raw, ['expiresAt', 'timestamps.expiresAt', 'expiraEm', 'validade', 'dataExpiracao', 'expires_at'])) ?? null,
    url: text(pick(raw, ['url', 'urlAffiliate', 'urlAfiliado', 'urlOriginal', 'link', 'linkLoja', 'urlProduto', 'productUrl'])) ?? null,
    imageUrl: text(pick(raw, ['imageUrl', 'urlImagem', 'imagem', 'imagemUrl', 'image', 'thumbnail', 'foto'])) ?? null,
    ...x,
  };
}

const envelopes = ['offers', 'content', 'promocoes', 'ofertas', 'data', 'items', 'results'];
export function extractList(data, depth = 0) {
  if (Array.isArray(data)) return data;
  if (!data || typeof data !== 'object' || depth > 1) return null;
  for (const k of envelopes) { const found = extractList(data[k], depth + 1); if (found) return found; }
  return null;
}

/** Retorna {offers, rejected, blocked} ou null quando a resposta não contém lista alguma. */
export function normalizeOffers(data, fetchedAt = new Date().toISOString()) {
  const list = extractList(data);
  if (!list) return null;
  const seen = new Set(), offers = [];
  let rejected = 0, blocked = 0;
  for (const raw of list) {
    const o = adaptOffer(raw, fetchedAt);
    if (o?.blocked) blocked++;
    else if (o && validOffer(o) && !seen.has(o.id)) { seen.add(o.id); offers.push(o); }
    else rejected++;
  }
  return {offers, rejected, blocked};
}
