package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Validates, pretty-prints and minifies JSON (strict RFC 8259 syntax).
 */
@Component
public class JsonTool {

    private static final int MAX_INPUT_CHARS = 100_000;

    private static final int MAX_DEPTH = 100;

    @Tool("Validates JSON and returns it pretty-printed or minified. If the "
            + "JSON is invalid it returns the exact error with the line and "
            + "column.")
    public String formatJson(
            @P("The JSON text") String json,
            @P("Either pretty or minify") String mode) {

        if (json == null || json.isBlank()) {
            return "Error: the JSON is empty.";
        }

        if (json.length() > MAX_INPUT_CHARS) {
            return "Error: the JSON is too long.";
        }

        boolean pretty = mode == null
                || !mode.trim().toLowerCase(Locale.ROOT).startsWith("min");

        try {
            return new Formatter(json, pretty).format();
        } catch (IllegalArgumentException ex) {
            return "Invalid JSON: " + ex.getMessage();
        }
    }

    private static final class Formatter {

        private final String src;

        private final boolean pretty;

        private final StringBuilder out = new StringBuilder();

        private int pos;

        Formatter(String src, boolean pretty) {
            this.src = src;
            this.pretty = pretty;
        }

        String format() {

            skipWhitespace();
            parseValue(0);
            skipWhitespace();

            if (pos < src.length()) {
                throw error("Unexpected content after the JSON value");
            }

            return out.toString();
        }

        private void parseValue(int depth) {

            if (depth > MAX_DEPTH) {
                throw error("The JSON is nested too deeply");
            }

            if (pos >= src.length()) {
                throw error("Unexpected end of input");
            }

            char c = src.charAt(pos);

            if (c == '{') {
                parseObject(depth);
            } else if (c == '[') {
                parseArray(depth);
            } else if (c == '"') {
                parseString();
            } else if (c == '-' || (c >= '0' && c <= '9')) {
                parseNumber();
            } else if (src.startsWith("true", pos)) {
                copyLiteral("true");
            } else if (src.startsWith("false", pos)) {
                copyLiteral("false");
            } else if (src.startsWith("null", pos)) {
                copyLiteral("null");
            } else {
                throw error("Unexpected character '" + c + "'");
            }
        }

        private void parseObject(int depth) {

            out.append('{');
            pos++;
            skipWhitespace();

            if (peek() == '}') {
                pos++;
                out.append('}');
                return;
            }

            newline(depth + 1);

            while (true) {
                skipWhitespace();

                if (peek() != '"') {
                    throw error("Expected a string key");
                }

                parseString();
                skipWhitespace();

                if (peek() != ':') {
                    throw error("Expected ':' after the key");
                }

                pos++;
                out.append(pretty ? ": " : ":");
                skipWhitespace();
                parseValue(depth + 1);
                skipWhitespace();

                char c = peek();

                if (c == ',') {
                    pos++;
                    out.append(',');
                    newline(depth + 1);
                } else if (c == '}') {
                    pos++;
                    newline(depth);
                    out.append('}');
                    return;
                } else {
                    throw error("Expected ',' or '}'");
                }
            }
        }

        private void parseArray(int depth) {

            out.append('[');
            pos++;
            skipWhitespace();

            if (peek() == ']') {
                pos++;
                out.append(']');
                return;
            }

            newline(depth + 1);

            while (true) {
                skipWhitespace();
                parseValue(depth + 1);
                skipWhitespace();

                char c = peek();

                if (c == ',') {
                    pos++;
                    out.append(',');
                    newline(depth + 1);
                } else if (c == ']') {
                    pos++;
                    newline(depth);
                    out.append(']');
                    return;
                } else {
                    throw error("Expected ',' or ']'");
                }
            }
        }

        private void parseString() {

            int start = pos;
            pos++; // opening quote

            while (true) {
                if (pos >= src.length()) {
                    throw error("Unterminated string");
                }

                char c = src.charAt(pos);

                if (c == '"') {
                    pos++;
                    out.append(src, start, pos);
                    return;
                }

                if (c < 0x20) {
                    throw error("Control character in string");
                }

                if (c == '\\') {
                    pos++;

                    if (pos >= src.length()) {
                        throw error("Unterminated string");
                    }

                    char escaped = src.charAt(pos);

                    if ("\"\\/bfnrt".indexOf(escaped) >= 0) {
                        pos++;
                    } else if (escaped == 'u') {
                        for (int i = 1; i <= 4; i++) {
                            if (pos + i >= src.length()
                                    || Character.digit(src.charAt(pos + i), 16) < 0) {
                                throw error("Invalid unicode escape");
                            }
                        }
                        pos += 5;
                    } else {
                        throw error("Invalid escape '\\" + escaped + "'");
                    }
                } else {
                    pos++;
                }
            }
        }

        private void parseNumber() {

            int start = pos;

            if (src.charAt(pos) == '-') {
                pos++;
            }

            if (pos >= src.length() || !isDigit(src.charAt(pos))) {
                throw error("Invalid number");
            }

            if (src.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < src.length() && isDigit(src.charAt(pos))) {
                    pos++;
                }
            }

            if (pos < src.length() && src.charAt(pos) == '.') {
                pos++;
                if (pos >= src.length() || !isDigit(src.charAt(pos))) {
                    throw error("Invalid number");
                }
                while (pos < src.length() && isDigit(src.charAt(pos))) {
                    pos++;
                }
            }

            if (pos < src.length()
                    && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
                pos++;
                if (pos < src.length()
                        && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) {
                    pos++;
                }
                if (pos >= src.length() || !isDigit(src.charAt(pos))) {
                    throw error("Invalid number");
                }
                while (pos < src.length() && isDigit(src.charAt(pos))) {
                    pos++;
                }
            }

            out.append(src, start, pos);
        }

        private void copyLiteral(String literal) {
            pos += literal.length();
            out.append(literal);
        }

        private boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private char peek() {
            return pos < src.length() ? src.charAt(pos) : '\0';
        }

        private void skipWhitespace() {
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    return;
                }
            }
        }

        private void newline(int depth) {
            if (pretty) {
                out.append('\n');
                out.append("  ".repeat(depth));
            }
        }

        private IllegalArgumentException error(String message) {

            int line = 1;
            int column = 1;

            for (int i = 0; i < Math.min(pos, src.length()); i++) {
                if (src.charAt(i) == '\n') {
                    line++;
                    column = 1;
                } else {
                    column++;
                }
            }

            return new IllegalArgumentException(
                    message + " at line " + line + ", column " + column);
        }
    }
}