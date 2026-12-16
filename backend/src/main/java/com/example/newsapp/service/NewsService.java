package com.example.newsapp.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.example.newsapp.model.Article;
import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.provider.AiSummarizer;
import com.example.newsapp.provider.NewsProvider;
import com.example.newsapp.provider.ProviderException;
import com.example.newsapp.provider.RawArticle;
import com.example.newsapp.repo.ArticleRepository;

@Service
public class NewsService {

    private static final Logger log = LoggerFactory.getLogger(NewsService.class);

    public static final Set<String> CATEGORIES = new LinkedHashSet<>(
            List.of("general", "business", "technology", "science", "health", "sports", "entertainment"));

    public record ProviderInfo(String id, boolean configured) {}

    public record Meta(List<String> categories, List<ProviderInfo> newsProviders, List<ProviderInfo> aiProviders,
                       String defaultNewsProvider, String defaultAiProvider) {}

    private final ArticleRepository repo;
    private final Map<String, NewsProvider> newsProviders;
    private final Map<String, AiSummarizer> aiProviders;
    private final ExecutorService executor;
    private final String defaultNews;
    private final String defaultAi;
    private final Duration cacheTtl;
    private final int maxSummaries;
    private final int fetchSize;

    private final Map<String, Instant> lastRefresh = new ConcurrentHashMap<>();
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public NewsService(ArticleRepository repo,
                       List<NewsProvider> newsProviders,
                       List<AiSummarizer> aiProviders,
                       ExecutorService summaryExecutor,
                       @Value("${app.news.default-provider}") String defaultNews,
                       @Value("${app.ai.default-provider}") String defaultAi,
                       @Value("${app.cache-minutes}") long cacheMinutes,
                       @Value("${app.max-summaries-per-refresh}") int maxSummaries,
                       @Value("${app.fetch-size}") int fetchSize) {
        this.repo = repo;
        this.newsProviders = newsProviders.stream().collect(Collectors.toMap(NewsProvider::id, Function.identity()));
        this.aiProviders = aiProviders.stream().collect(Collectors.toMap(AiSummarizer::id, Function.identity()));
        this.executor = summaryExecutor;
        this.defaultNews = defaultNews;
        this.defaultAi = defaultAi;
        this.cacheTtl = Duration.ofMinutes(cacheMinutes);
        this.maxSummaries = maxSummaries;
        this.fetchSize = fetchSize;
    }

    public Meta meta() {
        return new Meta(List.copyOf(CATEGORIES),
                newsProviders.values().stream().map(p -> new ProviderInfo(p.id(), p.isConfigured())).sorted(byId()).toList(),
                aiProviders.values().stream().map(p -> new ProviderInfo(p.id(), p.isConfigured())).sorted(byId()).toList(),
                defaultNews, defaultAi);
    }

    private static Comparator<ProviderInfo> byId() {
        return Comparator.comparing(ProviderInfo::id);
    }

    /**
     * Returns stored articles for a category. If the category has not been refreshed recently
     * (or {@code refresh} is set) the news API is called first and new articles are summarised
     * and stored. Already-stored articles are never re-summarised.
     */
    public List<ArticleDto> getNews(String category, String newsId, String aiId, boolean refresh, int limit) {
        String cat = category == null || category.isBlank() ? "general" : category.toLowerCase();
        if (!CATEGORIES.contains(cat)) {
            throw new IllegalArgumentException("Unknown category '" + category + "'. Use one of " + CATEGORIES);
        }
        NewsProvider news = pickNews(newsId);
        AiSummarizer ai = pickAi(aiId);

        String key = cat + "|" + news.id();
        ReentrantLock lock = locks.computeIfAbsent(key, k -> new ReentrantLock());
        lock.lock(); // one refresh per category at a time, so concurrent users don't pay twice
        try {
            Instant last = lastRefresh.get(key);
            boolean stale = refresh || last == null || last.plus(cacheTtl).isBefore(Instant.now());
            if (stale) {
                try {
                    refresh(cat, news, ai);
                    lastRefresh.put(key, Instant.now());
                } catch (ProviderException e) {
                    // Serve what we already have if the upstream is down.
                    if (repo.findByCategoryOrderByPublishedAtDesc(cat, PageRequest.of(0, 1)).isEmpty()) throw e;
                    log.warn("Refresh failed for {}, serving stored articles: {}", key, e.getMessage());
                }
            }
        } finally {
            lock.unlock();
        }
        return repo.findByCategoryOrderByPublishedAtDesc(cat, PageRequest.of(0, limit))
                .stream().map(ArticleDto::from).toList();
    }

    private void refresh(String cat, NewsProvider news, AiSummarizer ai) {
        List<RawArticle> raw = news.fetchTopHeadlines(cat, fetchSize);

        Map<String, RawArticle> byUrl = new LinkedHashMap<>();
        for (RawArticle r : raw) if (r.url().length() <= 1024) byUrl.putIfAbsent(r.url(), r);
        if (byUrl.isEmpty()) return;

        Set<String> known = repo.findByUrlIn(byUrl.keySet()).stream().map(Article::getUrl).collect(Collectors.toSet());
        List<RawArticle> fresh = byUrl.values().stream()
                .filter(r -> !known.contains(r.url()))
                .sorted(Comparator.comparing(RawArticle::publishedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        if (fresh.isEmpty()) return;

        // Summarise the newest articles in parallel (capped to control cost).
        List<CompletableFuture<String>> summaries = new ArrayList<>();
        for (int i = 0; i < fresh.size(); i++) {
            RawArticle r = fresh.get(i);
            if (ai != null && i < maxSummaries) {
                summaries.add(CompletableFuture.supplyAsync(() -> summarizeSafely(ai, r), executor));
            } else {
                summaries.add(CompletableFuture.completedFuture(null));
            }
        }

        Instant now = Instant.now();
        for (int i = 0; i < fresh.size(); i++) {
            RawArticle r = fresh.get(i);
            String aiSummary = summaries.get(i).join();
            Article a = new Article();
            a.setUrl(r.url());
            a.setTitle(cut(r.title(), 1000));
            a.setDescription(cut(r.description(), 2000));
            a.setSummary(aiSummary != null ? cut(aiSummary, 2000) : fallbackSummary(r));
            a.setAiProvider(aiSummary != null ? ai.id() : "fallback");
            a.setSourceName(cut(r.sourceName(), 255));
            a.setAuthor(cut(r.author(), 255));
            a.setCategory(cat);
            a.setPublishedAt(r.publishedAt());
            a.setImageUrl(r.imageUrl() != null && r.imageUrl().length() <= 1024 ? r.imageUrl() : null);
            a.setNewsProvider(news.id());
            a.setFetchedAt(now);
            try {
                repo.save(a);
            } catch (DataIntegrityViolationException dup) {
                log.debug("Article already stored: {}", r.url());
            }
        }
        log.info("Stored {} new '{}' articles from {} (AI: {})", fresh.size(), cat, news.id(),
                ai == null ? "none" : ai.id());
    }

    private String summarizeSafely(AiSummarizer ai, RawArticle r) {
        String text = joinText(r);
        if (text.isBlank()) return null;
        try {
            return ai.summarize(r.title(), text);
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
