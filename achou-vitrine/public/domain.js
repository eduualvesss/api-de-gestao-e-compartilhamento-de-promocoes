export const shops=['Amazon','Shopee','Mercado Livre','Magalu'];
export const categories=['Eletrônicos','Informática','Casa','Games','Moda','Beleza'];
export const risks=['BAIXO','MODERADO','ALTO','INDETERMINADO'];
export const money=v=>new Intl.NumberFormat('pt-BR',{style:'currency',currency:'BRL'}).format(v);
export function discount(o){return o.originalPrice>o.price?Math.round((1-o.price/o.originalPrice)*100):0}
export function safeLink(s){try{const u=new URL(s);return u.protocol==='https:'&&!u.username&&!u.password?u.href:null}catch{return null}}
export function validOffer(o){return o&&typeof o.id==='string'&&typeof o.title==='string'&&typeof o.store==='string'&&typeof o.category==='string'&&typeof o.type==='string'&&Number.isFinite(o.price)&&o.price>0&&Number.isFinite(o.originalPrice)&&o.originalPrice>=o.price&&risks.includes(o.risk)&&typeof o.riskReason==='string'&&Number.isFinite(o.heat)&&typeof o.updatedAt==='string'&&Number.isFinite(Date.parse(o.updatedAt))&&(o.expiresAt==null||Number.isFinite(Date.parse(o.expiresAt)))}
export function filterOffers(items,f={},now=Date.now()){const norm=s=>String(s).normalize('NFD').replace(/\p{Diacritic}/gu,'').toLowerCase();let result=items.filter(o=>validOffer(o)&&(!o.expiresAt||Date.parse(o.expiresAt)>now)&&(!f.q||norm(o.title+' '+o.store+' '+o.category).includes(norm(f.q)))&&(!f.store||o.store===f.store)&&(!f.category||o.category===f.category)&&(!f.type||o.type===f.type)&&(!f.risk||o.risk===f.risk)&&discount(o)>=(Number(f.minDiscount)||0)&&(!f.hot||o.heat>=80)&&(!f.saved||f.saved.includes(o.id)));return result.sort((a,b)=>f.sort==='price'?a.price-b.price:f.sort==='discount'?discount(b)-discount(a):f.sort==='recent'?Date.parse(b.updatedAt)-Date.parse(a.updatedAt):b.heat-a.heat)}

export function safeImage(s){return typeof s==='string'&&/^\/images\/[a-z0-9-]+\.webp$/.test(s)?s:safeLink(s)}
