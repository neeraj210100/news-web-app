import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { fetchNews } from './api.js';
import ArticleCard from './components/ArticleCard.jsx';
import ThemePicker from './components/ThemePicker.jsx';
import VoiceoverBar from './components/VoiceoverBar.jsx';
import { SpeakerIcon, WaveIcon } from './components/icons.jsx';
import {
  CATEGORY_STYLE, SORTED_COUNTRIES, categoryLabel, countryLabel, detectDefaults, languageLabel,
} from './lib/labels.js';
import { OPTIONS } from './lib/options.js';
import { usePrefs } from './lib/prefs.js';
import { readSaved, writeSaved } from './lib/saved.js';
import { DEFAULT_THEME, readableOn } from './lib/themes.js';
import { useVoiceover } from './lib/voiceover.js';

const SLOW_AFTER_MS = 5000;

export default function App() {
  const [prefs, updatePrefs] = usePrefs();
  const [category, setCategory] = useState('general');
  const [articles, setArticles] = useState([]);
  const [showingSaved, setShowingSaved] = useState(false);
  const [loading, setLoading] = useState(true);
  const [slow, setSlow] = useState(false);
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

  // ---- effective country / language: saved choice, else from the browser locale ----
  const defaults = useMemo(() => detectDefaults(), []);
  const country = OPTIONS.countries.includes(prefs.country) ? prefs.country : defaults.country;
  const language = OPTIONS.languages.includes(prefs.language) ? prefs.language : defaults.language;

  const load = useCallback(
    async (refresh = false) => {
      abortRef.current?.abort();
      const ctrl = new AbortController();
      abortRef.current = ctrl;
      setLoading(true);
      setSlow(false);
      setError(null);
      const slowTimer = setTimeout(() => setSlow(true), SLOW_AFTER_MS);
      try {
        const data = await fetchNews({ category, country, language, refresh }, ctrl.signal);
        // An empty upstream result must not wipe the stories we already saved for this edition:
        // keep showing them (the empty result is retried on the next load/Refresh).
        const saved = readSaved(category, country, language);
        if (data.length === 0 && saved && saved.length > 0) {
          setArticles(saved);
          setShowingSaved(true);
        } else {
          setArticles(data);
          setShowingSaved(false);
          writeSaved(category, country, language, data);
        }
      } catch (e) {
        if (e.name === 'AbortError') return;
        setError(e.message);
        // keep showing saved stories (if any) instead of an empty page
      } finally {
        clearTimeout(slowTimer);
        if (abortRef.current === ctrl) {
          setLoading(false);
          setSlow(false);
        }
      }
    },
    [category, country, language]
  );

  // On every edition change: show what we saved last time immediately, then fetch the latest.
  useEffect(() => {
    const saved = readSaved(category, country, language);
    setArticles(saved || []);
    setShowingSaved(Boolean(saved));
    load(false);
    return () => abortRef.current?.abort();
  }, [load, category, country, language]);

  // ---- voiceover: reads the headlines on this page (or a single postcard) aloud ----
  const editionKey = `${category}:${country}:${language}`;
  const vo = useVoiceover({ language, country, articles, editionKey });
  const noArticles = articles.length === 0;
  const canListen = vo.supported && !noArticles;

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
            <select value={country} onChange={(e) => updatePrefs({ country: e.target.value })}>
              {SORTED_COUNTRIES.map((c) => (
                <option key={c} value={c}>{countryLabel(c)}</option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Language</span>
            <select value={language} onChange={(e) => updatePrefs({ language: e.target.value })}>
              {OPTIONS.languages.map((l) => (
                <option key={l} value={l}>{languageLabel(l)}</option>
              ))}
            </select>
          </label>
          <button
            type="button"
            className="btn primary"
            onClick={() => { vo.stop(); load(true); }}
            disabled={loading}
          >
            {loading ? 'Delivering…' : 'Refresh'}
          </button>
          <ThemePicker prefs={{ ...prefs, theme: prefs.theme || DEFAULT_THEME }} onChange={updatePrefs} />
        </div>
      </header>

      <div className="airmail-rule" aria-hidden="true" />

      <div className="subnav">
        <nav className="tabs" aria-label="Categories">
          {OPTIONS.categories.map((c) => (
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

        <button
          type="button"
          className={`btn listen-btn${vo.pageActive ? ' active' : ''}`}
          onClick={vo.togglePage}
          disabled={!canListen}
          aria-pressed={vo.pageActive}
          title={
            !vo.supported
              ? 'Voiceover is not supported in this browser'
              : noArticles
                ? 'No headlines to read yet'
                : 'Hear the headlines on this page read aloud in the selected language'
          }
        >
          {vo.pageActive ? (
            <>
              {vo.paused ? <SpeakerIcon /> : <WaveIcon />}
              <span>{vo.paused ? 'Resume' : 'Stop listening'}</span>
            </>
          ) : (
            <>
              <SpeakerIcon />
              <span>Listen to headlines</span>
            </>
          )}
        </button>
      </div>

      <main>
        {slow && (
          <p className="waking" role="status">
            ✉️ The free server is waking up. The first load can take up to a minute; later ones are instant.
          </p>
        )}
        {showingSaved && loading && !slow && (
          <p className="waking" role="status">Showing your saved stories while we fetch the latest…</p>
        )}

        {error && (
          <div className="notice" role="alert">
            <p className="notice-stamp" aria-hidden="true">Return to sender</p>
            <p><strong>We couldn't deliver the news.</strong> {error}</p>
            <button type="button" className="btn" onClick={() => load(false)}>Try again</button>
          </div>
        )}

        {loading && noArticles && !error && (
          <div className="grid" aria-busy="true" aria-label="Loading news">
            {Array.from({ length: 6 }).map((_, i) => <div key={i} className="card skeleton" />)}
          </div>
        )}

        {!loading && !error && noArticles && (
          <p className="empty">No postcards for this category yet. Try Refresh, or another country.</p>
        )}

        <div className={loading && !noArticles ? 'grid dimmed' : 'grid'}>
          {articles.map((a, i) => (
            <ArticleCard
              key={a.id}
              article={a}
              index={i}
              active={vo.activeId === a.id}
              speakSupported={vo.supported}
              onListen={vo.toggleArticle}
            />
          ))}
        </div>
      </main>

      <footer className="footer">
        Summaries are AI-generated and may contain mistakes. Open the full story for the details.
      </footer>

      <VoiceoverBar vo={vo} language={language} />
    </div>
  );
}
