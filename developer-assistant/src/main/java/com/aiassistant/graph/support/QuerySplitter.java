package com.aiassistant.graph.support;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a question that asks several things into separate search queries,
 * for example "What are the payment terms and what is the refund policy?".
 */
public final class QuerySplitter {

    private static final int MAX_QUERIES = 3;

    private static final int MIN_WORDS = 3;

    private static final String SPLIT_REGEX =
            "(?<=\\?)\\s+|;\\s*|\\s+and\\s+(?=(?:what|how|why|when|where|who|which|is|are|does|do|can"
                    + "|list|explain|describe)\\b)";

    private QuerySplitter() {
    }

    /** The sub-queries, or an empty list when the question is not compound. */
    public static List<String> split(String question) {

        if (question == null || question.isBlank()) {
            return List.of();
        }

        List<String> parts = new ArrayList<>();

        for (String part : question.trim().split(SPLIT_REGEX)) {

            // "...terms? and what is the refund policy?" leaves a leading "and"
            String cleaned = part.trim().replaceFirst("(?i)^(?:and|also|plus|then)\\s+", "");

            if (cleaned.split("\\s+").length >= MIN_WORDS) {
                parts.add(cleaned);
            }
        }

        if (parts.size() < 2) {
            return List.of();
        }

        return parts.subList(0, Math.min(parts.size(), MAX_QUERIES));
    }
}