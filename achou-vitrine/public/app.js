import {money,discount,filterOffers,safeLink,safeImage,risks,pitch,timeLeft,timeAgo} from './domain.js';

const $=id=>document.getElementById(id);
const NS='http://www.w3.org/2000/svg';
const PAGE=12;
const POLL_MS=60000;
const motion=matchMedia('(prefers-reduced-motion: reduce)');
const calm=()=>motion.matches;

const state={items:[],category:'',hot:false,savedOnly:false,limit:PAGE,mode:'demo',loaded:false,fresh:new Set(),pending:null,snapshot:''};
const cache=new Map();      // id -> {sig, el}: reaproveita cards para não piscar nem recarregar imagens
const vtNames=new Map();    // id -> view-transition-name estável
let saved=new Set();
try{const value=JSON.parse(localStorage.getItem('achou:saved')||'[]');if(Array.isArray(value))saved=new Set(value.filter(x=>typeof x==='string'))}catch{}

const riskLabels={BAIXO:'Baixo risco',MODERADO:'Risco moderado',ALTO:'Alto risco',INDETERMINADO:'Risco indeterminado'};
const drawings={headphones:'<path d="M9 29v-5a15 15 0 0 1 30 0v5"/><rect x="7" y="25" width="9" height="15" rx="4"/><rect x="32" y="25" width="9" height="15" rx="4"/>',watch:'<rect x="15" y="13" width="18" height="22" rx="5"/><path d="M19 13V4h10v9M19 35v9h10v-9M24 18v7l4 3"/>',keyboard:'<rect x="3" y="13" width="42" height="23" rx="4"/><path d="M8 20h32M8 26h32M13 31h22"/>',coffee:'<path d="M11 9h26v33H11zM16 15h16M18 25h12v9H18zM24 19v5"/>',gamepad:'<path d="M12 14h24c7 0 12 18 7 22-4 4-9-6-13-6H18c-4 0-9 10-13 6-5-4 0-22 7-22zM10 23h12M16 17v12M33 20h1M39 25h1"/>',shoe:'<path d="M5 28l13-2 6-15 8 13 11 6v9H5zM5 34h38M22 22l7 4M19 26l7 4"/>',bottle:'<rect x="14" y="15" width="20" height="27" rx="5"/><path d="M19 15V6h10v9M18 25h12M18 30h12"/>',monitor:'<rect x="4" y="7" width="40" height="28" rx="3"/><path d="M24 35v7M14 42h20"/>',tag:'<path d="M6 9h19l17 17-17 16L6 25z"/><circle cx="15" cy="18" r="3"/>'};
const categoryDrawing={'Eletrônicos':'headphones','Informática':'keyboard','Casa':'coffee','Games':'gamepad','Moda':'shoe','Beleza':'bottle'};
const icons={
  heart:'<path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"/>',
  arrow:'<path d="M7 17 17 7M9 7h8v8"/>',
  bolt:'<path d="M13 3 5 14h6l-1 7 8-11h-6z"/>',
  ticket:'<path d="M3 9V6h18v3a3 3 0 0 0 0 6v3H3v-3a3 3 0 0 0 0-6z"/><path d="M14 6v2M14 11v2M14 16v2"/>',
  flame:'<path d="M12 21c-4 0-7-2.7-7-6.5 0-3.4 2.5-5.3 3.5-8.5 1.6 1.4 2.4 3 2.5 4.5C12.5 9 13.5 6.5 13 3c3.5 2.3 6 6.3 6 11 0 4-3 7-7 7z"/>',
  shield:'<path d="M12 3 5 6v6c0 4.4 3 7.7 7 9 4-1.3 7-4.6 7-9V6z"/>',
  clock:'<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  alert:'<path d="M12 4 2.8 20h18.4z"/><path d="M12 10v4M12 17h.01"/>',
  refresh:'<path d="M20 11a8 8 0 1 0-2.3 5.7M20 5v6h-6"/>',
  sparkle:'<path d="M12 3c.6 4.6 3.4 7.4 8 8-4.6.6-7.4 3.4-8 8-.6-4.6-3.4-7.4-8-8 4.6-.6 7.4-3.4 8-8z"/>',
  close:'<path d="M6 6l12 12M18 6 6 18"/>',
  update:'<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  store:'<path d="M4 9h16l-1.5-4h-13zM5 9v10h14V9M10 19v-5h4v5"/>',
  search:'<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
  truck:'<path d="M3 7h11v9H3zM14 10h4l3 3v3h-7"/><circle cx="7" cy="17.5" r="1.8"/><circle cx="17" cy="17.5" r="1.8"/>',
  star:'<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"/>',
  seal:'<path d="M12 3l2.2 1.6 2.7-.1.8 2.6 2.2 1.6-.9 2.6.9 2.6-2.2 1.6-.8 2.6-2.7-.1L12 21l-2.2-1.6-2.7.1-.8-2.6-2.2-1.6.9-2.6-.9-2.6 2.2-1.6.8-2.6 2.7.1z"/><path d="m9 12 2 2 4-4"/>',
  bag:'<path d="M5 8h14l-1 12H6zM9 8V6a3 3 0 0 1 6 0v2"/>',
  globe:'<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.5 2.6 3.5 5.4 3.5 8.5s-1 5.9-3.5 8.5c-2.5-2.6-3.5-5.4-3.5-8.5s1-5.9 3.5-8.5z"/>',
  box:'<path d="M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8"/>',
  copy:'<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a1 1 0 0 1 1-1h10"/>',
  check:'<path d="m5 12 5 5 9-10"/>',
  chart:'<path d="M4 19h16M6 15l4-4 3 3 5-6"/>',
  wallet:'<path d="M4 7h15v12H4zM4 7l11-3v3M15 13h4"/>'
};

