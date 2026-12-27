# Briefly — AI-summarised news postcards

React (Vite, Preact-compiled) frontend + Spring Boot backend, built to run entirely on free plans: **Cloudflare Pages** (site + edge cache), **Render free** (API) and **Upstash** (Redis). No database.

```
Browser ─► Cloudflare Pages ─► /api/* Pages Function (edge cache, 5 min) ─► Render free: Spring Boot
                                                                               ├─ memory cache (Caffeine)
                                                                               ├─ Upstash Redis (cache + article store)
                                                                               ├─► News API (NewsAPI / NewsData / GNews)
                                                                               └─► GenAI API (Claude / OpenAI / Gemini)
```

## What it does

1. `GET /api/news?category=technology&country=in&language=hi` returns the latest stories of an *edition* (provider + category + country + language).
2. If that edition's stored articles are older than `CACHE_MINUTES` (30) the news API is called. Only articles without a summary are sent to the AI, **in the chosen language**, in parallel, newest first (max `MAX_SUMMARIES`, each limited to `SUMMARY_TIMEOUT_SECONDS`).
3. A story whose AI call fails or times out keeps a trimmed description (`aiProvider = "fallback"`) and is retried on the next refresh. If the news API is down, stored articles are served.

Stored per article: id, title, summary, source, author, category, country, language, publishedAt, **imageUrl** (media), news/AI provider.

## Why it is fast on free plans

| Problem on the free tier | What the project does |
|---|---|
| Render free spins down when idle and a cold JVM boots slowly | No JPA/Hibernate/JDBC/actuator (far fewer classes); lazy bean init; JVM flags for a small CPU (`SerialGC`, C1 only, class-data sharing); `/healthz` is a one-liner. Optional keep-warm ping (below) |
| Free instances have no persistent disk (H2 would be wiped) | **No database.** Articles live in Upstash Redis (survives spin-downs) with an in-process copy in front |
| First request per edition = news API + many AI calls | AI calls run in parallel with a time budget; slow ones fall back to the plain description instead of blocking |
| Upstash command quota / latency | Memory level answers repeat requests with **zero** Redis commands; a cold miss costs 4 commands |
| Frontend waited for `/api/meta` before the first news request | Country/language lists are static in the bundle, so the news request fires immediately |
| Cold backend = blank page | Last result per edition is saved in the browser and shown instantly; a "server is waking up" note appears after 5 s |
| Other visitors / repeat visits hit Render | Cloudflare Pages Function caches `/api/news` at the edge for 5 min, same-origin (no CORS, no extra handshake) |
| Bundle weight | Preact via `preact/compat` (JS 153 KB → 31 KB, 50 KB → 12 KB gzipped); 2 Latin-only font files instead of 28; typewriter font replaced by the system mono; immutable cache headers for `/assets/*`; first images eager, the rest lazy |

## Caching and storage (Redis + memory)

Every Redis key has a TTL and is built from the **resolved** request parameters, so each distinct value gets its own key (defaults are applied first, values are whitelisted, so no user input reaches a key unchecked):

| Key | Holds | TTL |
|---|---|---|
| `news:v2:resp:{newsProvider}:{aiProvider}:{category}:{country}:{language}:{limit}` | JSON list returned to the client | `CACHE_MINUTES` (30) |
| `news:v2:store:{newsProvider}:{category}:{country}:{language}` | `{fetchedAt, articles[]}`: up to 50 newest articles with metadata, image URL and summaries. This replaces the database | `STORE_HOURS` (24) |

Example: `news:v2:resp:newsapi:anthropic:technology:in:hi:20`.

Request path: memory hit → return (`X-Cache: HIT`); else Redis hit → promote to memory → return; else load the store (memory → Redis), refresh it from the news API if older than `CACHE_MINUTES`, slice to `limit`, cache the response. `refresh=true` skips the response cache and forces a refresh (stored summaries are still reused); it is sent as `Cache-Control: no-store`.

- Empty and degraded (upstream-down) results are never cached.
- Memory copies of responses live at most 5 min, so Redis stays the source of truth.
- **Redis is optional.** On any Redis error the app logs the root cause once, bypasses Redis for 30 s and keeps working from memory. `REDIS_ENABLED=false` runs memory-only. Without Redis, data is lost whenever Render restarts or sleeps, so editions are re-fetched (and re-summarised) after a wake-up.
- The stored articles are a rolling window, not permanent history: they expire after `STORE_HOURS`. If you later need permanent history, add a database again behind `NewsCache`.
- Inspect: `redis-cli -u "$REDIS_URL" --scan --pattern 'news:v2:*'`, then `ttl <key>`.

