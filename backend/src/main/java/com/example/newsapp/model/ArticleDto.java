package com.example.newsapp.model;

import java.time.Instant;

public record ArticleDto(
        Long id,
        String title,
        String summary,
        String url,
        String imageUrl,
        String sourceName,
        String author,
        String category,
        String country,
        String language,
        Instant publishedAt,
        String newsProvider,
        String aiProvider) {

    public static ArticleDto from(Article a) {
        return new ArticleDto(a.getId(), a.getTitle(), a.getSummary(), a.getUrl(), a.getImageUrl(),
                a.getSourceName(), a.getAuthor(), a.getCategory(), a.getCountry(), a.getLanguage(),
                a.getPublishedAt(), a.getNewsProvider(), a.getAiProvider());
    }
}
