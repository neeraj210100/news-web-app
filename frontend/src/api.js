// Default: same-origin "/api". In production a Cloudflare Pages Function (functions/api/[[path]].js)
// forwards it to the backend and caches responses at the edge; in dev Vite proxies it to :8080.
// Set VITE_API_BASE_URL only if you want the browser to call the backend directly (needs CORS).
const BASE = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');

async function get(path, params = {}, signal) {
  const qs = new URLSearchParams(
    Object.entries(params).filter(([, v]) => v !== undefined && v !== '' && v !== null)
  ).toString();
  const res = await fetch(`${BASE}${path}${qs ? `?${qs}` : ''}`, { signal });
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    try {
      const body = await res.json();
      if (body.error) msg = body.error;
    } catch {
      /* non-JSON error body */
    }
    throw new Error(msg);
  }
  return res.json();
}

export const fetchNews = ({ category, country, language, refresh }, signal) =>
  get('/api/news', { category, country, language, refresh: refresh ? 'true' : undefined }, signal);
