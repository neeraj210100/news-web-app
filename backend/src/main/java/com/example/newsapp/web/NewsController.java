package com.example.newsapp.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.newsapp.model.ArticleDto;
import com.example.newsapp.service.NewsService;

@RestController
@RequestMapping("/api")
public class NewsController {

    private final NewsService service;

    public NewsController(NewsService service) {
        this.service = service;
    }

    /** Categories, available providers and defaults — drives the frontend selectors. */
    @GetMapping("/meta")
    public NewsService.Meta meta() {
        return service.meta();
    }

    @GetMapping("/news")
    public List<ArticleDto> news(
            @RequestParam(defaultValue = "general") String category,
            @RequestParam(required = false) String newsProvider,
            @RequestParam(required = false) String aiProvider,
            @RequestParam(defaultValue = "false") boolean refresh,
            @RequestParam(defaultValue = "20") int limit) {
        return service.getNews(category, newsProvider, aiProvider, refresh, Math.max(1, Math.min(limit, 50)));
    }
}
