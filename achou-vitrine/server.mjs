import http from 'node:http';
import {readFile} from 'node:fs/promises';
import {demoSnapshot} from './src/demo.mjs';
import {normalizeOffers} from './src/adapter.mjs';
import {resolveUpstreamConfig} from './src/upstream.mjs';

const {upstreamUrl: base, apiKey, timeoutMs} = resolveUpstreamConfig(process.env); // X-Internal-Api-Key da API de Filtros (fica só no servidor)
const cacheMs = Math.max(0, Number(process.env.CACHE_MS ?? 20000)); // protege os conectores do polling dos navegadores
const routes = {'/': 'index.html', '/app.js': 'app.js', '/domain.js': 'domain.js', '/style.css': 'style.css'};
const types = {html: 'text/html; charset=utf-8', js: 'text/javascript; charset=utf-8', css: 'text/css; charset=utf-8', svg: 'image/svg+xml', webp: 'image/webp'};
const csp = "default-src 'self'; style-src 'self'; script-src 'self'; img-src 'self' https:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'";

async function fetchUpstream() {
  const fetchedAt = new Date().toISOString();
  try {
    const headers = {Accept: 'application/json'};
    if (apiKey) headers['X-Internal-Api-Key'] = apiKey;
    const response = await fetch(base, {signal: AbortSignal.timeout(timeoutMs), headers});
    if (!response.ok) throw Error('upstream HTTP ' + response.status);
    const result = normalizeOffers(await response.json(), fetchedAt);
    if (!result) throw Error('contrato: nenhuma lista de ofertas na resposta');
    if (result.rejected) console.warn(`Achôu: ${result.rejected} registro(s) ignorado(s) por dados incompletos ou inválidos.`);
    if (!result.offers.length && result.rejected) throw Error('contrato: nenhum registro válido');
    return {status: 200, body: {mode: 'live', fetchedAt, ...result}};
  } catch (error) {
    console.error('Achôu: falha ao consultar API_URL —', error.message);
    return {status: 502, body: {error: 'API indisponível ou contrato incompatível'}};
  }
}

let cache = null, inflight = null;
async function offers() {
  if (!base) return {status: 200, body: {mode: 'demo', fetchedAt: new Date().toISOString(), rejected: 0, blocked: 0, offers: demoSnapshot()}};
  if (cache && Date.now() - cache.at < cacheMs) return cache.value;
  inflight ??= fetchUpstream().then(value => {
    inflight = null;
    cache = value.status === 200 ? {at: Date.now(), value} : null;
    return value;
  });
  return inflight;
}

const server = http.createServer(async (req, res) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('Content-Security-Policy', csp);
  const path = new URL(req.url, 'http://localhost').pathname;
  try {
    if (req.method !== 'GET') { res.writeHead(405); return res.end(); }
    if (path === '/health') {
      res.writeHead(200, {'Content-Type': 'application/json', 'Cache-Control': 'no-store'});
      return res.end(JSON.stringify({status: 'UP', mode: base ? 'live' : 'demo'}));
    }
    if (path === '/api/offers') {
      const {status, body} = await offers();
      res.writeHead(status, {'Content-Type': 'application/json', 'Cache-Control': 'no-store'});
      return res.end(JSON.stringify(body));
    }
    const file = routes[path] || (/^\/images\/[a-z0-9-]+\.(webp|svg)$/.test(path) ? path.slice(1) : null);
    if (!file) { res.writeHead(404); return res.end('Não encontrado'); }
    const body = await readFile(new URL('./public/' + file, import.meta.url));
    res.setHeader('Content-Type', types[file.split('.').pop()]);
    res.end(body);
  } catch (error) {
    res.writeHead(error.code === 'ENOENT' ? 404 : 500);
    res.end(error.code === 'ENOENT' ? 'Não encontrado' : 'Erro interno');
  }
});

server.listen(Number(process.env.PORT || 3000), () => console.log('Achôu: http://localhost:' + (process.env.PORT || 3000) + (base ? ' (API: ' + base + ')' : ' (modo demonstração)')));
