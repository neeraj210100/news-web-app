import { useState } from 'react';
import { CATEGORY_STYLE } from '../lib/labels.js';

// Scripts where the handwriting font has glyphs; other scripts use a clean system font.
const LATIN = new Set(['en', 'es', 'fr', 'de', 'it', 'pt', 'nl']);

function timeAgo(iso) {
  if (!iso) return '';
  const mins = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60000));
  if (mins < 60) return `${mins}m ago`;
  const hrs = Math.round(mins / 60);
  if (hrs < 24) return `${hrs}h ago`;
  return `${Math.round(hrs / 24)}d ago`;
}

function Postmark({ iso }) {
  const d = iso ? new Date(iso) : new Date();
  const day = d.toLocaleDateString('en', { day: '2-digit', month: 'short' }).toUpperCase();
  return (
    <svg className="postmark" viewBox="0 0 150 70" aria-hidden="true">
      <circle cx="35" cy="35" r="31" fill="none" stroke="currentColor" strokeWidth="2" />
      <circle cx="35" cy="35" r="25" fill="none" stroke="currentColor" strokeWidth="1" />
      <text x="35" y="33" textAnchor="middle" fontSize="11" fill="currentColor">{day}</text>
      <text x="35" y="46" textAnchor="middle" fontSize="11" fill="currentColor">{d.getFullYear()}</text>
      {[16, 28, 40, 52].map((y) => (
        <path key={y} d={`M72 ${y} q9 -7 18 0 t18 0 t18 0 t18 0`} fill="none" stroke="currentColor" strokeWidth="2" />
      ))}
    </svg>
  );
}

export default function ArticleCard({ article, index = 0 }) {
  const [imgOk, setImgOk] = useState(Boolean(article.imageUrl));
  const { title, summary, url, imageUrl, sourceName, publishedAt, aiProvider, category, language } = article;
  const style = CATEGORY_STYLE[category] || CATEGORY_STYLE.general;
  const handwritten = aiProvider !== 'fallback' && LATIN.has(language);

  return (
    <article className="card">
      <div className="card-inner">
        <div className="photo">
          {imgOk ? (
            <img
              src={imageUrl}
              alt=""
              width="600"
              height="400"
              decoding="async"
              // first row loads right away (and the very first image first); the rest wait until scrolled near
              loading={index < 2 ? 'eager' : 'lazy'}
              fetchPriority={index === 0 ? 'high' : undefined}
              referrerPolicy="no-referrer"
              onError={() => setImgOk(false)}
            />
          ) : (
            <div className="photo-fallback" aria-hidden="true">{style.emoji}</div>
          )}
        </div>

        <div className="stamp" aria-hidden="true">
          <span className="stamp-emoji">{style.emoji}</span>
          <span className="stamp-label">{style.stamp}</span>
        </div>
        <Postmark iso={publishedAt} />

        <div className="message">
          <div className="meta">
            <span>From: {sourceName || 'Unknown'}</span>
            <time dateTime={publishedAt || undefined} title={publishedAt ? new Date(publishedAt).toLocaleString() : ''}>
              {timeAgo(publishedAt)}
            </time>
          </div>
          <h2>{title}</h2>
          {summary && (
            <p className={handwritten ? 'summary handwritten' : 'summary'} lang={aiProvider !== 'fallback' ? language : undefined}>
              {summary}
            </p>
          )}
          <div className="card-foot">
            <a href={url} target="_blank" rel="noopener noreferrer">Read the full story →</a>
            {aiProvider && aiProvider !== 'fallback' && <span className="badge">✎ AI summary</span>}
          </div>
        </div>
      </div>
    </article>
  );
}
