package com.example.newsapp.web;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.service.NewsResult;
import com.example.newsapp.service.NewsService;

@RestController
@RequestMapping("/api")
public class NewsController {

    private final NewsService service;

    public NewsController(NewsService service) {
        this.service = service;
    }

    /** Categories, countries, languages and defaults — drives the frontend selectors. */
    @GetMapping("/meta")
    public NewsService.Meta meta() {
        return service.meta();
    }

    /**
     * All parameters are optional. {@code newsProvider} / {@code aiProvider} override the server
     * defaults (NEWS_PROVIDER / AI_PROVIDER) and are not exposed in the UI.
     */
    @GetMapping("/news")
    public ResponseEntity<List<ArticleDto>> news(
            @RequestParam(defaultValue = "general") String category,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String newsProvider,
            @RequestParam(required = false) String aiProvider,
            @RequestParam(defaultValue = "false") boolean refresh,
            @RequestParam(defaultValue = "20") int limit) {
        NewsResult result = service.getNews(category, country, language, newsProvider, aiProvider, refresh,
                Math.max(1, Math.min(limit, 50)));
        // X-Cache: HIT = served from the response cache; MISS = built from the edition store / news API.
        // Browsers and CDNs may keep a normal response for a minute; forced refreshes are never stored.
        CacheControl cacheControl = refresh ? CacheControl.noStore() : CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic();
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .header("X-Cache", result.cacheHit() ? "HIT" : "MISS")
                .body(result.articles());
    }
}
