const DEFAULT_FILTER_QUERY = '/api/v1/filter/offers?status=APPROVED&onlyNotExpired=true&onlyInStock=true&size=100';

/** Resolve a URL e credenciais da API upstream a partir de API_URL ou do service binding FILTER_SERVICE_URL. */
export function resolveUpstreamConfig(env = process.env) {
  const explicitUrl = env.API_URL?.trim();
  const bindingBase = env.FILTER_SERVICE_URL?.trim();
  let upstreamUrl;
  if (explicitUrl) {
    upstreamUrl = explicitUrl;
  } else if (bindingBase) {
    upstreamUrl = new URL(DEFAULT_FILTER_QUERY, bindingBase).href;
  }
  const timeoutParsed = Number(env.UPSTREAM_TIMEOUT_MS ?? 25000);
  const timeoutMs = Number.isFinite(timeoutParsed) ? Math.max(1000, timeoutParsed) : 25000;
  return {
    upstreamUrl,
    apiKey: env.API_KEY?.trim() || env.FILTER_INTERNAL_API_KEY?.trim() || '',
    timeoutMs,
  };
}