## API

| Endpoint | Purpose |
|---|---|
| `GET /api/news?category=&country=&language=&refresh=&limit=` | Articles for an edition. All params optional; `newsProvider` / `aiProvider` override the server defaults |
| `GET /api/meta` | Categories, countries, languages, defaults, providers and whether each has a key |
| `GET /healthz` | Liveness (used by Render and keep-warm pings) |

Categories: general, business, technology, science, health, sports, entertainment. Countries and languages are lower-case ISO codes. **The allowed lists exist twice** — `NewsService.java` and `frontend/src/lib/options.js` — keep them in sync.

Provider support differs: NewsAPI filters by country only (language then only affects the summary); GNews and NewsData filter by both. Not every provider covers every country (e.g. NewsAPI has no Spain); an unsupported pick returns a 502 with the provider's message.

## UI

- **Voiceover:** **Listen to headlines** reads the current page's headline titles aloud (intro → each postcard → outro) in the selected language, using the browser's built-in SpeechSynthesis API — no key or server call. Individual postcards still read headline plus summary when you tap their speaker button. The postcard being read is highlighted and scrolled into view, a floating player shows progress with pause/resume/stop, and each postcard also has its own speaker button. Voices are matched by language from the system's installed voices; when none is installed the browser default is used and the player notes it. Switching category, country or language stops playback.
- **Postcard design:** air-mail border, photo with category chip, perforated stamp, postmark, summary on ruled paper. A missing/broken image falls back to a patterned card. Layout is responsive; on desktop the newest postcard is featured and the rest sit in a modern auto-fill grid.
- **Sticky category bar** with pill tabs and the voiceover button.
- **Country and language dropdowns**, defaulted from the browser locale and remembered.
- **Colours button:** six themes plus custom accent and background pickers, with automatic text-contrast. Saved in the browser.

## Run locally

Needs Java 17+, Maven and Node 18+. Redis is optional (`docker compose up -d redis`, or `REDIS_ENABLED=false`).

```bash
# Backend (http://localhost:8080)
cd backend
export NEWSAPI_KEY=...            # https://newsapi.org
export ANTHROPIC_API_KEY=...      # optional; or OPENAI_API_KEY / GEMINI_API_KEY with AI_PROVIDER=openai|gemini
mvn spring-boot:run

# Frontend (http://localhost:5173, /api is proxied to :8080)
cd frontend
npm install && npm run dev
```

`mvn test` runs an end-to-end test with fake providers and a Redis-mocked cache test; no keys or servers needed.

## Configuration (backend env vars)

| Var | Default | Notes |
|---|---|---|
| `NEWS_PROVIDER` | `newsapi` | `newsapi`, `newsdata` or `gnews` |
| `AI_PROVIDER` | `anthropic` | `anthropic`, `openai` or `gemini` |
| `NEWSAPI_KEY`, `NEWSDATA_KEY`, `GNEWS_KEY` | – | News API keys |
| `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY` | – | GenAI keys. Without one, plain descriptions are used |
| `ANTHROPIC_MODEL`, `OPENAI_MODEL`, `GEMINI_MODEL` | see `application.yml` | Check the model name is valid for your account |
| `OPENAI_BASE_URL` | `https://api.openai.com/v1` | Point at Groq, OpenRouter, Ollama, etc. |
| `REDIS_URL` | `redis://localhost:6379` | Upstash needs `rediss://default:<password>@<host>:6379` |
| `REDIS_ENABLED` | `true` | `false` = memory only |
| `REDIS_TIMEOUT`, `REDIS_CONNECT_TIMEOUT` | `1500ms`, `3s` | Raise for a far-away Redis |
| `CACHE_PREFIX` | `news:v2` | Prefix of every key |
| `CACHE_MINUTES` | `30` | Response TTL and how long before the news API is called again |
| `STORE_HOURS` | `24` | How long stored articles are kept |
| `MAX_SUMMARIES` | `8` | AI calls per refresh |
| `SUMMARY_TIMEOUT_SECONDS` | `8` | Slower AI calls are abandoned (fallback summary, retried next time) |
| `DEFAULT_COUNTRY`, `DEFAULT_LANGUAGE` | `us`, `en` | Used when a request names none |
| `CORS_ORIGINS` | `http://localhost:5173` | Only needed when the browser calls the backend directly |

## Adding another news source or AI tool

