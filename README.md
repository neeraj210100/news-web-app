# Briefly — AI-summarised news

React (Vite) frontend + Spring Boot backend. The backend fetches the latest headlines per category from a news API, condenses each article to 1–2 sentences with a GenAI API, and stores the article, its media URL and metadata in a database.

```
React (Cloudflare Pages) ──► Spring Boot (Render) ──► News API (NewsAPI / GNews / …)
                                   │                └► GenAI API (Claude / OpenAI / Gemini / …)
                                   └► H2 (local) or Postgres (prod)
```

## How it works

1. `GET /api/news?category=technology` checks when that category was last refreshed.
2. If it is older than `CACHE_MINUTES` (default 30), the news provider is called.
3. Only articles whose URL is not already in the DB are summarised (max `MAX_SUMMARIES` per refresh, newest first, 4 in parallel), then saved.
4. If the AI call fails or no AI key is set, the article is stored with a trimmed description (`aiProvider = "fallback"`) so the feed still works.
5. If the news API is down, stored articles are served.

Stored per article: url, title, description, summary, source, author, category, publishedAt, **imageUrl** (media), which news/AI provider produced it, fetchedAt.

### API

| Endpoint | Purpose |
|---|---|
| `GET /api/meta` | Categories, providers (and whether each has a key), defaults |
| `GET /api/news?category=&newsProvider=&aiProvider=&refresh=&limit=` | Articles for a category. All params optional |
| `GET /actuator/health` | Health check |

Categories: general, business, technology, science, health, sports, entertainment.

## Run locally

Needs Java 17+, Maven and Node 18+.

```bash
# Backend (http://localhost:8080) — set at least one news key; AI key is optional
cd backend
export NEWSAPI_KEY=...            # https://newsapi.org
export ANTHROPIC_API_KEY=...      # or OPENAI_API_KEY / GEMINI_API_KEY with AI_PROVIDER=openai|gemini
mvn spring-boot:run

# Frontend (http://localhost:5173)
cd frontend
cp .env.example .env
npm install && npm run dev
```

Local data is stored in `backend/data/` (H2 file DB). `mvn test` runs an end-to-end test with fake providers (no keys needed).

## Configuration (backend env vars)

| Var | Default | Notes |
|---|---|---|
| `NEWS_PROVIDER` | `newsapi` | `newsapi` or `gnews` |
| `AI_PROVIDER` | `anthropic` | `anthropic`, `openai` or `gemini` |
| `NEWSAPI_KEY`, `GNEWS_KEY` | – | News API keys |
| `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY` | – | GenAI keys |
| `ANTHROPIC_MODEL`, `OPENAI_MODEL`, `GEMINI_MODEL` | see `application.yml` | Change model without code changes. Check the model name is valid for your account |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | Point at Groq, OpenRouter, Ollama, etc. |
| `CORS_ORIGINS` | `http://localhost:5173` | Comma-separated frontend origins, no trailing slash. Wildcards like `https://*.pages.dev` work |
| `CACHE_MINUTES` | `30` | Per-category refresh interval (protects your API quotas) |
| `MAX_SUMMARIES` | `10` | AI calls per refresh |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | H2 file | JDBC URL for Postgres in production |

## Adding another news source or AI tool

- **News source:** create a class implementing `NewsProvider` (see `GNewsProvider.java`, ~40 lines) and annotate it `@Component`. Add its key to `application.yml`. It appears in `/api/meta` and the UI dropdown automatically.
- **AI tool:** extend `AbstractAiSummarizer`, implement `complete(system, user)` (see `OpenAiSummarizer.java`) and annotate `@Component`.
- Any OpenAI-compatible service needs no code: set `OPENAI_BASE_URL`, `OPENAI_API_KEY`, `OPENAI_MODEL`.

---

# Deployment

Deploy the **backend first** (you need its URL for the frontend), then the frontend, then come back and set `CORS_ORIGINS` on the backend. Push this repo to GitHub first.

## 1. Backend on Render

1. Sign in at render.com and connect your GitHub account.
2. **New → Web Service →** select the repo.
3. Settings:
   - **Language / Runtime:** Docker
   - **Root Directory:** `backend` (the Dockerfile lives there; Render builds from it)
   - **Instance type:** Free (or paid, see notes)
   - **Advanced → Health Check Path:** `/actuator/health`
4. **Environment variables** (Advanced → Add): `NEWS_PROVIDER`, `AI_PROVIDER`, `NEWSAPI_KEY`, `ANTHROPIC_API_KEY` (and any other keys). Leave `PORT` alone — Render sets it and the app reads it.
5. **Create Web Service.** The first build takes a few minutes. When it shows *Live*, open `https://<your-service>.onrender.com/actuator/health` — expect `{"status":"UP"}` — then `/api/meta`.

Alternative: **New → Blueprint** uses the included `render.yaml` and prompts for each secret.

### Make storage persistent (recommended)

Without `DB_URL` the app uses a file-based H2 DB inside the container, which is **wiped on every redeploy and restart** on Render's free tier. For real persistence use Postgres:

1. Create a Postgres database on Render (**New → PostgreSQL**) or on Neon/Supabase. Check current free-tier limits first; Render's free Postgres has had an expiry window.
2. Take the connection details and set on the web service:
   - `DB_URL` = `jdbc:postgresql://<host>:5432/<dbname>` (add `?sslmode=require` for external hosts)
   - `DB_USER`, `DB_PASSWORD`
   
   A `postgresql://user:pass@host/db` URL from the dashboard must be split into these three values — Spring needs the `jdbc:` form.
3. Tables are created automatically on first start (`ddl-auto: update`).

### Free-tier notes

- Free web services spin down after ~15 minutes idle; the first request after that can take around a minute while the JVM starts. The frontend retries once, but expect a slow first load. A paid instance avoids this.
- The JVM is capped via `JAVA_TOOL_OPTIONS` in the Dockerfile to fit 512 MB.

## 2. Frontend on Cloudflare Pages

1. In the Cloudflare dashboard go to **Workers & Pages → Create → Pages → Connect to Git** and select the repo.
2. Build settings:
   - **Framework preset:** Vite (or None)
   - **Root directory:** `frontend`
   - **Build command:** `npm run build`
   - **Build output directory:** `dist`
3. **Environment variables** (Production, and Preview if you use previews):
   - `VITE_API_BASE_URL` = `https://<your-service>.onrender.com` (no trailing slash)
   
   Vite inlines this at **build time**, so after changing it you must trigger a new deployment.
4. **Save and Deploy.** You get `https://<project>.pages.dev`.

CLI alternative (no Git): `cd frontend && VITE_API_BASE_URL=https://<service>.onrender.com npm run build && npx wrangler pages deploy dist`.

## 3. Connect them (CORS)

On Render, set `CORS_ORIGINS` to your Pages URL, e.g. `https://briefly.pages.dev` (several allowed, comma-separated; for preview deployments add `https://*.briefly.pages.dev`). Render redeploys automatically. Reload the site — you should see headlines.

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| Browser console: CORS error | `CORS_ORIGINS` missing or has a trailing slash / wrong scheme |
| "Couldn't load news" with 400 `not configured` | The selected provider has no API key env var on Render |
| Empty page, requests go to `localhost:8080` | `VITE_API_BASE_URL` not set at build time; set it and redeploy |
| 502 with provider message | News API rate limit or bad key. NewsAPI's free plan is development-only, and plan terms change, so check them before launching publicly |
| Summaries look like plain descriptions | AI key missing/invalid or model name wrong — check Render logs for `AI summary failed` |
| Articles vanish after redeploy | You are on the H2 file DB; configure Postgres as above |
