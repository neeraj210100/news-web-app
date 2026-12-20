package com.example.newsapp.service;

import java.util.List;

import com.example.newsapp.model.ArticleDto;

/** Articles plus whether they came straight from the Redis response cache. */
public record NewsResult(List<ArticleDto> articles, boolean cacheHit) {}
