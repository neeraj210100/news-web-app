package com.example.newsapp.repo;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.example.newsapp.model.Article;

public interface ArticleRepository extends JpaRepository<Article, Long> {

    List<Article> findByCategoryOrderByPublishedAtDesc(String category, Pageable pageable);

    List<Article> findByUrlIn(Collection<String> urls);
}
