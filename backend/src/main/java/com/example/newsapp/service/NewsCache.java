package com.example.newsapp.service;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.model.EditionStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Two-level cache (in-process Caffeine in front of Redis). Every Redis key has a TTL and is built
 * from exactly the request parameters that influence its content, so every distinct parameter
 * value gets its own key:
 *
 * <pre>
 *   {prefix}:resp:{newsProvider}:{aiProvider}:{category}:{country}:{language}:{limit}
 *        JSON list returned to the client. TTL = CACHE_MINUTES
 *   {prefix}:store:{newsProvider}:{category}:{country}:{language}
 *        JSON {fetchedAt, articles[]}: the stored articles (metadata, image URL, summaries) of one
 *        edition. This is the "database". TTL = STORE_HOURS
 * </pre>
 *
 * <p>Why two levels: the in-process level answers repeat requests with zero network calls (it also
 * keeps the Upstash command count low), and Redis lets the data survive Render's spin-downs and
 * restarts, which wipe memory.
 *
 * <p>Values are resolved before key building (defaults applied, lower-cased, validated against
 * whitelists), so a missing param and its explicit default share one key and user input can never
 * inject separators or wildcards.
 *
 * <p>Redis is an optimisation, never a dependency: any Redis error is logged, treated as a miss,
 * and Redis is skipped for {@link #RETRY_AFTER}; the in-process level keeps working.
 */
@Component
public class NewsCache {

    private static final Logger log = LoggerFactory.getLogger(NewsCache.class);
    static final Duration RETRY_AFTER = Duration.ofSeconds(30);
    /** In-process copies of responses are short-lived so Redis stays the source of truth. */
    private static final Duration MAX_LOCAL_RESPONSE_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final boolean redisEnabled;
    private final String prefix;
    private final Duration responseTtl;
    private final Duration storeTtl;

    private final Cache<String, List<ArticleDto>> localResponses;
    private final Cache<String, EditionStore> localStores;
    private volatile long downUntilMillis = 0;

    public NewsCache(StringRedisTemplate redis, ObjectMapper mapper,
                     @Value("${app.cache.redis-enabled}") boolean redisEnabled,
                     @Value("${app.cache.prefix}") String prefix,
                     @Value("${app.cache-minutes}") long cacheMinutes,
                     @Value("${app.cache.store-hours}") long storeHours) {
        this.redis = redis;
        this.mapper = mapper;
        this.redisEnabled = redisEnabled;
        this.prefix = prefix;
        this.responseTtl = Duration.ofMinutes(cacheMinutes);
        this.storeTtl = Duration.ofHours(storeHours);
        Duration localTtl = responseTtl.compareTo(MAX_LOCAL_RESPONSE_TTL) < 0 ? responseTtl : MAX_LOCAL_RESPONSE_TTL;
        this.localResponses = Caffeine.newBuilder().expireAfterWrite(localTtl).maximumSize(500).build();
        this.localStores = Caffeine.newBuilder().expireAfterWrite(storeTtl).maximumSize(200).build();
    }

    // ---------- keys ----------

    public String responseKey(String newsProvider, String aiProvider, String category,
                              String country, String language, int limit) {
        return String.join(":", prefix, "resp", newsProvider, aiProvider, category, country, language,
                String.valueOf(limit));
    }

    public String storeKey(String newsProvider, String category, String country, String language) {
        return String.join(":", prefix, "store", newsProvider, category, country, language);
    }

    // ---------- responses ----------

    public Optional<List<ArticleDto>> getResponse(String key) {
        List<ArticleDto> local = localResponses.getIfPresent(key);
        if (local != null) return Optional.of(local);

        String json = guard(() -> redis.opsForValue().get(key), null);
        if (json == null) return Optional.empty();
        try {
            List<ArticleDto> list = mapper.readValue(json, new TypeReference<List<ArticleDto>>() {});
            localResponses.put(key, list);
            return Optional.of(list);
        } catch (JsonProcessingException e) {
            log.warn("Ignoring unreadable cache entry {}: {}", key, e.getMessage());
            guardRun(() -> redis.delete(key));
            return Optional.empty();
        }
    }

    public void putResponse(String key, List<ArticleDto> articles) {
        if (articles.isEmpty()) return; // don't pin an empty/failed result for a whole TTL
        localResponses.put(key, articles);
        try {
            String json = mapper.writeValueAsString(articles);
            guardRun(() -> redis.opsForValue().set(key, json, responseTtl));
        } catch (JsonProcessingException e) {
            log.warn("Could not serialise cache entry {}: {}", key, e.getMessage());
        }
    }

    // ---------- edition store ----------

    public Optional<EditionStore> getStore(String key) {
        EditionStore local = localStores.getIfPresent(key);
        if (local != null) return Optional.of(local);

        String json = guard(() -> redis.opsForValue().get(key), null);
        if (json == null) return Optional.empty();
        try {
            EditionStore store = mapper.readValue(json, EditionStore.class);
            localStores.put(key, store);
            return Optional.of(store);
        } catch (JsonProcessingException e) {
            log.warn("Ignoring unreadable store entry {}: {}", key, e.getMessage());
            guardRun(() -> redis.delete(key));
            return Optional.empty();
        }
    }

    public void putStore(String key, EditionStore store) {
        // Like putResponse: never persist an empty edition, or a transiently empty news API result
        // would be pinned for the whole STORE_HOURS / CACHE_MINUTES window.
        if (store.articles().isEmpty()) return;
        localStores.put(key, store);
        try {
            String json = mapper.writeValueAsString(store);
            guardRun(() -> redis.opsForValue().set(key, json, storeTtl));
        } catch (JsonProcessingException e) {
            log.warn("Could not serialise store entry {}: {}", key, e.getMessage());
        }
    }

    // ---------- failure isolation ----------

    private <T> T guard(Supplier<T> op, T fallback) {
        if (!redisEnabled || System.currentTimeMillis() < downUntilMillis) return fallback;
        try {
            return op.get();
        } catch (RuntimeException e) {
            downUntilMillis = System.currentTimeMillis() + RETRY_AFTER.toMillis();
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            // Spring's own message is just "Unable to connect to Redis"; the root cause says why
            // (timeout, connection refused, SSL handshake / wrong protocol, auth failure ...)
            log.warn("Redis unavailable, bypassing it for {}s: {} (cause: {}: {})",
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