/* ── Utilidades de DOM ───────────────────────────────────────────────────── */
function el(tag,cls,text){const e=document.createElement(tag);if(cls)e.className=cls;if(text!==undefined)e.textContent=text;return e}
function icon(name,cls='ico'){const s=document.createElementNS(NS,'svg');s.setAttribute('viewBox','0 0 24 24');s.setAttribute('class',cls);s.setAttribute('aria-hidden','true');s.innerHTML=icons[name];return s}
function drawing(o){const s=document.createElementNS(NS,'svg');s.setAttribute('viewBox','0 0 48 48');s.setAttribute('class','fallback');s.setAttribute('aria-hidden','true');s.innerHTML=drawings[o.icon]||drawings[categoryDrawing[o.category]]||drawings.tag;return s}
function tint(s){let h=0;for(const c of String(s))h=(h*31+c.codePointAt(0))>>>0;return 'tint-'+(h%6)}
function replay(node,cls){if(calm()||!node)return;node.classList.remove(cls);void node.offsetWidth;node.classList.add(cls)}
function vtName(id){if(!vtNames.has(id))vtNames.set(id,'offer-'+(vtNames.size+1));return vtNames.get(id)}
function plural(n,one,many){return n+' '+(n===1?one:many)}

/* ── Blocos visuais de uma oferta ────────────────────────────────────────── */
function media(o,cls){
  const box=el('div',cls+' '+tint(o.category));
  box.append(drawing(o));
  const src=safeImage(o.imageUrl);
  if(src){
    box.classList.add('is-loading');
    // Fotos locais já vêm enquadradas (quadradas, fundo creme): preenchem a área.
    // Imagens externas (geralmente fundo branco) ficam inteiras e se fundem ao fundo do card.
    const img=el('img',src.startsWith('/images/')?'cover':'');img.alt=o.title;img.loading='lazy';img.decoding='async';
    img.addEventListener('load',()=>{box.classList.remove('is-loading');box.classList.add('has-img')},{once:true});
    img.addEventListener('error',()=>{img.remove();box.classList.remove('is-loading')},{once:true});
    img.src=src;box.append(img);
  }
  return box;
}
function badges(o){
  const wrap=el('div','badges');const d=discount(o);
  if(d>0)wrap.append(el('span','badge badge-off','−'+d+'%'));
  if(state.fresh.has(o.id)){const b=el('span','badge badge-new');b.append(icon('sparkle'),el('span','','Novo'));wrap.append(b)}
  if(o.sandbox){const b=el('span','badge badge-sandbox','Sandbox');b.title='Dado de homologação: não é uma oferta real';wrap.append(b)}
  return wrap;
}
function perks(list){const row=el('div','perks');for(const k of list){const s=el('span','perk perk-'+k.icon+(k.tone?' '+k.tone:''));s.append(icon(k.icon),el('span','',k.text));row.append(s)}return row}
function heartButton(o,wide=false){
  const b=el('button','heart'+(wide?' heart-wide':''));b.type='button';b.dataset.id=o.id;b.dataset.title=o.title;
  b.append(icon('heart'));if(wide)b.append(el('span','heart-text'));
  paintHeart(b);
  b.addEventListener('click',e=>{e.stopPropagation();toggleSave(o)});
  return b;
}
function paintHeart(b){const on=saved.has(b.dataset.id);b.setAttribute('aria-pressed',String(on));b.setAttribute('aria-label',(on?'Remover dos salvos: ':'Salvar: ')+b.dataset.title);const t=b.querySelector('.heart-text');if(t)t.textContent=on?'Salvo':'Salvar'}
function countdown(o){const left=timeLeft(o.expiresAt);if(!left)return null;const c=el('span','countdown');c.dataset.expires=o.expiresAt;c.append(icon('clock'),el('span','',left));return c}
function pricing(o,p){
  const box=el('div','pricing');
  if(discount(o)>0)box.append(el('span','old',money(o.originalPrice)));
  box.append(el('strong','price',money(o.price)));
  if(p.savings)box.append(el('span','save',p.savings));
  if(p.priceNote)box.append(el('span','price-note',p.priceNote));
  return box;
}
function kicker(k){const p=el('p','kicker kicker-'+k.icon);p.append(icon(k.icon),el('span','',k.text));return p}
function riskPill(o){const s=el('span','risk risk-'+o.risk);s.title=o.riskReason;s.append(icon('shield'),el('span','',riskLabels[o.risk]));return s}
function heatMeter(o){
  const h=Math.round(Math.max(0,Math.min(100,o.heat)));
  const box=el('div','heat'+(h>=80?' is-hot':''));box.setAttribute('role','img');box.setAttribute('aria-label',`Calor da oferta: ${h} de 100`);
  const track=el('span','heat-track');const fill=el('span','heat-fill');fill.style.setProperty('--v',h+'%');track.append(fill);
  box.append(icon('flame'),track,el('b','',String(h)));
  return box;
}

