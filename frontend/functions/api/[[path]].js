// Cloudflare Pages Function: forwards /api/* to the Render backend and caches news responses at
// Cloudflare's edge. Benefits on the free plans:
//  - repeat/other visitors get answers from the edge in milliseconds, even while Render is asleep;
//  - same origin as the site, so no CORS and no extra DNS/TLS handshake to onrender.com.
//
// Setup: Pages project > Settings > Variables and Secrets > add BACKEND_URL
//        (e.g. https://news-backend.onrender.com, no trailing slash).

const EDGE_TTL_SECONDS = 300;   // how long the edge keeps a news response
const BROWSER_TTL_SECONDS = 60; // how long browsers may reuse it
const UPSTREAM_TIMEOUT_MS = 90_000; // a cold Render instance can take a minute to wake

function json(body, status) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });
}

/** True when the upstream news API returned 200 with zero articles for this edition. */
function emptyNewsResponse(buffer) {
  try {
    const root = JSON.parse(new TextDecoder().decode(buffer));
    const articles = root?.articles ?? root?.results; // NewsAPI/GNews use "articles", NewsData uses "results"
    return Array.isArray(articles) && articles.length === 0;
  } catch {
    return false;
  }
}

export async function onRequestGet({ request, env, waitUntil }) {
  if (!env.BACKEND_URL) {
    return json({ error: 'BACKEND_URL is not set on this Cloudflare Pages project.' }, 500);
  }

  const incoming = new URL(request.url);
  const target = new URL(incoming.pathname + incoming.search, env.BACKEND_URL);
  const cacheable = incoming.pathname === '/api/news' && incoming.searchParams.get('refresh') !== 'true';

  // One cache entry per distinct URL (= per distinct set of query parameters)
  const cacheKey = new Request(incoming.origin + incoming.pathname + incoming.search, { method: 'GET' });
  const cache = caches.default;

  if (cacheable) {
    const hit = await cache.match(cacheKey);
    if (hit) {
      const headers = new Headers(hit.headers);
      headers.set('Cache-Control', `public, max-age=${BROWSER_TTL_SECONDS}`);
      headers.set('X-Edge', 'HIT');
      return new Response(hit.body, { status: hit.status, headers });
    }
  }

  let upstream;
  try {
    upstream = await fetch(target.toString(), {
      headers: { Accept: 'application/json' },
      signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS),
    });
  } catch (e) {
    return json({ error: 'The news server did not answer in time. Please try again in a moment.' }, 504);
  }

  const headers = new Headers({
    'Content-Type': upstream.headers.get('Content-Type') || 'application/json',
    'X-Edge': 'MISS',
    'X-Cache': upstream.headers.get('X-Cache') || '',
  });

  // An empty edition must never be cached (edge or browser), otherwise a transient upstream
  // empty response sticks for the whole TTL and the UI keeps saying "No postcards …".
  let body;
  try {
    body = await upstream.arrayBuffer();
  } catch {
    body = new ArrayBuffer(0);
  }
  const isEmpty = emptyNewsResponse(body);

  if (cacheable && upstream.ok && !isEmpty) {
    // copy stored at the edge (long TTL) …
    const stored = new Response(body, {
      status: 200,
      headers: new Headers({
        'Content-Type': headers.get('Content-Type'),
        'Cache-Control': `public, max-age=${EDGE_TTL_SECONDS}`,
      }),
    });
    waitUntil(cache.put(cacheKey, stored));
    // … and the response for this visitor (short browser TTL)
    headers.set('Cache-Control', `public, max-age=${BROWSER_TTL_SECONDS}`);
    return new Response(body, { status: 200, headers });
  }

  // Empty (and non-200) responses are never cached: browsers must re-fetch on the next request.
  headers.set('Cache-Control', 'no-store');
  if (isEmpty) headers.set('X-Empty', 'true');
  return new Response(body, { status: upstream.status, headers });
}
