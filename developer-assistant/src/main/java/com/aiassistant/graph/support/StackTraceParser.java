package com.aiassistant.graph.support;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts the key facts of a Java stack trace so the debugging agent does
 * not have to find them in a wall of text.
 */
public final class StackTraceParser {

    private static final Pattern EXCEPTION = Pattern.compile(
            "((?:[a-z_][\\w]*\\.)+[A-Z][\\w$]*(?:Exception|Error))(?::[ \\t]*([^\\n]*))?");

    private static final Pattern FRAME = Pattern.compile(
            "\\bat\\s+([\\w.$<>]+)\\(([\\w]+\\.java):(\\d+)\\)");

    private static final List<String> LIBRARY_PREFIXES = List.of(
            "java.", "javax.", "jakarta.", "jdk.", "sun.", "com.sun.",
            "org.springframework.", "org.apache.", "org.hibernate.",
            "org.junit.", "io.netty.");

    private StackTraceParser() {
    }

    /** A short summary, or an empty string when no exception is found. */
    public static String summarize(String text) {

        if (text == null || text.isBlank()) {
            return "";
        }

        List<String[]> exceptions = new ArrayList<>();
        Matcher exceptionMatcher = EXCEPTION.matcher(text);

        while (exceptionMatcher.find()) {
            exceptions.add(new String[]{
                    exceptionMatcher.group(1),
                    exceptionMatcher.group(2) == null ? "" : exceptionMatcher.group(2).trim()
            });
        }

        if (exceptions.isEmpty()) {
            return "";
        }

        String[] top = exceptions.get(0);
        String[] root = exceptions.get(exceptions.size() - 1);

        StringBuilder summary = new StringBuilder("Parsed stack trace:\n");
        summary.append("- Exception: ").append(top[0]).append('\n');

        if (!top[1].isEmpty()) {
            summary.append("- Message: ").append(top[1]).append('\n');
        }

        if (exceptions.size() > 1 && !root[0].equals(top[0])) {
            summary.append("- Root cause: ").append(root[0]);
            if (!root[1].isEmpty()) {
                summary.append(": ").append(root[1]);
            }
            summary.append('\n');
        }

        Matcher frameMatcher = FRAME.matcher(text);

        while (frameMatcher.find()) {
            String method = frameMatcher.group(1);

            if (isApplicationCode(method)) {
                summary.append("- First application frame: ").append(method)
                        .append(" (").append(frameMatcher.group(2)).append(':')
                        .append(frameMatcher.group(3)).append(")\n");
                break;
            }
        }

        return summary.toString().trim();
    }

    private static boolean isApplicationCode(String method) {

        for (String prefix : LIBRARY_PREFIXES) {
            if (method.startsWith(prefix)) {
                return false;
            }
        }

        return true;
    }
}