package com.example.newsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.newsapp.provider.AiSummarizer;
import com.example.newsapp.provider.NewsProvider;
import com.example.newsapp.provider.RawArticle;
import com.example.newsapp.repo.ArticleRepository;

@SpringBootTest(properties = {
        "app.news.default-provider=fake",
        "app.ai.default-provider=fake",
        "app.cache.enabled=false",   // Redis behaviour is covered by NewsCacheTest
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class NewsFlowTest {

    static final AtomicInteger newsCalls = new AtomicInteger();
    static final AtomicInteger aiCalls = new AtomicInteger();
    static final List<String> aiLanguages = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class Fakes {
        @Bean
        NewsProvider fakeNews() {
            return new NewsProvider() {
                public String id() { return "fake"; }
                public boolean isConfigured() { return true; }
                public String keyHint() { return "n/a"; }
                public List<RawArticle> fetchTopHeadlines(String category, String country, String language, int limit) {
                    newsCalls.incrementAndGet();
                    return List.of(
                            new RawArticle("https://ex.com/1", "First", "Desc one", "Body one", "Ex", "A", "https://ex.com/1.jpg", Instant.parse("2026-01-02T00:00:00Z")),
                            new RawArticle("https://ex.com/2", "Second", "Desc two", null, "Ex", null, null, Instant.parse("2026-01-01T00:00:00Z")));
                }
            };
        }

        @Bean
        AiSummarizer fakeAi() {
            return new AiSummarizer() {
                public String id() { return "fake"; }
                public boolean isConfigured() { return true; }
                public String keyHint() { return "n/a"; }
                public String summarize(String title, String text, String languageName) {
                    aiCalls.incrementAndGet();
                    aiLanguages.add(languageName);
                    return "Summary of " + title;
                }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ArticleRepository repo;

    @Test
    void fetchesSummarisesStoresAndCachesPerEdition() throws Exception {
        mvc.perform(get("/api/news?category=technology&country=in&language=hi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].title").value("First"))      // newest first
                .andExpect(jsonPath("$[0].summary").value("Summary of First"))
                .andExpect(jsonPath("$[0].imageUrl").value("https://ex.com/1.jpg"))
                .andExpect(jsonPath("$[0].country").value("in"))
                .andExpect(jsonPath("$[0].language").value("hi"));
        assertEquals(2, repo.count());
        assertEquals(List.of("Hindi", "Hindi"), aiLanguages);   // summaries requested in the chosen language

        // Second call is served from the DB: no new news or AI calls.
        mvc.perform(get("/api/news?category=technology&country=in&language=hi")).andExpect(status().isOk());
        assertEquals(1, newsCalls.get());
        assertEquals(2, aiCalls.get());

        // Forced refresh hits the news API again, but stored articles are not re-summarised.
        mvc.perform(get("/api/news?category=technology&country=in&language=hi&refresh=true")).andExpect(status().isOk());
        assertEquals(2, newsCalls.get());
        assertEquals(2, aiCalls.get());
        assertEquals(2, repo.count());

        // A different edition is fetched and stored separately.
        mvc.perform(get("/api/news?category=technology&country=us&language=en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].country").value("us"));
        assertEquals(3, newsCalls.get());
        assertEquals(4, repo.count());
    }

    @Test
    void metaAndValidation() throws Exception {
        mvc.perform(get("/api/meta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories[0]").value("general"))
                .andExpect(jsonPath("$.countries[?(@=='in')]").exists())
                .andExpect(jsonPath("$.languages[?(@=='hi')]").exists())
                .andExpect(jsonPath("$.defaultCountry").value("us"));
        mvc.perform(get("/api/news?category=nope")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/news?country=zz")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/news?language=xx")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/news?newsProvider=gnews")).andExpect(status().isBadRequest()); // no key
    }
}
