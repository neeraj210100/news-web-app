//package com.example.newsapp.model;
//
//import java.time.Instant;
//
//import jakarta.persistence.Column;
//import jakarta.persistence.Entity;
//import jakarta.persistence.GeneratedValue;
//import jakarta.persistence.GenerationType;
//import jakarta.persistence.Id;
//import jakarta.persistence.Table;
//import jakarta.persistence.UniqueConstraint;
//
///**
// * A stored article: the original metadata + media reference + the AI summary.
// */
//@Entity
//@Table(name = "articles",
//        uniqueConstraints = @UniqueConstraint(name = "uk_article_url_segment",
//                columnNames = {"url", "country_code", "language_code"}))
//public class Article {
//
//    @Id
//    @GeneratedValue(strategy = GenerationType.IDENTITY)
//    private Long id;
//
//    @Column(nullable = false, length = 1024)
//    private String url;
//
//    @Column(nullable = false, length = 1000)
//    private String title;
//
//    @Column(length = 2000)
//    private String description;
//
//    /** AI generated short summary (or a trimmed description when AI was unavailable). */
//    @Column(length = 2000)
//    private String summary;
//
//    // ---- metadata ----
//    @Column(length = 255)
//    private String sourceName;
//    @Column(length = 255)
//    private String author;
//    @Column(nullable = false, length = 50)
//    private String category;
//    /** Edition this article was fetched for (lower-case ISO codes). */
//    @Column(name = "country_code", length = 8)
//    private String country;
//    @Column(name = "language_code", length = 8)
//    private String language;
//    private Instant publishedAt;
//
//    // ---- media ----
//    @Column(length = 1024)
//    private String imageUrl;
//
//    // ---- provenance ----
//    @Column(length = 50)
//    private String newsProvider;
//    /** Which AI produced the summary, or "fallback". */
//    @Column(length = 50)
//    private String aiProvider;
//    @Column(nullable = false)
//    private Instant fetchedAt;
//
//    public Long getId() { return id; }
//    public String getUrl() { return url; }
//    public void setUrl(String url) { this.url = url; }
//    public String getTitle() { return title; }
//    public void setTitle(String title) { this.title = title; }
//    public String getDescription() { return description; }
//    public void setDescription(String description) { this.description = description; }
//    public String getSummary() { return summary; }
//    public void setSummary(String summary) { this.summary = summary; }
//    public String getSourceName() { return sourceName; }
//    public void setSourceName(String sourceName) { this.sourceName = sourceName; }
//    public String getAuthor() { return author; }
//    public void setAuthor(String author) { this.author = author; }
//    public String getCategory() { return category; }
//    public void setCategory(String category) { this.category = category; }
//    public String getCountry() { return country; }
//    public void setCountry(String country) { this.country = country; }
//    public String getLanguage() { return language; }
//    public void setLanguage(String language) { this.language = language; }
//    public Instant getPublishedAt() { return publishedAt; }
//    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
//    public String getImageUrl() { return imageUrl; }
//    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
//    public String getNewsProvider() { return newsProvider; }
//    public void setNewsProvider(String newsProvider) { this.newsProvider = newsProvider; }
//    public String getAiProvider() { return aiProvider; }
//    public void setAiProvider(String aiProvider) { this.aiProvider = aiProvider; }
//    public Instant getFetchedAt() { return fetchedAt; }
//    public void setFetchedAt(Instant fetchedAt) { this.fetchedAt = fetchedAt; }
//}
