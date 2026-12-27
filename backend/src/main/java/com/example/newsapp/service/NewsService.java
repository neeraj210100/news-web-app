package com.example.newsapp.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.model.EditionStore;
import com.example.newsapp.provider.AiSummarizer;
import com.example.newsapp.provider.NewsProvider;
import com.example.newsapp.provider.ProviderException;
import com.example.newsapp.provider.RawArticle;

/**
 * No database: articles live in an {@link EditionStore} per edition (provider + category + country
 * + language), kept in Redis and in process memory by {@link NewsCache}.
 */
@Service
public class NewsService {

    private static final Logger log = LoggerFactory.getLogger(NewsService.class);

    private static final String FALLBACK = "fallback";

    public static final Set<String> CATEGORIES = new LinkedHashSet<>(
            List.of("general", "business", "technology", "science", "health", "sports", "entertainment"));

    /** Editions offered in the UI (mirrored in frontend/src/lib/options.js). Not every news provider supports every country. */
    public static final Set<String> COUNTRIES = new LinkedHashSet<>(
            List.of("us", "gb", "in", "au", "ca", "ie", "sg", "nz", "za", "de", "fr", "it", "es", "nl",
                    "se", "no", "ch", "pt", "jp", "br", "mx", "ae"));

    /** Summary languages offered in the UI (mirrored in frontend/src/lib/options.js). */
    public static final Set<String> LANGUAGES = new LinkedHashSet<>(
            List.of("en", "hi", "ta", "te", "ml", "mr", "es", "fr", "de", "it", "pt", "nl", "ru", "ja", "zh", "ar"));

    public record ProviderInfo(String id, boolean configured) {}

    public record Meta(List<String> categories, List<String> countries, List<String> languages,
                       String defaultCountry, String defaultLanguage,
                       List<ProviderInfo> newsProviders, List<ProviderInfo> aiProviders,
                       String defaultNewsProvider, String defaultAiProvider) {}

    private static final Comparator<RawArticle> RAW_NEWEST_FIRST =
            Comparator.comparing(RawArticle::publishedAt, Comparator.nullsLast(Comparator.reverseOrder()));
    private static final Comparator<ArticleDto> DTO_NEWEST_FIRST =
            Comparator.comparing(ArticleDto::publishedAt, Comparator.nullsLast(Comparator.reverseOrder()));

    private final Map<String, NewsProvider> newsProviders;
    private final Map<String, AiSummarizer> aiProviders;
    private final ExecutorService executor;
    private final NewsCache cache;
    private final String defaultNews;
    private final String defaultAi;
    private final String defaultCountry;
    private final String defaultLanguage;
    private final Duration freshFor;
    private final int maxSummaries;
    private final Duration summaryTimeout;
    private final int storeMax;
    private final int fetchSize;

    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public NewsService(List<NewsProvider> newsProviders,
                       List<AiSummarizer> aiProviders,
                       ExecutorService summaryExecutor,
                       NewsCache cache,
                       @Value("${app.news.default-provider}") String defaultNews,
                       @Value("${app.ai.default-provider}") String defaultAi,
                       @Value("${app.default-country}") String defaultCountry,
                       @Value("${app.default-language}") String defaultLanguage,
                       @Value("${app.cache-minutes}") long cacheMinutes,
                       @Value("${app.max-summaries-per-refresh}") int maxSummaries,
                       @Value("${app.summary-timeout-seconds}") long summaryTimeoutSeconds,
                       @Value("${app.store-max-articles}") int storeMax,
                       @Value("${app.fetch-size}") int fetchSize) {
        this.newsProviders = newsProviders.stream().collect(Collectors.toMap(NewsProvider::id, Function.identity()));
        this.aiProviders = aiProviders.stream().collect(Collectors.toMap(AiSummarizer::id, Function.identity()));
        this.executor = summaryExecutor;
        this.cache = cache;
        this.defaultNews = defaultNews;
        this.defaultAi = defaultAi;
        this.defaultCountry = defaultCountry.toLowerCase();
        this.defaultLanguage = defaultLanguage.toLowerCase();
        this.freshFor = Duration.ofMinutes(cacheMinutes);
        this.maxSummaries = maxSummaries;
        this.summaryTimeout = Duration.ofSeconds(summaryTimeoutSeconds);
        this.storeMax = storeMax;
        this.fetchSize = fetchSize;
    }

