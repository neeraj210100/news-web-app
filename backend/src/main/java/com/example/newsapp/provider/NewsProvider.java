package com.example.newsapp.provider;

import java.util.List;

/**
 * Extension point for news sources. To add one (e.g. Currents, NewsData.io, Mediastack):
 * implement this interface and annotate the class with {@code @Component}. It then shows up in
 * {@code /api/meta} and can be selected with {@code NEWS_PROVIDER} or the {@code newsProvider}
 * query parameter.
 */
public interface NewsProvider {

    /** Stable id used in config and API, e.g. "newsapi". */
    String id();

    /** True when the API key is present. */
    boolean isConfigured();

    /** Name of the env var to set, used in error messages. */
    String keyHint();

    /** Latest headlines for a category (general, business, technology, ...). */
    List<RawArticle> fetchTopHeadlines(String category, int limit);
}