- **News source:** implement `NewsProvider` (see `GNewsProvider.java`, ~40 lines), annotate `@Component`, add its key to `application.yml`.
- **AI tool:** extend `AbstractAiSummarizer`, implement `complete(system, user)` (see `OpenAiSummarizer.java`), annotate `@Component`.
- Any OpenAI-compatible service needs no code: set `OPENAI_BASE_URL`, `OPENAI_API_KEY`, `OPENAI_MODEL`.

---

# Deployment (all free plans)

Order: Upstash → Render → Cloudflare Pages. Push the repo to GitHub first.

## 1. Redis on Upstash

1. Create a Redis database at upstash.com. **Choose the region closest to your Render region** (every cache call is a network round trip).
2. Copy the **TLS** connection string: `rediss://default:<password>@<name>.upstash.io:6379` (two s's; Upstash accepts TLS only).
3. Test: `redis-cli -u "rediss://default:<password>@<name>.upstash.io:6379" ping` → `PONG`.
4. Check Upstash's current free-tier command and storage limits. A busy site mostly stays within memory/edge caches, but every cold miss costs a few commands.

## 2. Backend on Render (free)

1. **New → Web Service →** your repo. **Runtime:** Docker. **Root Directory:** `backend`. **Instance type:** Free. **Health Check Path:** `/healthz`.
2. **Environment variables:** `NEWSAPI_KEY` (or the key of the provider you choose + `NEWS_PROVIDER`), `ANTHROPIC_API_KEY` (or another AI key + `AI_PROVIDER`), `REDIS_URL`. Leave `PORT` alone.
3. Create it and open `https://<service>.onrender.com/healthz` → `ok`. (`render.yaml` does the same via **New → Blueprint**.)
4. Pick the Render region nearest your users and your Upstash database (Singapore suits India).

Free-plan facts to design around: instances spin down after a period of inactivity, and have no SSH, scaling, one-off jobs or persistent disk. That is why this app keeps nothing on disk.

### Keep it warm (optional)

A free external monitor (UptimeRobot, cron-job.org, …) requesting `https://<service>.onrender.com/healthz` every ~5–10 minutes prevents most spin-downs. Check Render's current free-tier rules first: free web services draw on a monthly instance-hour allowance, and an always-awake service can use nearly all of it, so this suits a single service. Without a pinger the first visit after idle waits for a cold start (the UI explains this); the edge cache and saved stories hide it for most visits.

## 3. Frontend on Cloudflare Pages (free)

1. **Workers & Pages → Create → Pages → Connect to Git →** your repo.
2. **Root directory:** `frontend`. **Build command:** `npm run build`. **Build output directory:** `dist`.
3. **Settings → Variables and Secrets (Production, and Preview if used):** add **`BACKEND_URL`** = `https://<service>.onrender.com` (no trailing slash). This is a *runtime* variable read by the Pages Function in `frontend/functions/api/[[path]].js`; no rebuild is needed when it changes, but redeploy once after adding it.
4. Deploy. The site calls same-origin `/api/...`; the Function forwards to Render and caches `GET /api/news` at the edge for 5 minutes (browsers keep it 1 minute; `refresh=true` is never cached). Responses carry `X-Edge: HIT|MISS` and `X-Cache`.
5. Check Cloudflare's current Pages Functions limits for the free plan.

CLI alternative: `cd frontend && npm run build && npx wrangler pages deploy dist` (set `BACKEND_URL` in the project settings).

**Direct mode (no Function):** set `VITE_API_BASE_URL=https://<service>.onrender.com` at build time and `CORS_ORIGINS=https://<project>.pages.dev` on Render. You lose edge caching and same-origin.

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| First load after idle takes ~a minute | Render cold start. Add the keep-warm pinger; the UI shows a "waking up" note |
| `BACKEND_URL is not set` error in the UI | Add the variable in Pages settings and redeploy |
| 504 "did not answer in time" | Backend still booting; retry. Check the Render logs |
| `Redis unavailable … (cause: …)` in Render logs | `Timeout` → raise `REDIS_CONNECT_TIMEOUT` / pick a closer region; `SSL…`/reset → use `rediss://`; `WRONGPASS` → bad password. The app keeps working without Redis |
| 400 `not configured` | The selected provider has no key env var on Render |
| 502 with a provider message | Rate limit, bad key, or country/language not supported by that provider |
| Summaries look like plain descriptions | AI key missing/invalid, model name wrong, or calls exceeded `SUMMARY_TIMEOUT_SECONDS`. Look for `AI summary failed` in the logs |
| Stories vanish after a restart | Expected without Redis (memory only), or after `STORE_HOURS` |
