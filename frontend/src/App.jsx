import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { fetchMeta, fetchNews } from './api.js';
import ArticleCard from './components/ArticleCard.jsx';
import ThemePicker from './components/ThemePicker.jsx';
import { CATEGORY_STYLE, categoryLabel, countryLabel, countryName, detectDefaults, languageLabel } from './lib/labels.js';
import { usePrefs } from './lib/prefs.js';
import { DEFAULT_THEME, readableOn } from './lib/themes.js';

const FALLBACK_CATEGORIES = Object.keys(CATEGORY_STYLE);

export default function App() {
  const [prefs, updatePrefs] = usePrefs();
  const [meta, setMeta] = useState(null);
  const [metaError, setMetaError] = useState(null);
  const [category, setCategory] = useState('general');
  const [articles, setArticles] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const abortRef = useRef(null);

  // ---- theme: apply saved theme + custom colours to <html> ----
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.theme = prefs.theme || DEFAULT_THEME;
    const set = (name, value) => (value ? root.style.setProperty(name, value) : root.style.removeProperty(name));
    set('--accent', prefs.accent);
    set('--on-accent', prefs.accent && readableOn(prefs.accent));
    set('--bg', prefs.bg);
    set('--on-bg', prefs.bg && readableOn(prefs.bg));
  }, [prefs.theme, prefs.accent, prefs.bg]);

  // ---- meta (categories, countries, languages). Retries once: free hosts may be asleep. ----
  const loadMeta = useCallback(() => {
    const ctrl = new AbortController();
    setMetaError(null);
    fetchMeta(ctrl.signal)
      .catch((e) => (e.name === 'AbortError' ? Promise.reject(e) : fetchMeta(ctrl.signal)))
      .then(setMeta)
      .catch((e) => e.name !== 'AbortError' && setMetaError(e.message));
    return () => ctrl.abort();
  }, []);

  useEffect(() => loadMeta(), [loadMeta]);

  // ---- effective country / language: saved choice, else from the browser locale ----
  const defaults = useMemo(() => (meta ? detectDefaults(meta) : null), [meta]);
  const country = meta && meta.countries.includes(prefs.country) ? prefs.country : defaults?.country;
  const language = meta && meta.languages.includes(prefs.language) ? prefs.language : defaults?.language;

  const countryOptions = useMemo(
    () => (meta ? [...meta.countries].sort((a, b) => countryName(a).localeCompare(countryName(b))) : []),
    [meta]
  );

  const load = useCallback(
    async (refresh = false) => {
      abortRef.current?.abort();
      const ctrl = new AbortController();
      abortRef.current = ctrl;
      setLoading(true);
      setError(null);
      try {
        setArticles(await fetchNews({ category, country, language, refresh }, ctrl.signal));
      } catch (e) {
        if (e.name === 'AbortError') return;
        setArticles([]);
        setError(e.message);
      } finally {
        if (abortRef.current === ctrl) setLoading(false);
      }
    },
    [category, country, language]
  );

  useEffect(() => {
    if (!country || !language) return undefined; // wait until meta is known
    load(false);
    return () => abortRef.current?.abort();
  }, [load, country, language]);

  const showSkeleton = (loading && articles.length === 0 && !error) || (!meta && !metaError);

  return (
    <div className="app">
      <header className="masthead">
        <div className="brand">
          <p className="eyebrow">Greetings from</p>
          <h1>Briefly</h1>
          <p className="tagline">Postcards from the news, in a few lines each.</p>
        </div>

        <div className="controls">
          <label className="field">
            <span>Country</span>
            <select
              value={country || ''}
              disabled={!meta}
              onChange={(e) => updatePrefs({ country: e.target.value })}
            >
              {!meta && <option value="">Loading…</option>}
              {countryOptions.map((c) => (
                <option key={c} value={c}>{countryLabel(c)}</option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Language</span>
            <select
              value={language || ''}
              disabled={!meta}
              onChange={(e) => updatePrefs({ language: e.target.value })}
            >
              {!meta && <option value="">Loading…</option>}
              {(meta?.languages || []).map((l) => (
                <option key={l} value={l}>{languageLabel(l)}</option>
              ))}
            </select>
          </label>
          <button type="button" className="btn primary" onClick={() => load(false)} disabled={loading || !meta}>
            {loading ? 'Delivering…' : 'Refresh'}
          </button>
          <ThemePicker prefs={{ ...prefs, theme: prefs.theme || DEFAULT_THEME }} onChange={updatePrefs} />
        </div>
      </header>

      <div className="airmail-rule" aria-hidden="true" />

      <nav className="tabs" aria-label="Categories">
        {(meta?.categories || FALLBACK_CATEGORIES).map((c) => (
          <button
            key={c}
            type="button"
            className={c === category ? 'tab active' : 'tab'}
            aria-pressed={c === category}
            onClick={() => setCategory(c)}
          >
            <span aria-hidden="true">{(CATEGORY_STYLE[c] || CATEGORY_STYLE.general).emoji}</span> {categoryLabel(c)}
          </button>
        ))}
      </nav>

      <main>
        {(error || metaError) && (
          <div className="notice" role="alert">
            <p className="notice-stamp" aria-hidden="true">Return to sender</p>
            <p><strong>We couldn't deliver the news.</strong> {error || metaError}</p>
            <button type="button" className="btn" onClick={() => (metaError ? loadMeta() : load(false))}>
              Try again
            </button>
          </div>
        )}

        {showSkeleton && !metaError && (
          <div className="grid" aria-busy="true" aria-label="Loading news">
            {Array.from({ length: 6 }).map((_, i) => <div key={i} className="card skeleton" />)}
          </div>
        )}

        {meta && !loading && !error && articles.length === 0 && (
          <p className="empty">No postcards for this category yet. Try Refresh, or another country.</p>
        )}

        <div className={loading ? 'grid dimmed' : 'grid'}>
          {articles.map((a) => <ArticleCard key={a.id} article={a} />)}
        </div>
      </main>

      <footer className="footer">
        Summaries are AI-generated and may contain mistakes. Open the full story for the details.
      </footer>
    </div>
  );
}
