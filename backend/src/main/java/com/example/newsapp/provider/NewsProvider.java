package com.example.newsapp.provider;

import java.util.List;

/**
 * Extension point for news sources. To add one (e.g. Currents, Mediastack):
 * implement this interface and annotate the class with {@code @Component}. Select it with
 * the {@code NEWS_PROVIDER} env var.
 */
public interface NewsProvider {

    /** Stable id used in config and API, e.g. "newsapi". */
    String id();

    /** True when the API key is present. */
    boolean isConfigured();

    /** Name of the env var to set, used in error messages. */
    String keyHint();

    /**
     * Latest headlines for a category (general, business, technology, ...).
     *
     * @param country  lower-case ISO 3166-1 alpha-2 code, e.g. "in"
     * @param language lower-case ISO 639-1 code, e.g. "hi". Providers that cannot filter by
     *                 language may ignore it.
     */
    List<RawArticle> fetchTopHeadlines(String category, String country, String language, int limit);
}
