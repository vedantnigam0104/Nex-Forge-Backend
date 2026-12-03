package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Tests a Java regular expression against text.
 */
@Component
public class RegexTool {

    private static final int MAX_PATTERN_CHARS = 500;

    private static final int MAX_TEXT_CHARS = 10_000;

    private static final int MAX_MATCHES = 20;

    private static final long TIMEOUT_MILLIS = 1_000;

    @Tool("Tests a Java regular expression against some text and lists every "
            + "match with its position and capture groups. Also says whether "
            + "the whole text matches.")
    public String testRegex(
            @P("The regular expression, without surrounding slashes") String pattern,
            @P("The text to test the expression against") String text,
            @P("Optional flags: i (ignore case), m (multiline), s (dot matches newline). Use an empty string for none") String flags) {

        if (pattern == null || pattern.isEmpty()) {
            return "Error: the pattern is empty.";
        }

        if (text == null) {
            return "Error: the text is empty.";
        }

        if (pattern.length() > MAX_PATTERN_CHARS) {
            return "Error: the pattern is too long.";
        }

        if (text.length() > MAX_TEXT_CHARS) {
            return "Error: the text is too long.";
        }

        try {
            Pattern compiled = Pattern.compile(pattern, parseFlags(flags));

            long deadline = System.nanoTime() + TIMEOUT_MILLIS * 1_000_000L;
            Matcher matcher = compiled.matcher(new DeadlineText(text, deadline));

            StringBuilder result = new StringBuilder();

            boolean fullMatch = compiled
                    .matcher(new DeadlineText(text, deadline))
                    .matches();

            int count = 0;
            StringBuilder matches = new StringBuilder();

            while (matcher.find()) {
                count++;

                if (count <= MAX_MATCHES) {
                    matches.append("\n#").append(count)
                            .append(" [").append(matcher.start()).append(", ")
                            .append(matcher.end()).append("): \"")
                            .append(shorten(matcher.group())).append('"');

                    for (int g = 1; g <= matcher.groupCount(); g++) {
                        String group = matcher.group(g);
                        matches.append("\n    group ").append(g).append(": ")
                                .append(group == null
                                        ? "(no match)"
                                        : "\"" + shorten(group) + "\"");
                    }
                }
            }

            result.append("Pattern: ").append(pattern).append('\n');
            result.append("Whole text matches: ").append(fullMatch ? "yes" : "no").append('\n');
            result.append("Matches found: ").append(count);

            if (count > MAX_MATCHES) {
                result.append(" (showing the first ").append(MAX_MATCHES).append(')');
            }

            result.append(matches);

            return result.toString();

        } catch (PatternSyntaxException ex) {
            return "Error: invalid regular expression - " + ex.getDescription()
                    + " near index " + ex.getIndex() + ".";
        } catch (RegexTimeoutException ex) {
            return "Error: the regular expression took too long to run. It "
                    + "may cause catastrophic backtracking.";
        }
    }

    private int parseFlags(String flags) {

        int result = 0;

        if (flags == null) {
            return result;
        }

        for (char c : flags.toLowerCase(Locale.ROOT).toCharArray()) {
            switch (c) {
                case 'i' -> result |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
                case 'm' -> result |= Pattern.MULTILINE;
                case 's' -> result |= Pattern.DOTALL;
                default -> {
                    // ignore unknown characters such as spaces or commas
                }
            }
        }

        return result;
    }

    private String shorten(String value) {
        return value.length() > 200 ? value.substring(0, 200) + "..." : value;
    }

    private static final class RegexTimeoutException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        RegexTimeoutException() {
            super("regex timeout");
        }
    }

    // Text wrapper that aborts a runaway match (catastrophic backtracking)
    private static final class DeadlineText implements CharSequence {

        private final CharSequence inner;

        private final long deadlineNanos;

        DeadlineText(CharSequence inner, long deadlineNanos) {
            this.inner = inner;
            this.deadlineNanos = deadlineNanos;
        }

        @Override
        public int length() {
            return inner.length();
        }

        @Override
        public char charAt(int index) {
            if (System.nanoTime() > deadlineNanos) {
                throw new RegexTimeoutException();
            }
            return inner.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new DeadlineText(inner.subSequence(start, end), deadlineNanos);
        }

        @Override
        public String toString() {
            return inner.toString();
        }
    }
}