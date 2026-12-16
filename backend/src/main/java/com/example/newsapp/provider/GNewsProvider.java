package com.example.newsapp.provider;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;

/** https://gnews.io — top-headlines endpoint. Shows how to add a second news source. */
@Component
public class GNewsProvider implements NewsProvider {

    private final RestClient http;
    private final String apiKey;
    private final String lang;

    public GNewsProvider(RestClient http,
                         @Value("${app.news.gnews.api-key:}") String apiKey,
                         @Value("${app.news.gnews.lang:en}") String lang) {
        this.http = http;
        this.apiKey = apiKey;
        this.lang = lang;
    }

    @Override public String id() { return "gnews"; }
    @Override public String keyHint() { return "GNEWS_KEY"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }

    @Override
    public List<RawArticle> fetchTopHeadlines(String category, int limit) {
        URI uri = UriComponentsBuilder.fromUriString("https://gnews.io/api/v4/top-headlines")
                .queryParam("category", category)
                .queryParam("lang", lang)
                .queryParam("max", Math.min(limit, 100))
                .queryParam("apikey", apiKey)
                .build().toUri();
        JsonNode root;
        try {
            root = http.get().uri(uri).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ProviderException("GNews request failed: " + e.getMessage(), e);
        }
        if (root == null) throw new ProviderException("GNews returned an empty response");
        List<RawArticle> out = new ArrayList<>();
        for (JsonNode a : root.path("articles")) {
            String url = Json.text(a, "url");
            String title = Json.text(a, "title");
            if (url == null || title == null) continue;
            out.add(new RawArticle(url, title, Json.text(a, "description"), Json.text(a, "content"),
                    Json.text(a.path("source"), "name"), null,
                    Json.text(a, "image"), Json.instant(a, "publishedAt")));
        }
        return out;
    }
}
