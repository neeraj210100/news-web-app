package com.example.newsapp.provider;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * OpenAI Chat Completions. Because {@code base-url} is configurable this also covers any
 * OpenAI-compatible service (Groq, OpenRouter, Together, local Ollama, ...).
 */
@Component
public class OpenAiSummarizer extends AbstractAiSummarizer {

    private final String model;
    private final String baseUrl;

    public OpenAiSummarizer(RestClient http,
                            @Value("${app.ai.openai.api-key:}") String apiKey,
                            @Value("${app.ai.openai.model}") String model,
                            @Value("${app.ai.openai.base-url}") String baseUrl) {
        super(http, apiKey);
        this.model = model;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Override public String id() { return "openai"; }
    @Override public String keyHint() { return "OPENAI_API_KEY"; }

    @Override
    protected String complete(String system, String user) {
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", system),
                        Map.of("role", "user", "content", user)));
        JsonNode res = http.post().uri(baseUrl + "/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .body(body).retrieve().body(JsonNode.class);
        return res == null ? null : Json.text(res.path("choices").path(0).path("message"), "content");
    }
}
