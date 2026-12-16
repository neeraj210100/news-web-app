import { useState } from 'react';

function timeAgo(iso) {
  if (!iso) return '';
  const mins = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60000));
  if (mins < 60) return `${mins}m ago`;
  const hrs = Math.round(mins / 60);
  if (hrs < 24) return `${hrs}h ago`;
  return `${Math.round(hrs / 24)}d ago`;
}

export default function ArticleCard({ article }) {
  const [imgOk, setImgOk] = useState(Boolean(article.imageUrl));
  const { title, summary, url, imageUrl, sourceName, publishedAt, aiProvider } = article;

  return (
    <article className="card">
      {imgOk && (
        <img
          src={imageUrl}
          alt=""
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setImgOk(false)}
        />
      )}
      <div className="card-body">
        <div className="meta">
          <span>{sourceName || 'Unknown source'}</span>
          <span>{timeAgo(publishedAt)}</span>
        </div>
        <h2>{title}</h2>
        {summary && <p className="summary">{summary}</p>}
        <div className="card-foot">
          <a href={url} target="_blank" rel="noopener noreferrer">Read full story →</a>
          {aiProvider && aiProvider !== 'fallback' && <span className="badge">AI · {aiProvider}</span>}
        </div>
      </div>
    </article>
  );
}
