package com.example.newsapp.provider;

/**
 * Extension point for GenAI tools. To add one: extend {@link AbstractAiSummarizer}, implement
 * {@code complete(system, user)} and annotate the class with {@code @Component}.
 */
public interface AiSummarizer {

    String id();

    boolean isConfigured();

    String keyHint();

    /** Returns a short, plain-text summary of the article. */
    String summarize(String title, String text);
}
