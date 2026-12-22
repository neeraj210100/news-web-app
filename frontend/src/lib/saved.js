// Last result per edition, kept in localStorage so returning visitors see stories instantly while
// the (possibly cold) free backend wakes up. Purely a convenience: every failure is ignored.
const PREFIX = 'briefly.saved.v1:';
const MAX_AGE_MS = 24 * 3600 * 1000;

export function readSaved(category, country, language) {
  try {
    const v = JSON.parse(localStorage.getItem(`${PREFIX}${category}:${country}:${language}`));
    if (v && Array.isArray(v.articles) && Date.now() - v.savedAt < MAX_AGE_MS) return v.articles;
  } catch {
    /* ignore */
  }
  return null;
}

export function writeSaved(category, country, language, articles) {
  try {
    localStorage.setItem(
      `${PREFIX}${category}:${country}:${language}`,
      JSON.stringify({ savedAt: Date.now(), articles: articles.slice(0, 20) })
    );
  } catch {
    /* storage full or unavailable */
  }
}