function buildCard(o){
  const p=pitch(o);
  const card=el('article','offer');card.dataset.id=o.id;card.style.viewTransitionName=vtName(o.id);
  const visual=media(o,'visual');
  visual.append(badges(o),heartButton(o));
  if(o.heat>=80){const hot=el('span','hot');hot.append(icon('flame'),el('span','','Quente'));visual.append(hot)}
  const cd=countdown(o);if(cd)visual.append(cd);

  const body=el('div','offerbody');
  const meta=el('div','meta');meta.append(el('span','avatar',o.store.trim().charAt(0).toUpperCase()),el('span','store-name',o.store),el('span','sep','•'),el('span','type',o.type));
  const title=el('h3','title',o.title);
  body.append(meta,title,el('p','pitch',p.headline),pricing(o,p));
  if(p.kicker)body.append(kicker(p.kicker));
  if(p.perks.length)body.append(perks(p.perks.slice(0,3)));
  const signals=el('div','signals');signals.append(riskPill(o));if(o.heat>0)signals.append(heatMeter(o));
  const cta=el('button','btn btn-lime btn-block');cta.type='button';cta.append(el('span','','Ver detalhes'),icon('arrow'));
  cta.addEventListener('click',e=>{e.stopPropagation();openDetail(o)});
  body.append(signals,cta);
  card.append(visual,body);
  card.addEventListener('click',e=>{if(!e.target.closest('button'))openDetail(o)});
  return card;
}
function cardFor(o){
  const sig=JSON.stringify(o)+(state.fresh.has(o.id)?'*':'');
  let c=cache.get(o.id);
  if(!c||c.sig!==sig){c={sig,el:buildCard(o)};cache.set(o.id,c)}
  const heart=c.el.querySelector('.heart');if(heart)paintHeart(heart);
  return c.el;
}

