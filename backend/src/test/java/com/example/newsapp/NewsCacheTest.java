package com.example.newsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import com.example.newsapp.service.NewsCache;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Pure unit test: Redis is mocked, so no server is needed. */
class NewsCacheTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    private NewsCache cache(boolean enabled) {
        when(redis.opsForValue()).thenReturn(ops);
        return new NewsCache(redis, mapper, enabled, "news:v1", 30);
    }

    private static ArticleDto article() {
        return new ArticleDto(1L, "T", "S", "https://ex.com/1", null, "Ex", null, "technology", "in", "hi",
                Instant.parse("2026-01-01T00:00:00Z"), "newsapi", "anthropic");
    }

    @Test
    void everyDistinctParamValueGetsItsOwnKey() {
        NewsCache c = cache(true);
        String base = c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 20);
        assertEquals("news:v1:resp:newsapi:anthropic:technology:in:hi:20", base);

        Set<String> keys = new HashSet<>(List.of(
                base,
                c.responseKey("gnews", "anthropic", "technology", "in", "hi", 20),
                c.responseKey("newsapi", "openai", "technology", "in", "hi", 20),
                c.responseKey("newsapi", "anthropic", "sports", "in", "hi", 20),
                c.responseKey("newsapi", "anthropic", "technology", "us", "hi", 20),
                c.responseKey("newsapi", "anthropic", "technology", "in", "en", 20),
                c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 10)));
        assertEquals(7, keys.size());

        assertNotEquals(c.editionKey("newsapi", "technology", "in", "hi"), c.editionKey("newsapi", "technology", "in", "en"));
        assertNotEquals(c.editionKey("newsapi", "technology", "in", "hi"), c.editionKey("gnews", "technology", "in", "hi"));
    }

    @Test
    void responsesAreStoredWithTtlAndReadBack() throws Exception {
        NewsCache c = cache(true);
        String key = c.responseKey("newsapi", "anthropic", "technology", "in", "hi", 20);

        c.putResponse(key, List.of(article()));
        verify(ops).set(eq(key), any(String.class), eq(Duration.ofMinutes(30)));

        String json = mapper.writeValueAsString(List.of(article()));
        when(ops.get(key)).thenReturn(json);
        List<ArticleDto> back = c.getResponse(key).orElseThrow();
        assertEquals(List.of(article()), back);
    }

    @Test
    void emptyResultsAreNotCached() {
        NewsCache c = cache(true);
        c.putResponse("k", List.of());
        verify(ops, never()).set(any(), any(), any(Duration.class));
    }

    @Test
    void freshnessMarkerUsesRedisWithTtl() {
        NewsCache c = cache(true);
        String key = c.editionKey("newsapi", "technology", "in", "hi");
        c.markFresh(key);
        verify(ops).set(key, "1", Duration.ofMinutes(30));

        when(redis.hasKey(key)).thenReturn(false);
        assertFalse(c.isFresh(key)); // Redis is the source of truth when it is up (key expired)
        when(redis.hasKey(key)).thenReturn(true);
        assertTrue(c.isFresh(key));
    }

    @Test
    void redisFailureDegradesToMemoryWithoutThrowing() {
        NewsCache c = cache(true);
        String key = c.editionKey("newsapi", "technology", "in", "hi");
        when(redis.hasKey(any(String.class))).thenThrow(new RuntimeException("connection refused"));
        when(ops.get(any(String.class))).thenThrow(new RuntimeException("connection refused"));

        assertFalse(c.isFresh(key));                 // unknown key, Redis down -> not fresh, no exception
        assertTrue(c.getResponse("k").isEmpty());    // miss, no exception
        c.markFresh(key);                            // remembered in memory
        assertTrue(c.isFresh(key));                  // so the news API is not hammered during an outage
    }

    @Test
    void disabledCacheNeverTouchesRedis() {
        NewsCache c = cache(false);
        c.putResponse("k", List.of(article()));
        assertTrue(c.getResponse("k").isEmpty());
        verify(ops, never()).set(any(), any(), any(Duration.class));
        verify(ops, never()).get(any());
    }
}
