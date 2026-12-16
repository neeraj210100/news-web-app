package com.example.newsapp.provider;

import java.time.Instant;

/** Provider-neutral article as returned by any {@link NewsProvider}. */
public record RawArticle(
        String url,
        String title,
        String description,
        String content,
        String sourceName,
        String author,
        String imageUrl,
        Instant publishedAt) {
}