/* ── Detalhes (modal) ────────────────────────────────────────────────────── */
const dialog=$('detail');let lastFocus=null;
function openDetail(o){
  const p=pitch(o);
  const visual=media(o,'visual detail-visual');visual.append(badges(o));
  const cd=countdown(o);if(cd)visual.append(cd);

  const info=el('div','detail-info');
  const meta=el('div','meta');meta.append(el('span','avatar',o.store.trim().charAt(0).toUpperCase()),el('span','store-name',o.store),el('span','sep','•'),el('span','type',o.type),el('span','sep','•'),el('span','type',o.category));
  const h=el('h2','',o.title);h.id='detailTitle';
  info.append(meta,h,el('p','pitch pitch-lg',p.headline),el('p','tagline',p.tagline));
  const priceBox=el('div','price-box');priceBox.append(pricing(o,p));
  if(o.couponCode)priceBox.append(couponRow(o));
  else if(p.kicker)priceBox.append(kicker(p.kicker));
  if(p.perks.length)priceBox.append(perks(p.perks));
  info.append(priceBox);

  const riskCard=el('div','risk-card risk-card-'+o.risk);
  const rh=el('div','risk-card-head');rh.append(riskPill(o));if(o.heat>0)rh.append(heatMeter(o));
  riskCard.append(rh,el('p','risk-reason',o.riskReason));
  if(p.caution){const c=el('p','caution');c.append(icon('alert'),el('span','',p.caution));riskCard.append(c)}
  info.append(riskCard);

  const facts=el('ul','facts');
  const fact=(name,txt)=>{const li=el('li');li.append(icon(name),el('span','',txt));facts.append(li)};
  const num=n=>n.toLocaleString('pt-BR',{maximumFractionDigits:1});
  if(o.sandbox)fact('alert','Dado de homologação (sandbox): não é uma oferta real.');
  fact('update','Atualizada '+timeAgo(o.updatedAt)+' · '+new Date(o.updatedAt).toLocaleString('pt-BR',{dateStyle:'short',timeStyle:'short'}));
  if(o.expiresAt)fact('clock',timeLeft(o.expiresAt)||'Oferta encerrada');
  fact('store',o.seller?`Vendedor: ${o.seller}${o.officialStore?' (loja oficial)':''}`:`Compra feita direto na ${o.store}`);
  if(o.rating)fact('star',`Nota ${num(o.rating)} de 5`+(o.reviews?` · ${o.reviews.toLocaleString('pt-BR')} avaliações`:'')+(o.sold?` · ${o.sold.toLocaleString('pt-BR')} vendidos`:''));
  if(o.freeShipping)fact('truck','Frete grátis');else if(o.shippingCost>0)fact('truck','Frete a partir de '+money(o.shippingCost));
  if(o.stock>0)fact('box',`${o.stock} unidade${o.stock>1?'s':''} em estoque`);
  if(o.pixPrice>0&&o.installment)fact('wallet',o.installment);
  if(o.medianPrice30d||o.lowestPrice90d)fact('chart',[o.medianPrice30d&&'Mediana em 30 dias: '+money(o.medianPrice30d),o.lowestPrice90d&&'Menor preço em 90 dias: '+money(o.lowestPrice90d)].filter(Boolean).join(' · '));
  if(o.international)fact('globe','Compra internacional'+(o.importTax>0?`: + ${money(o.importTax)} de imposto estimado`:'')+(o.effectiveCost?` · custo estimado ${money(o.effectiveCost)}`:''));
  info.append(facts);

  const actions=el('div','detail-actions');
  const link=safeLink(o.url);
  if(state.mode==='live'&&link){const a=el('a','btn btn-lime btn-lg');a.href=link;a.target='_blank';a.rel='noopener noreferrer';a.append(el('span','','Ir para a '+o.store),icon('arrow'));actions.append(a)}
  else actions.append(el('p','unavailable',state.mode==='demo'?'Modo demonstração: link de compra indisponível.':'Link de compra indisponível para esta oferta.'));
  actions.append(heartButton(o,true));
  info.append(actions);

  $('detailBody').replaceChildren(visual,info);
  lastFocus=document.activeElement;
  dialog.classList.remove('closing');
  dialog.showModal();
  dialog.scrollTop=0;
}
function couponRow(o){
  const row=el('div','coupon');
  row.append(el('span','coupon-label','Cupom'),el('code','coupon-code',o.couponCode));
  const b=el('button','copy-btn');b.type='button';b.append(icon('copy'),el('span','','Copiar'));
  b.addEventListener('click',async()=>{
    try{await navigator.clipboard.writeText(o.couponCode);b.replaceChildren(icon('check'),el('span','','Copiado'));replay(b,'pop');toast('Cupom '+o.couponCode+' copiado','ticket')}
    catch{toast('Não foi possível copiar. Selecione o código manualmente.','alert')}
  });
  row.append(b);return row;
}
function closeDetail(){
  if(!dialog.open||dialog.classList.contains('closing'))return;
  const done=()=>{dialog.classList.remove('closing');dialog.close();if(lastFocus&&lastFocus.isConnected)lastFocus.focus({preventScroll:true})};
  if(calm())return done();
  dialog.classList.add('closing');
  const timer=setTimeout(finish,400);
  function finish(e){if(e&&e.target!==dialog)return;clearTimeout(timer);dialog.removeEventListener('animationend',finish);done()}
  dialog.addEventListener('animationend',finish);
}
dialog.addEventListener('cancel',e=>{e.preventDefault();closeDetail()});
dialog.addEventListener('click',e=>{if(e.target===dialog)closeDetail()});
$('close').addEventListener('click',closeDetail);

