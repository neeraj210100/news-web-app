package com.example.newsapp.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AppConfig implements WebMvcConfigurer {

    private final String[] origins;

    public AppConfig(@Value("${app.cors-origins}") String origins) {
        this.origins = origins.split("\\s*,\\s*");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(origins) // exact origins or patterns like https://*.pages.dev
                .allowedMethods("GET", "POST", "OPTIONS")
                .exposedHeaders("X-Cache");
    }

    /** Shared HTTP client for all news / AI providers, with sane timeouts. */
    @Bean
    public RestClient restClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(30_000);
        return RestClient.builder().requestFactory(factory).build();
    }

    /** Small pool so several articles are summarised in parallel. */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService summaryExecutor() {
        return Executors.newFixedThreadPool(6);
    }
}
