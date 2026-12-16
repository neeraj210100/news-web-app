package com.example.newsapp.provider;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;

/** Claude via the Anthropic Messages API. */
@Component
public class AnthropicSummarizer extends AbstractAiSummarizer {

    private final String model;

    public AnthropicSummarizer(RestClient http,
                               @Value("${app.ai.anthropic.api-key:}") String apiKey,
                               @Value("${app.ai.anthropic.model}") String model) {
        super(http, apiKey);
        this.model = model;
    }

    @Override public String id() { return "anthropic"; }
    @Override public String keyHint() { return "ANTHROPIC_API_KEY"; }

    @Override
    protected String complete(String system, String user) {
        Map<String, Object> body = Map.of(
                "model", model,
                "max_tokens", 200,
                "system", system,
                "messages", List.of(Map.of("role", "user", "content", user)));
        JsonNode res = http.post().uri("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .body(body).retrieve().body(JsonNode.class);
        return res == null ? null : Json.text(res.path("content").path(0), "text");
    }
}