/* ── Salvos e feedback ───────────────────────────────────────────────────── */
function persist(){try{localStorage.setItem('achou:saved',JSON.stringify([...saved]))}catch{}$('count').textContent=saved.size;$('saved').classList.toggle('has-items',saved.size>0)}
function toggleSave(o){
  const on=!saved.has(o.id);on?saved.add(o.id):saved.delete(o.id);
  persist();replay($('count'),'bump');
  for(const b of document.querySelectorAll('.heart'))if(b.dataset.id===o.id){paintHeart(b);if(on)replay(b,'pop')}
  toast(on?'Salvo nos seus achados':'Removido dos salvos',on?'heart':'close');
  if(state.savedOnly)render({transition:true});
}
let toastTimer;
function toast(message,name='sparkle'){
  const t=$('toast');t.replaceChildren(icon(name),el('span','',message));
  t.classList.remove('show');void t.offsetWidth;t.classList.add('show');
  clearTimeout(toastTimer);toastTimer=setTimeout(()=>t.classList.remove('show'),2400);
}

/* ── Filtros ─────────────────────────────────────────────────────────────── */
function currentFilters(){return {q:$('q').value.trim(),store:$('store').value,category:state.category,type:$('type').value,risk:$('risk').value,minDiscount:Number($('discount').value),sort:$('sort').value,hot:state.hot,saved:state.savedOnly?[...saved]:null}}
function options(id,values,all){
  const select=$(id),current=select.value;
  select.replaceChildren(new Option(all,''),...values.map(v=>new Option(riskLabels[v]||v,v)));
  select.value=values.includes(current)?current:'';
}
function setHot(v){state.hot=v;$('hot').setAttribute('aria-pressed',String(v))}
function setSavedOnly(v){state.savedOnly=v;$('saved').setAttribute('aria-pressed',String(v))}
function paintRange(){const r=$('discount');r.style.setProperty('--p',(r.value/r.max*100)+'%');$('discountValue').textContent=r.value+'%'}
function update(opts){state.limit=PAGE;render(opts)}
function reset(){
  state.category='';setHot(false);setSavedOnly(false);
  for(const id of ['q','store','type','risk'])$(id).value='';
  $('discount').value=0;$('sort').value='heat';paintRange();
  categories();update({transition:true});
}
function activeFilters(f){
  const pills=[];
  const add=(label,clear)=>pills.push([label,clear]);
  if(f.q)add(`“${f.q}”`,()=>{$('q').value=''});
  if(f.category)add(f.category,()=>{state.category='';categories()});
  if(f.store)add(f.store,()=>{$('store').value=''});
  if(f.type)add(f.type,()=>{$('type').value=''});
  if(f.risk)add(riskLabels[f.risk],()=>{$('risk').value=''});
  if(f.minDiscount>0)add(`≥ ${f.minDiscount}% off`,()=>{$('discount').value=0;paintRange()});
  if(state.savedOnly)add('Salvos',()=>setSavedOnly(false));
  $('active').replaceChildren(...pills.map(([label,clear])=>{
    const b=el('button','pill');b.type='button';b.setAttribute('aria-label','Remover filtro '+label);
    b.append(el('span','',label),icon('close'));
    b.addEventListener('click',()=>{clear();update({transition:true})});
    return b;
  }));
  const n=pills.length+(state.hot?1:0);
  $('filtersToggle').querySelector('span').textContent=n?`Filtros (${n})`:'Mostrar';
}

