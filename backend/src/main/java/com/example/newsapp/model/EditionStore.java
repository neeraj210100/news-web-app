package com.example.newsapp.model;

import java.time.Instant;
import java.util.List;

/**
 * Everything kept for one edition (provider + category + country + language): the newest articles
 * with their summaries, plus when the news API was last called. Replaces the database.
 */
public record EditionStore(Instant fetchedAt, List<ArticleDto> articles) {
}
