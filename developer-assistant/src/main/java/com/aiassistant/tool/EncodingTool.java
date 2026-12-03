package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Encoding, hashing and identifier utilities.
 */
@Component
public class EncodingTool {

    private static final int MAX_INPUT_CHARS = 20_000;

    @Tool("Encodes text to Base64 or decodes Base64 back to text.")
    public String base64(
            @P("The text to encode, or the Base64 string to decode") String text,
            @P("Either encode or decode") String mode) {

        String error = validate(text, mode);

        if (error != null) {
            return error;
        }

        if (isEncode(mode)) {
            return Base64.getEncoder()
                    .encodeToString(text.getBytes(StandardCharsets.UTF_8));
        }

        byte[] bytes;

        try {
            bytes = Base64.getDecoder().decode(text.trim());
        } catch (IllegalArgumentException ex) {
            try {
                bytes = Base64.getUrlDecoder().decode(text.trim());
            } catch (IllegalArgumentException second) {
                return "Error: this is not valid Base64.";
            }
        }

        try {
            CharBuffer decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return decoded.toString();
        } catch (CharacterCodingException ex) {
            return "Error: the decoded data is binary, not UTF-8 text.";
        }
    }

    @Tool("Percent-encodes text for use in a URL (like JavaScript's "
            + "encodeURIComponent) or decodes a percent-encoded string.")
    public String urlCodec(
            @P("The text to encode, or the percent-encoded string to decode") String text,
            @P("Either encode or decode") String mode) {

        String error = validate(text, mode);

        if (error != null) {
            return error;
        }

        if (isEncode(mode)) {
            return URLEncoder.encode(text, StandardCharsets.UTF_8)
                    .replace("+", "%20")
                    .replace("%7E", "~")
                    .replace("%21", "!")
                    .replace("%27", "'")
                    .replace("%28", "(")
                    .replace("%29", ")");
        }

        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return "Error: this is not a valid percent-encoded string.";
        }
    }

    @Tool("Computes a hash (checksum) of text. Supported algorithms: MD5, "
            + "SHA-1, SHA-256, SHA-384, SHA-512. Returns lowercase hex.")
    public String hashText(
            @P("The text to hash") String text,
            @P("The algorithm, for example SHA-256") String algorithm) {

        if (text == null) {
            return "Error: the text is empty.";
        }

        if (text.length() > MAX_INPUT_CHARS) {
            return "Error: the text is too long.";
        }

        String normalized = normalizeAlgorithm(algorithm);

        if (normalized == null) {
            return "Error: unsupported algorithm. Use MD5, SHA-1, SHA-256, "
                    + "SHA-384 or SHA-512.";
        }

        try {
            byte[] digest = MessageDigest.getInstance(normalized)
                    .digest(text.getBytes(StandardCharsets.UTF_8));

            String note = normalized.equals("MD5") || normalized.equals("SHA-1")
                    ? " (not secure for passwords or signatures)"
                    : "";

            return normalized + ": " + HexFormat.of().formatHex(digest) + note;

        } catch (NoSuchAlgorithmException ex) {
            return "Error: this algorithm is not available on the server.";
        }
    }

    @Tool("Generates random version 4 UUIDs.")
    public String generateUuid(
            @P("How many UUIDs to generate, 1 to 10") int count) {

        int amount = Math.max(1, Math.min(count, 10));

        StringBuilder result = new StringBuilder();

        for (int i = 0; i < amount; i++) {
            if (i > 0) {
                result.append('\n');
            }
            result.append(UUID.randomUUID());
        }

        return result.toString();
    }

    // ----------------------------------------------------------- helpers

    private String validate(String text, String mode) {

        if (text == null || text.isEmpty()) {
            return "Error: the text is empty.";
        }

        if (text.length() > MAX_INPUT_CHARS) {
            return "Error: the text is too long.";
        }

        if (mode == null) {
            return "Error: the mode must be 'encode' or 'decode'.";
        }

        String lower = mode.trim().toLowerCase(Locale.ROOT);

        if (!lower.startsWith("enc") && !lower.startsWith("dec")) {
            return "Error: the mode must be 'encode' or 'decode'.";
        }

        return null;
    }

    private boolean isEncode(String mode) {
        return mode.trim().toLowerCase(Locale.ROOT).startsWith("enc");
    }

    private String normalizeAlgorithm(String algorithm) {

        if (algorithm == null || algorithm.isBlank()) {
            return "SHA-256";
        }

        return switch (algorithm.trim().toUpperCase(Locale.ROOT)
                .replace("-", "").replace("_", "").replace(" ", "")) {
            case "MD5" -> "MD5";
            case "SHA1" -> "SHA-1";
            case "SHA256" -> "SHA-256";
            case "SHA384" -> "SHA-384";
            case "SHA512" -> "SHA-512";
            default -> null;
        };
    }
}