/* ── Renderização da vitrine ─────────────────────────────────────────────── */
function render({transition=false}={}){
  if(!state.loaded)return;
  const f=currentFilters();
  const list=filterOffers(state.items,f);
  const visible=list.slice(0,state.limit);
  $('total').textContent=list.length?`${plural(list.length,'oferta encontrada','ofertas encontradas')}`:'Nenhuma oferta encontrada';
  $('heading').textContent=state.savedOnly?'Seus achados salvos':state.category||'Ofertas selecionadas';
  const rest=list.length-state.limit;
  $('more').hidden=rest<=0;$('more').textContent=`Mostrar mais (${rest} restante${rest===1?'':'s'})`;
  activeFilters(f);

  const grid=$('cards');
  const before=new Set([...grid.children].map(n=>n.dataset.id).filter(Boolean));
  const nodes=visible.map(cardFor);
  const apply=()=>{grid.replaceChildren(...nodes);if(!list.length)grid.append(emptyState());grid.setAttribute('aria-busy','false');tick(true)};
  if(transition&&before.size&&!calm()&&document.startViewTransition){document.startViewTransition(apply);return}
  apply();
  let k=0;for(const n of nodes)if(!before.has(n.dataset.id))animateIn(n,k++);
  const empty=grid.querySelector('.empty');if(empty)animateIn(empty,0);
}
function animateIn(node,i){
  if(calm())return;
  node.style.setProperty('--d',Math.min(i,10)*55+'ms');
  replay(node,'enter');
  node.addEventListener('animationend',function done(e){if(e.target!==node)return;node.classList.remove('enter');node.removeEventListener('animationend',done)});
}
function emptyState(){
  const box=el('div','empty');
  const mark=el('img','empty-mark');mark.src='/images/mark.svg';mark.alt='';
  const nothingSaved=state.savedOnly&&!saved.size;
  box.append(mark,el('h3','',nothingSaved?'Você ainda não salvou nenhum achado':'Nada por aqui… ainda'),el('p','',nothingSaved?'Toque no coração de uma oferta para guardá-la aqui.':'Tente remover alguns filtros ou buscar por outro termo.'));
  const b=el('button','btn btn-lime');b.type='button';b.textContent=nothingSaved?'Ver todas as ofertas':'Limpar filtros';b.addEventListener('click',reset);
  box.append(b);
  return box;
}
function errorState(){
  const box=el('div','empty error');
  const ic=el('span','error-ico');ic.append(icon('alert'));
  box.append(ic,el('h3','','Não foi possível carregar as ofertas'),el('p','','A fonte de promoções não respondeu. Verifique a conexão e tente de novo.'));
  const b=el('button','btn btn-lime');b.type='button';b.append(icon('refresh'),el('span','','Tentar novamente'));b.addEventListener('click',load);
  box.append(b);
  return box;
}
function skeletons(n=6){
  return Array.from({length:n},()=>{
    const c=el('div','offer sk-card');c.setAttribute('aria-hidden','true');
    const body=el('div','sk-body');
    for(const w of ['w-40','w-90','w-60','w-50 tall'])body.append(el('span','sk sk-line '+w));
    body.append(el('span','sk sk-btn'));c.append(el('div','sk sk-media'),body);return c;
  });
}

