package com.example.newsapp.model;

import java.time.Instant;

/**
 * An article as stored (Redis / memory) and returned by the API: original metadata, media URL and
 * the AI summary. {@code id} is a stable hash of the URL.
 */
public record ArticleDto(
        String id,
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
        /** Which AI wrote the summary, or "fallback" for a trimmed description. */
        String aiProvider) {
}
