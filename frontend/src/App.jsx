import { useCallback, useEffect, useRef, useState } from 'react';
import { fetchMeta, fetchNews } from './api.js';
import ArticleCard from './components/ArticleCard.jsx';

const label = (s) => s.charAt(0).toUpperCase() + s.slice(1);

export default function App() {
  const [meta, setMeta] = useState(null);
  const [category, setCategory] = useState('general');
  const [newsProvider, setNewsProvider] = useState('');
  const [aiProvider, setAiProvider] = useState('');
  const [articles, setArticles] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const abortRef = useRef(null);

  // Load categories + providers once. The backend may be asleep on a free host, so retry once.
  useEffect(() => {
    const ctrl = new AbortController();
    fetchMeta(ctrl.signal)
      .catch(() => fetchMeta(ctrl.signal))
      .then(setMeta)
      .catch((e) => e.name !== 'AbortError' && setError(e.message));
    return () => ctrl.abort();
  }, []);

  const load = useCallback(
    async (refresh = false) => {
      abortRef.current?.abort();
      const ctrl = new AbortController();
      abortRef.current = ctrl;
      setLoading(true);
      setError(null);
      try {
        const data = await fetchNews({ category, newsProvider, aiProvider, refresh }, ctrl.signal);
        setArticles(data);
      } catch (e) {
        if (e.name === 'AbortError') return;
        setArticles([]);
        setError(e.message);
      } finally {
        if (abortRef.current === ctrl) setLoading(false);
      }
    },
    [category, newsProvider, aiProvider]
  );

  useEffect(() => {
    load(false);
    return () => abortRef.current?.abort();
  }, [load]);

  const configured = (list) => (list || []).filter((p) => p.configured);

  return (
    <div className="app">
      <header className="header">
        <div>
          <h1>Briefly</h1>
          <p className="tagline">Top headlines, summarised by AI</p>
        </div>
        <div className="controls">
          <label>
            News source
            <select value={newsProvider} onChange={(e) => setNewsProvider(e.target.value)}>
              <option value="">Default{meta ? ` (${meta.defaultNewsProvider})` : ''}</option>
              {configured(meta?.newsProviders).map((p) => (
                <option key={p.id} value={p.id}>{p.id}</option>
              ))}
            </select>
          </label>
          <label>
            AI model
            <select value={aiProvider} onChange={(e) => setAiProvider(e.target.value)}>
              <option value="">Default{meta ? ` (${meta.defaultAiProvider})` : ''}</option>
              {configured(meta?.aiProviders).map((p) => (
                <option key={p.id} value={p.id}>{p.id}</option>
              ))}
            </select>
          </label>
          <button className="refresh" onClick={() => load(true)} disabled={loading}>
            {loading ? 'Loading…' : 'Refresh'}
          </button>
        </div>
      </header>

      <nav className="tabs" aria-label="Categories">
        {(meta?.categories || ['general']).map((c) => (
          <button
            key={c}
            className={c === category ? 'tab active' : 'tab'}
            onClick={() => setCategory(c)}
          >
            {label(c)}
          </button>
        ))}
      </nav>

      <main>
        {error && (
          <div className="error" role="alert">
            <strong>Couldn't load news.</strong> {error}
            <button onClick={() => load(false)}>Try again</button>
          </div>
        )}

        {loading && articles.length === 0 && !error && (
          <div className="grid">
            {Array.from({ length: 6 }).map((_, i) => <div key={i} className="card skeleton" />)}
          </div>
        )}

        {!loading && !error && articles.length === 0 && (
          <p className="empty">No articles for this category yet.</p>
        )}

        <div className={loading ? 'grid dimmed' : 'grid'}>
          {articles.map((a) => <ArticleCard key={a.id} article={a} />)}
        </div>
      </main>
    </div>
  );
}