function categories(){
  const counts=new Map();
  for(const o of filterOffers(state.items,{}))counts.set(o.category,(counts.get(o.category)||0)+1);
  const total=[...counts.values()].reduce((a,b)=>a+b,0);
  const values=[['',total],...[...counts].sort((a,b)=>b[1]-a[1]||a[0].localeCompare(b[0]))];
  $('categories').replaceChildren(...values.map(([v,n],i)=>{
    const b=el('button','chip');b.type='button';b.setAttribute('aria-pressed',String(v===state.category));
    b.append(el('span','',v||'Todas'),el('span','chip-count',String(n)));
    b.addEventListener('click',()=>{state.category=state.category===v?'':v;categories();update({transition:true});b.scrollIntoView({behavior:calm()?'auto':'smooth',block:'nearest',inline:'center'})});
    if(!chipsShown){b.classList.add('chip-in');b.style.setProperty('--d',i*45+'ms')}
    return b;
  }));
  chipsShown=true;
}
let chipsShown=false;

function countUp(node,to,suffix=''){
  if(calm()){node.textContent=to+suffix;return}
  const start=performance.now(),dur=1100;
  const step=t=>{const k=Math.min(1,(t-start)/dur),e=1-Math.pow(1-k,4);node.textContent=Math.round(to*e)+suffix;if(k<1)requestAnimationFrame(step)};
  requestAnimationFrame(step);
}
function stats(animate){
  const live=filterOffers(state.items,{});
  const values=[['statTotal',live.length,''],['statMax',live.reduce((m,o)=>Math.max(m,discount(o)),0),'%'],['statStores',new Set(live.map(o=>o.store)).size,'']];
  for(const [id,v,s] of values){const n=$(id);animate?countUp(n,v,s):n.textContent=v+s}
}
function setStatus(kind,text){const s=$('mode');s.className='status '+kind;s.replaceChildren(el('span','dot'),el('span','',text))}

/* ── Dados: carga inicial, atualização ao vivo e contagem regressiva ─────── */
async function fetchOffers(){
  const res=await fetch('/api/offers',{headers:{Accept:'application/json'},cache:'no-store',signal:AbortSignal.timeout(12000)});
  if(!res.ok)throw Error('HTTP '+res.status);
  const data=await res.json();
  if(!Array.isArray(data.offers))throw Error('formato');
  return data;
}
function apply(data,{quiet=false}={}){
  const first=!state.loaded;
  state.items=data.offers;state.mode=data.mode;state.snapshot=JSON.stringify(data.offers);state.loaded=true;
  const hour=new Date(data.fetchedAt||Date.now()).toLocaleTimeString('pt-BR',{hour:'2-digit',minute:'2-digit'});
  if(data.mode==='demo')setStatus('demo','Modo demonstração · preços e riscos fictícios; imagens ilustrativas geradas por IA. Nenhuma compra disponível.');
  else{
    const sandbox=data.offers.filter(o=>o.sandbox).length;
    setStatus(sandbox?'live sandbox':'live',[`Ao vivo · ${plural(data.offers.length,'oferta coletada','ofertas coletadas')} · atualizado às ${hour}`,
      sandbox&&`${sandbox} de homologação (sandbox), não reais`,
      data.blocked&&`${plural(data.blocked,'reprovada','reprovadas')} pelo filtro antifraude não ${data.blocked===1?'exibida':'exibidas'}`,
      data.rejected&&`${plural(data.rejected,'registro ignorado','registros ignorados')} por dados incompletos`,
      'confirme preços e condições na loja.'].filter(Boolean).join(' · '));
  }
  options('store',[...new Set(state.items.map(o=>o.store))].sort(),'Todas');
  options('type',[...new Set(state.items.map(o=>o.type))].sort(),'Todos');
  categories();stats(first);
  render({transition:quiet});
}
async function load(){
  $('cards').setAttribute('aria-busy','true');
  if(!state.loaded){
    $('cards').replaceChildren(...skeletons());
    $('categories').replaceChildren(...[90,120,120,120,120].map(w=>{const s=el('span','sk sk-chip');s.style.width=w+'px';return s}));
  }
  setStatus('loading','Buscando as ofertas coletadas…');
  try{apply(await fetchOffers())}
  catch{
    setStatus('error','Não foi possível carregar as ofertas.');
    $('cards').replaceChildren(errorState());$('cards').setAttribute('aria-busy','false');
    $('categories').replaceChildren();
    $('total').textContent='';
    for(const id of ['statTotal','statMax','statStores'])$(id).textContent='—';
  }
}
async function poll(){
  if(document.hidden||!state.loaded||state.pending)return;
  try{
    const data=await fetchOffers();
    if(JSON.stringify(data.offers)===state.snapshot)return;
    const known=new Set(state.items.map(o=>o.id));
    const added=data.offers.filter(o=>!known.has(o.id)).map(o=>o.id);
    if(added.length){state.pending={data,added};const f=$('fresh');f.replaceChildren(icon('sparkle'),el('span','',`${plural(added.length,'nova oferta','novas ofertas')} · ver agora`));f.hidden=false}
    else apply(data,{quiet:true});
  }catch{}
}
$('fresh').addEventListener('click',()=>{
  if(!state.pending)return;
  const {data,added}=state.pending;state.pending=null;$('fresh').hidden=true;
  state.fresh=new Set(added);apply(data);
  $('vitrine').scrollIntoView({behavior:calm()?'auto':'smooth'});
  toast(plural(added.length,'oferta nova adicionada','ofertas novas adicionadas'),'sparkle');
});
function tick(fromRender=false){
  let expired=false;
  for(const c of document.querySelectorAll('[data-expires]')){
    const left=timeLeft(c.dataset.expires);
    if(!left){c.lastElementChild.textContent='Oferta encerrada';c.removeAttribute('data-expires');c.classList.add('ended');expired=true;continue}
    c.lastElementChild.textContent=left;
    c.classList.toggle('urgent',Date.parse(c.dataset.expires)-Date.now()<3600000);
  }
  if(expired&&!fromRender){categories();stats(false);render({transition:true})}
}

