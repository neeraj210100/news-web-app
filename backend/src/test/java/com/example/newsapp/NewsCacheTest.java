package com.example.newsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.model.EditionStore;
import com.example.newsapp.service.NewsCache;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Pure unit test: Redis is mocked, so no server is needed. */
class NewsCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    private NewsCache cache(boolean redisEnabled) {
        when(redis.opsForValue()).thenReturn(ops);
        return new NewsCache(redis, mapper, redisEnabled, "news:v2", 30, 24);
    }

    private static ArticleDto article() {
        return new ArticleDto("abc", "T", "S", "https://ex.com/1", null, "Ex", null, "technology", "in", "hi",
                Instant.parse("2026-01-01T00:00:00Z"), "newsapi", "anthropic");
    }

    @Test
    void everyDistinctParamValueGetsItsOwnKey() {
        NewsCache c = cache(true);
        String base = c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 20);
        assertEquals("news:v2:resp:newsapi:anthropic:technology:in:hi:20", base);

        Set<String> keys = new HashSet<>(List.of(
                base,
                c.responseKey("gnews", "anthropic", "technology", "in", "hi", 20),
                c.responseKey("newsapi", "openai", "technology", "in", "hi", 20),
                c.responseKey("newsapi", "anthropic", "sports", "in", "hi", 20),
                c.responseKey("newsapi", "anthropic", "technology", "us", "hi", 20),
                c.responseKey("newsapi", "anthropic", "technology", "in", "en", 20),
                c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 10)));
        assertEquals(7, keys.size());

        assertEquals("news:v2:store:newsapi:technology:in:hi", c.storeKey("newsapi", "technology", "in", "hi"));
        assertNotEquals(c.storeKey("newsapi", "technology", "in", "hi"), c.storeKey("newsapi", "technology", "in", "en"));
        assertNotEquals(c.storeKey("newsapi", "technology", "in", "hi"), c.storeKey("gnews", "technology", "in", "hi"));
    }

    @Test
    void responsesGoToRedisWithTtlAndRepeatReadsStayInMemory() {
        NewsCache c = cache(true);
        String key = c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 20);

        c.putResponse(key, List.of(article()));
        verify(ops).set(eq(key), any(String.class), eq(Duration.ofMinutes(30)));

        assertEquals(List.of(article()), c.getResponse(key).orElseThrow());
        assertEquals(List.of(article()), c.getResponse(key).orElseThrow());
        verify(ops, never()).get(any()); // served from the in-process level: zero Redis commands
    }

    @Test
    void redisHitIsPromotedToMemory() throws Exception {
        NewsCache c = cache(true);
        String key = c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 20);
        when(ops.get(key)).thenReturn(mapper.writeValueAsString(List.of(article())));

        assertEquals(List.of(article()), c.getResponse(key).orElseThrow());
        assertEquals(List.of(article()), c.getResponse(key).orElseThrow());
        verify(ops, times(1)).get(key); // second read did not go back to Redis
    }

    @Test
    void storeIsKeptWithLongTtl() throws Exception {
        NewsCache c = cache(true);
        String key = c.storeKey("newsapi", "technology", "in", "hi");
        EditionStore store = new EditionStore(Instant.parse("2026-01-01T00:00:00Z"), List.of(article()));

        c.putStore(key, store);
        verify(ops).set(eq(key), any(String.class), eq(Duration.ofHours(24)));

        // a fresh process (empty memory) reads it back from Redis
        NewsCache restarted = cache(true);
        when(ops.get(key)).thenReturn(mapper.writeValueAsString(store));
        assertEquals(store, restarted.getStore(key).orElseThrow());
    }

    @Test
    void emptyResultsAreNotCached() {
        NewsCache c = cache(true);
        c.putResponse("k", List.of());
        verify(ops, never()).set(any(), any(), any(Duration.class));
        assertTrue(c.getResponse("k").isEmpty());
    }

    @Test
    void redisFailureDegradesToMemoryWithoutThrowing() {
        NewsCache c = cache(true);
        when(ops.get(any(String.class))).thenThrow(new RuntimeException("connection refused"));
        assertTrue(c.getResponse("missing").isEmpty());   // miss, no exception

        c.putResponse("k", List.of(article()));            // Redis is skipped now, memory still works
        assertEquals(List.of(article()), c.getResponse("k").orElseThrow());
    }

    @Test
    void disabledRedisNeverTouchesIt() {
        NewsCache c = cache(false);
        c.putResponse("k", List.of(article()));
        assertEquals(List.of(article()), c.getResponse("k").orElseThrow()); // memory only
        assertTrue(c.getResponse("other").isEmpty());
        verify(ops, never()).set(any(), any(), any(Duration.class));
        verify(ops, never()).get(any());
    }
}