    public Meta meta() {
        return new Meta(List.copyOf(CATEGORIES), List.copyOf(COUNTRIES), List.copyOf(LANGUAGES),
                defaultCountry, defaultLanguage,
                newsProviders.values().stream().map(p -> new ProviderInfo(p.id(), p.isConfigured())).sorted(byId()).toList(),
                aiProviders.values().stream().map(p -> new ProviderInfo(p.id(), p.isConfigured())).sorted(byId()).toList(),
                defaultNews, defaultAi);
    }

    private static Comparator<ProviderInfo> byId() {
        return Comparator.comparing(ProviderInfo::id);
    }

    /**
     * Request flow:
     * <ol>
     *   <li>response cache hit (memory, then Redis) → return it;</li>
     *   <li>otherwise load the edition store; if it is older than CACHE_MINUTES (or {@code refresh}),
     *       call the news API, summarise only articles that don't have a summary yet, and save the store;</li>
     *   <li>slice to {@code limit}, cache that response, return it.</li>
     * </ol>
     */
    public NewsResult getNews(String category, String country, String language,
                              String newsId, String aiId, boolean refresh, int limit) {
        String cat = require(category, "general", CATEGORIES, "category");
        String ctry = require(country, defaultCountry, COUNTRIES, "country");
        String lang = require(language, defaultLanguage, LANGUAGES, "language");
        NewsProvider news = pickNews(newsId);
        AiSummarizer ai = pickAi(aiId);

        // Keys are built from the *resolved* values, so every distinct combination has its own key.
        String respKey = cache.responseKey(news.id(), ai == null ? "none" : ai.id(), cat, ctry, lang, limit);
        String storeKey = cache.storeKey(news.id(), cat, ctry, lang);

        if (!refresh) {
            Optional<List<ArticleDto>> hit = cache.getResponse(respKey);
            if (hit.isPresent()) return new NewsResult(hit.get(), true);
        }

        ReentrantLock lock = locks.computeIfAbsent(storeKey, k -> new ReentrantLock());
        lock.lock(); // one refresh per edition at a time, so concurrent users don't pay twice
        try {
            if (!refresh) { // another request may have filled the cache while we waited
                Optional<List<ArticleDto>> hit = cache.getResponse(respKey);
                if (hit.isPresent()) return new NewsResult(hit.get(), true);
            }

            EditionStore store = cache.getStore(storeKey).orElse(null);
            // An empty edition is never a valid answer: treat it as missing so every request retries
            // the news API instead of serving (and re-pinning) an empty store for its whole TTL.
            if (store != null && store.articles().isEmpty()) store = null;
            boolean degraded = false;
            boolean stale = refresh || store == null || store.fetchedAt().plus(freshFor).isBefore(Instant.now());
            if (stale) {
                try {
                    store = refreshStore(cat, ctry, lang, news, ai, store);
                    cache.putStore(storeKey, store);
                } catch (ProviderException e) {
                    // Serve what we already have if the upstream is down.
                    if (store == null || store.articles().isEmpty()) throw e;
                    degraded = true;
                    log.warn("Refresh failed for {}, serving stored articles: {}", storeKey, e.getMessage());
                }
            }

            List<ArticleDto> all = store.articles();
            List<ArticleDto> out = List.copyOf(all.subList(0, Math.min(limit, all.size())));
            if (!degraded) cache.putResponse(respKey, out); // never cache a degraded answer
            return new NewsResult(out, false);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Calls the news API and merges the result into the previous store. Articles that already have
     * an AI summary are reused as they are; only new ones (and earlier fallbacks, when AI is now
     * available) are summarised, newest first, within the per-refresh cap and the time budget.
     */
    private EditionStore refreshStore(String cat, String country, String lang, NewsProvider news,
                                      AiSummarizer ai, EditionStore previous) {
        List<RawArticle> raw = news.fetchTopHeadlines(cat, country, lang, fetchSize);

        Map<String, ArticleDto> merged = new LinkedHashMap<>();
        if (previous != null) for (ArticleDto a : previous.articles()) merged.put(a.url(), a);

        Map<String, RawArticle> byUrl = new LinkedHashMap<>();
        for (RawArticle r : raw) if (r.url().length() <= 1024) byUrl.putIfAbsent(r.url(), r);
        List<RawArticle> ordered = byUrl.values().stream().sorted(RAW_NEWEST_FIRST).toList();

        String languageName = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH);
        List<RawArticle> toSummarise = new ArrayList<>();
        List<CompletableFuture<String>> futures = new ArrayList<>();
        int budget = ai == null ? 0 : maxSummaries;

        for (RawArticle r : ordered) {
            ArticleDto old = merged.get(r.url());
            boolean needsAi = old == null || FALLBACK.equals(old.aiProvider());
            if (needsAi && budget > 0) {
                budget--;
                toSummarise.add(r);
                // Summarise in parallel; anything slower than the budget is abandoned (null → fallback)
                futures.add(CompletableFuture.supplyAsync(() -> summarizeSafely(ai, r, languageName), executor)
                        .completeOnTimeout(null, summaryTimeout.toMillis(), TimeUnit.MILLISECONDS));
            } else if (old == null) {
                merged.put(r.url(), toDto(r, cat, country, lang, news, null, null));
            }
        }

        for (int i = 0; i < toSummarise.size(); i++) {
            RawArticle r = toSummarise.get(i);
            String summary = futures.get(i).join();
            if (summary == null && merged.containsKey(r.url())) continue; // keep the earlier fallback entry
            merged.put(r.url(), toDto(r, cat, country, lang, news, summary, ai));
        }

        List<ArticleDto> all = merged.values().stream().sorted(DTO_NEWEST_FIRST).limit(storeMax).toList();
        log.info("Edition {}/{}/{} refreshed from {}: {} stored, {} summarised (AI: {})", cat, country, lang,
                news.id(), all.size(), toSummarise.size(), ai == null ? "none" : ai.id());
        return new EditionStore(Instant.now(), all);
    }

    private static ArticleDto toDto(RawArticle r, String cat, String country, String lang, NewsProvider news,
                                    String aiSummary, AiSummarizer ai) {
        String summary = aiSummary != null ? cut(aiSummary, 2000) : fallbackSummary(r);
        String image = r.imageUrl() != null && r.imageUrl().length() <= 1024 ? r.imageUrl() : null;
        return new ArticleDto(idFor(r.url()), cut(r.title(), 1000), summary, r.url(), image,
                cut(r.sourceName(), 255), cut(r.author(), 255), cat, country, lang, r.publishedAt(),
                news.id(), aiSummary != null ? ai.id() : FALLBACK);
    }

    private String summarizeSafely(AiSummarizer ai, RawArticle r, String languageName) {
        String text = joinText(r);
        if (text.isBlank()) return null;
        try {
            return ai.summarize(r.title(), text, languageName);
        } catch (RuntimeException e) {
            log.warn("AI summary failed for '{}': {}", r.title(), e.getMessage());
            return null;
        }
    }

    private static String joinText(RawArticle r) {
        StringBuilder sb = new StringBuilder();
        if (r.description() != null) sb.append(r.description()).append("\n");
        if (r.content() != null) sb.append(r.content());
        return sb.toString().trim();
    }

    /** Used when AI is unavailable: first ~280 chars of the description, cut on a word boundary. */
    private static String fallbackSummary(RawArticle r) {
        String d = r.description();
        if (d == null || d.isBlank()) return null;
        if (d.length() <= 280) return d;
        int end = d.lastIndexOf(' ', 280);
        return d.substring(0, end > 0 ? end : 280) + "…";
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() <= max ? s : s.substring(0, max);
    }

    /** Stable, URL-derived id (first 8 bytes of SHA-256, hex). */
    static String idFor(String url) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url.hashCode());
        }
    }

    private static String require(String value, String fallback, Set<String> allowed, String what) {
        String v = value == null || value.isBlank() ? fallback : value.trim().toLowerCase();
        if (!allowed.contains(v)) {
            throw new IllegalArgumentException("Unknown " + what + " '" + value + "'. Use one of " + allowed);
        }
        return v;
    }

    private NewsProvider pickNews(String id) {
        String wanted = id == null || id.isBlank() ? defaultNews : id;
        NewsProvider p = newsProviders.get(wanted);
        if (p == null) throw new IllegalArgumentException("Unknown news provider '" + wanted + "'. Available: " + newsProviders.keySet());
        if (!p.isConfigured()) throw new IllegalArgumentException("News provider '" + wanted + "' is not configured. Set " + p.keyHint());
        return p;
    }

    /** AI is optional: if the default one has no key we fall back to plain descriptions. */
    private AiSummarizer pickAi(String id) {
        boolean explicit = id != null && !id.isBlank();
        String wanted = explicit ? id : defaultAi;
        AiSummarizer p = aiProviders.get(wanted);
        if (p == null) {
            if (explicit) throw new IllegalArgumentException("Unknown AI provider '" + wanted + "'. Available: " + aiProviders.keySet());
            return null;
        }
        if (!p.isConfigured()) {
            if (explicit) throw new IllegalArgumentException("AI provider '" + wanted + "' is not configured. Set " + p.keyHint());
            log.warn("Default AI provider '{}' has no API key ({}); using plain descriptions.", wanted, p.keyHint());
            return null;
        }
        return p;
    }
}