/* ── Eventos ─────────────────────────────────────────────────────────────── */
let searchTimer,rangeTimer;
$('q').addEventListener('input',()=>{clearTimeout(searchTimer);searchTimer=setTimeout(()=>update(),160)});
$('q').addEventListener('keydown',e=>{if(e.key==='Escape'&&$('q').value){$('q').value='';update()}});
for(const id of ['store','type','risk','sort'])$(id).addEventListener('change',()=>update({transition:true}));
$('discount').addEventListener('input',()=>{paintRange();clearTimeout(rangeTimer);rangeTimer=setTimeout(()=>update(),120)});
$('clear').addEventListener('click',reset);
$('hot').addEventListener('click',()=>{setHot(!state.hot);update({transition:true})});
$('heroHot').addEventListener('click',()=>{setHot(true);update({transition:false});$('vitrine').scrollIntoView({behavior:calm()?'auto':'smooth'})});
$('saved').addEventListener('click',()=>{setSavedOnly(!state.savedOnly);update({transition:true});if($('vitrine').getBoundingClientRect().top>innerHeight*.6)$('vitrine').scrollIntoView({behavior:calm()?'auto':'smooth'})});
$('more').addEventListener('click',()=>{state.limit+=PAGE;render()});
$('filtersToggle').addEventListener('click',()=>{const open=$('filters').classList.toggle('open');$('filtersToggle').setAttribute('aria-expanded',String(open))});
$('backTop').addEventListener('click',()=>scrollTo({top:0,behavior:calm()?'auto':'smooth'}));
document.addEventListener('keydown',e=>{
  if(e.key!=='/'||e.ctrlKey||e.metaKey||e.altKey||dialog.open)return;
  if(e.target.closest('input,select,textarea,[contenteditable]'))return;
  e.preventDefault();$('q').focus();
});
let ticking=false;
addEventListener('scroll',()=>{
  if(ticking)return;ticking=true;
  requestAnimationFrame(()=>{ticking=false;$('siteHeader').classList.toggle('scrolled',scrollY>8);$('backTop').classList.toggle('show',scrollY>900)});
},{passive:true});
document.addEventListener('visibilitychange',()=>{if(!document.hidden)poll()});
setInterval(poll,POLL_MS);
setInterval(()=>tick(),30000);

persist();paintRange();
options('risk',risks,'Todos');options('store',[],'Todas');options('type',[],'Todos');
load();
