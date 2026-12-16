package com.example.newsapp.provider;

import java.time.Instant;

import com.fasterxml.jackson.databind.JsonNode;

final class Json {
    private Json() {}

    /** Text value of a field, or null when missing / null / blank. */
    static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        String s = v.asText();
        return s == null || s.isBlank() ? null : s.trim();
    }

    static Instant instant(JsonNode node, String field) {
        String s = text(node, field);
        if (s == null) return null;
        try {
            return Instant.parse(s);
        } catch (Exception e) {
            return null;
        }
    }
}
