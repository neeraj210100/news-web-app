package com.example.newsapp.provider;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;

/** Google Gemini via the Generative Language API. */
@Component
public class GeminiSummarizer extends AbstractAiSummarizer {

    private final String model;

    public GeminiSummarizer(RestClient http,
                            @Value("${app.ai.gemini.api-key:}") String apiKey,
                            @Value("${app.ai.gemini.model}") String model) {
        super(http, apiKey);
        this.model = model;
    }

    @Override public String id() { return "gemini"; }
    @Override public String keyHint() { return "GEMINI_API_KEY"; }

    @Override
    protected String complete(String system, String user) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))));
        JsonNode res = http.post()
                .uri("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                .header("x-goog-api-key", apiKey)
                .body(body).retrieve().body(JsonNode.class);
        return res == null ? null
                : Json.text(res.path("candidates").path(0).path("content").path("parts").path(0), "text");
    }
}
