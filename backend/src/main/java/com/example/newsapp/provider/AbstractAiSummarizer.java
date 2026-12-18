package com.example.newsapp.provider;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Shared prompt + error handling; subclasses only implement the vendor HTTP call. */
public abstract class AbstractAiSummarizer implements AiSummarizer {

    protected static final String SYSTEM_PROMPT = """
            You are a news editor. Summarize the article in at most 2 short sentences (under 45 words total). \
            Be neutral and factual, use plain text only (no markdown, no quotes, no preamble), \
            and use only the information provided. Write the summary in %s.""";

    private static final int MAX_INPUT_CHARS = 3000;

    protected final RestClient http;
    protected final String apiKey;

    protected AbstractAiSummarizer(RestClient http, String apiKey) {
        this.http = http;
        this.apiKey = apiKey;
    }

    @Override
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String summarize(String title, String text, String languageName) {
        String body = text == null ? "" : text;
        if (body.length() > MAX_INPUT_CHARS) body = body.substring(0, MAX_INPUT_CHARS);
        String user = "Title: " + title + "\n\nArticle:\n" + body;
        String out;
        try {
            out = complete(SYSTEM_PROMPT.formatted(languageName == null ? "English" : languageName), user);
        } catch (RestClientException e) {
            throw new ProviderException(id() + " request failed: " + e.getMessage(), e);
        }
        if (out == null || out.isBlank()) throw new ProviderException(id() + " returned an empty summary");
        return out.trim();
    }

    /** Send the prompt to the vendor and return the generated text. */
    protected abstract String complete(String system, String user);
}
