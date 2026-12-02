import test from 'node:test';
import assert from 'node:assert/strict';
import {resolveUpstreamConfig} from '../src/upstream.mjs';

test('resolveUpstreamConfig prioriza API_URL e API_KEY explicitos', () => {
  const cfg = resolveUpstreamConfig({
    API_URL: 'https://custom.internal/offers',
    FILTER_SERVICE_URL: 'https://filtros.internal',
    API_KEY: 'chave-explicit',
    FILTER_INTERNAL_API_KEY: 'chave-shared',
    UPSTREAM_TIMEOUT_MS: '12000',
  });
  assert.equal(cfg.upstreamUrl, 'https://custom.internal/offers');
  assert.equal(cfg.apiKey, 'chave-explicit');
  assert.equal(cfg.timeoutMs, 12000);
});

test('resolveUpstreamConfig deriva endpoint de ofertas via FILTER_SERVICE_URL e FILTER_INTERNAL_API_KEY', () => {
  const cfg = resolveUpstreamConfig({
    FILTER_SERVICE_URL: 'https://api-filtros.internal',
    FILTER_INTERNAL_API_KEY: 'segredo-interno',
  });
  assert.equal(
    cfg.upstreamUrl,
    'https://api-filtros.internal/api/v1/filter/offers?status=APPROVED&onlyNotExpired=true&onlyInStock=true&size=100'
  );
  assert.equal(cfg.apiKey, 'segredo-interno');
  assert.equal(cfg.timeoutMs, 25000);
});

test('resolveUpstreamConfig cai para modo demonstracao sem URL e aplica piso de timeout', () => {
  const cfg = resolveUpstreamConfig({UPSTREAM_TIMEOUT_MS: '200'});
  assert.equal(cfg.upstreamUrl, undefined);
  assert.equal(cfg.apiKey, '');
  assert.equal(cfg.timeoutMs, 1000);
});
