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

/** https://newsapi.org — top-headlines endpoint. */
@Component
public class NewsApiProvider implements NewsProvider {

    private final RestClient http;
    private final String apiKey;

    public NewsApiProvider(RestClient http,
                           @Value("${app.news.newsapi.api-key:}") String apiKey) {
        this.http = http;
        this.apiKey = apiKey;
    }

    @Override public String id() { return "newsapi"; }
    @Override public String keyHint() { return "NEWSAPI_KEY"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }

    @Override
    public List<RawArticle> fetchTopHeadlines(String category, String country, String language, int limit) {
        // NewsAPI's top-headlines endpoint filters by country only; language is not supported there.
        URI uri = UriComponentsBuilder.fromUriString("https://newsapi.org/v2/top-headlines")
                .queryParam("category", category)
                .queryParam("country", country)
                .queryParam("pageSize", Math.min(limit, 100))
                .build().toUri();
        JsonNode root;
        try {
            root = http.get().uri(uri).header("X-Api-Key", apiKey).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ProviderException("NewsAPI request failed: " + e.getMessage(), e);
        }
        if (root == null || !"ok".equals(Json.text(root, "status"))) {
            throw new ProviderException("NewsAPI returned an error: "
                    + (root == null ? "empty response" : Json.text(root, "message")));
        }
        List<RawArticle> out = new ArrayList<>();
        for (JsonNode a : root.path("articles")) {
            String url = Json.text(a, "url");
            String title = Json.text(a, "title");
            if (url == null || title == null || title.equals("[Removed]")) continue;
            String content = Json.text(a, "content");
            if (content != null) content = content.replaceAll("\\s*\\[\\+\\d+ chars]$", "");
            out.add(new RawArticle(url, title, Json.text(a, "description"), content,
                    Json.text(a.path("source"), "name"), Json.text(a, "author"),
                    Json.text(a, "urlToImage"), Json.instant(a, "publishedAt")));
        }
        return out;
    }
}
