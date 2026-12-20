package com.example.newsapp.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.example.newsapp.model.ArticleDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Redis cache with a TTL on every key. Two kinds of keys, each built from exactly the request
 * parameters that influence it, so every distinct parameter value gets its own key:
 *
 * <pre>
 *   {prefix}:resp:{newsProvider}:{aiProvider}:{category}:{country}:{language}:{limit}   → JSON list of articles
 *   {prefix}:fresh:{newsProvider}:{category}:{country}:{language}                       → "1" while the upstream
 *                                                                                         news API need not be called again
 * </pre>
 *
 * All values are resolved before key building (defaults applied, lower-cased, validated against
 * whitelists), so a missing param and its explicit default share one key and user input can never
 * inject key separators or wildcards.
 *
 * <p>Redis is an optimisation, never a dependency: any Redis error is logged, treated as a miss,
 * and Redis is skipped for {@link #RETRY_AFTER}. Freshness markers fall back to process memory so
 * an outage cannot turn into a flood of calls to the (quota-limited) news API.
 */
@Component
public class NewsCache {

    private static final Logger log = LoggerFactory.getLogger(NewsCache.class);
    static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final boolean enabled;
    private final String prefix;
    private final Duration ttl;

    private final Map<String, Instant> memoryMarkers = new ConcurrentHashMap<>();
    private volatile Instant downUntil = Instant.EPOCH;

    public NewsCache(StringRedisTemplate redis, ObjectMapper mapper,
                     @Value("${app.cache.enabled}") boolean enabled,
                     @Value("${app.cache.prefix}") String prefix,
                     @Value("${app.cache-minutes}") long cacheMinutes) {
        this.redis = redis;
        this.mapper = mapper;
        this.enabled = enabled;
        this.prefix = prefix;
        this.ttl = Duration.ofMinutes(cacheMinutes);
    }

    // ---------- keys ----------

    public String responseKey(String newsProvider, String aiProvider, String category,
                              String country, String language, int limit) {
        return String.join(":", prefix, "resp", newsProvider, aiProvider, category, country, language,
                String.valueOf(limit));
    }

    public String editionKey(String newsProvider, String category, String country, String language) {
        return String.join(":", prefix, "fresh", newsProvider, category, country, language);
    }

    /** SCAN pattern matching every response key of one edition, whatever its AI provider or limit. */
    String editionResponsePattern(String newsProvider, String category, String country, String language) {
        return String.join(":", prefix, "resp", newsProvider, "*", category, country, language, "*");
    }

    // ---------- response cache ----------

    public Optional<List<ArticleDto>> getResponse(String key) {
        String json = guard(() -> redis.opsForValue().get(key), null);
        if (json == null) return Optional.empty();
        try {
            return Optional.of(mapper.readValue(json, new TypeReference<List<ArticleDto>>() {}));
        } catch (JsonProcessingException e) {
            log.warn("Ignoring unreadable cache entry {}: {}", key, e.getMessage());
            guardRun(() -> redis.delete(key));
            return Optional.empty();
        }
    }

    public void putResponse(String key, List<ArticleDto> articles) {
        if (articles.isEmpty()) return; // don't pin an empty/failed result for a whole TTL
        try {
            String json = mapper.writeValueAsString(articles);
            guardRun(() -> redis.opsForValue().set(key, json, ttl));
        } catch (JsonProcessingException e) {
            log.warn("Could not serialise cache entry {}: {}", key, e.getMessage());
        }
    }

    /** Drop every cached response of one edition (called after new articles were stored). */
    public void evictEdition(String newsProvider, String category, String country, String language) {
        String pattern = editionResponsePattern(newsProvider, category, country, language);
        guardRun(() -> {
            List<String> keys = new ArrayList<>();
            // SCAN, not KEYS: never blocks Redis
            try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(pattern).count(200).build())) {
                while (cursor.hasNext()) keys.add(cursor.next());
            }
            if (!keys.isEmpty()) redis.delete(keys);
        });
    }

    // ---------- upstream freshness marker ----------

    public boolean isFresh(String editionKey) {
        Boolean present = guard(() -> redis.hasKey(editionKey), null); // null = Redis unavailable
        if (present != null) return present;
        Instant at = memoryMarkers.get(editionKey);
        return at != null && at.plus(ttl).isAfter(Instant.now());
    }

    public void markFresh(String editionKey) {
        memoryMarkers.put(editionKey, Instant.now());
        guardRun(() -> redis.opsForValue().set(editionKey, "1", ttl));
    }

    // ---------- failure isolation ----------

    private <T> T guard(Supplier<T> op, T fallback) {
        if (!enabled || Instant.now().isBefore(downUntil)) return fallback;
        try {
            return op.get();
        } catch (RuntimeException e) {
            downUntil = Instant.now().plus(RETRY_AFTER);
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            // Spring's own message is just "Unable to connect to Redis"; the root cause says why
            // (timeout, connection refused, SSL handshake / wrong protocol, auth failure ...)
            log.warn("Redis unavailable, bypassing the cache for {}s: {} (cause: {}: {})",
                    RETRY_AFTER.toSeconds(), e.getMessage(), root.getClass().getSimpleName(), root.getMessage());
            return fallback;
        }
    }

    private void guardRun(Runnable op) {
        guard(() -> {
            op.run();
            return Boolean.TRUE;
        }, Boolean.FALSE);
    }
}
