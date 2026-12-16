package com.example.newsapp.provider;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;

/** https://newsdata.io — latest news endpoint. The key is sent as the "apikey" query parameter. */
@Component
public class NewsDataProvider implements NewsProvider {

    private static final DateTimeFormatter PUB_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final RestClient http;
    private final String apiKey;
    private final String language;

    public NewsDataProvider(RestClient http,
                            @Value("${app.news.newsdata.api-key:}") String apiKey,
                            @Value("${app.news.newsdata.language:en}") String language) {
        this.http = http;
        this.apiKey = apiKey;
        this.language = language;
    }

    @Override public String id() { return "newsdata"; }
    @Override public String keyHint() { return "NEWSDATA_KEY"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }

    @Override
    public List<RawArticle> fetchTopHeadlines(String category, int limit) {
        // NewsData has no "general" category; its equivalent is "top".
        String cat = "general".equals(category) ? "top" : category;
        URI uri = UriComponentsBuilder.fromUriString("https://newsdata.io/api/1/latest")
                .queryParam("apikey", apiKey)
                .queryParam("category", cat)
                .queryParam("language", language)
                .build().toUri();
        JsonNode root;
        try {
            root = http.get().uri(uri).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ProviderException("NewsData request failed: " + e.getMessage(), e);
        }
        if (root == null || !"success".equals(Json.text(root, "status"))) {
            throw new ProviderException("NewsData returned an error: " + (root == null ? "empty response" : root));
        }
        List<RawArticle> out = new ArrayList<>();
        for (JsonNode a : root.path("results")) {
            String url = Json.text(a, "link");
            String title = Json.text(a, "title");
            if (url == null || title == null) continue;
            String content = Json.text(a, "content");
            if (content != null && content.toUpperCase().contains("ONLY AVAILABLE IN PAID PLANS")) content = null;
            String author = a.path("creator").isArray() && a.path("creator").size() > 0
                    ? Json.text(a.path("creator"), "0") : null;
            out.add(new RawArticle(url, title, Json.text(a, "description"), content,
                    Json.text(a, "source_name"), author, Json.text(a, "image_url"), parseDate(Json.text(a, "pubDate"))));
            if (out.size() >= limit) break;
        }
        return out;
    }

    /** NewsData returns "2026-12-16 10:30:00" in UTC. */
    private static Instant parseDate(String s) {
        if (s == null) return null;
        try {
            return LocalDateTime.parse(s, PUB_DATE).toInstant(ZoneOffset.UTC);
        } catch (Exception e) {
            return null;
        }
    }
}