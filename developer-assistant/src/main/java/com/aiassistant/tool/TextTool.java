package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Naming-convention conversion for identifiers.
 */
@Component
public class TextTool {

    private static final int MAX_INPUT_CHARS = 2_000;

    @Tool("Converts an identifier or phrase to another naming style. Styles: "
            + "camel (myVariableName), pascal (MyClassName), snake "
            + "(my_variable_name), kebab (my-variable-name), constant "
            + "(MY_CONSTANT_NAME), title (My Title Text), sentence, upper, "
            + "lower.")
    public String convertCase(
            @P("The text or identifier to convert") String text,
            @P("The target style: camel, pascal, snake, kebab, constant, title, sentence, upper or lower") String style) {

        if (text == null || text.isBlank()) {
            return "Error: the text is empty.";
        }

        if (text.length() > MAX_INPUT_CHARS) {
            return "Error: the text is too long.";
        }

        if (style == null || style.isBlank()) {
            return "Error: the style is required.";
        }

        String target = style.trim().toLowerCase(Locale.ROOT)
                .replace("_", "").replace("-", "").replace(" ", "")
                .replace("case", "");

        if (target.equals("upper") || target.equals("uppercase")) {
            return text.toUpperCase(Locale.ROOT);
        }

        if (target.equals("lower") || target.equals("lowercase")) {
            return text.toLowerCase(Locale.ROOT);
        }

        List<String> words = tokenize(text);

        if (words.isEmpty()) {
            return "Error: the text has no letters or digits.";
        }

        return switch (target) {
            case "camel" -> camel(words, false);
            case "pascal" -> camel(words, true);
            case "snake" -> String.join("_", lowerAll(words));
            case "kebab" -> String.join("-", lowerAll(words));
            case "constant", "screamingsnake", "uppersnake" ->
                    String.join("_", lowerAll(words)).toUpperCase(Locale.ROOT);
            case "title" -> String.join(" ", capitalizeAll(words));
            case "sentence" -> {
                List<String> lower = lowerAll(words);
                lower.set(0, capitalize(lower.get(0)));
                yield String.join(" ", lower);
            }
            default -> "Error: unknown style '" + style.trim() + "'. Use camel, "
                    + "pascal, snake, kebab, constant, title, sentence, upper "
                    + "or lower.";
        };
    }

    private List<String> tokenize(String text) {

        String spaced = text.trim()
                .replaceAll("(\\p{Ll}|\\p{N})(\\p{Lu})", "$1 $2")
                .replaceAll("(\\p{Lu}+)(\\p{Lu}\\p{Ll})", "$1 $2");

        List<String> words = new ArrayList<>();

        for (String word : spaced.split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                words.add(word);
            }
        }

        return words;
    }

    private String camel(List<String> words, boolean pascal) {

        StringBuilder result = new StringBuilder();

        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i).toLowerCase(Locale.ROOT);
            result.append(i == 0 && !pascal ? word : capitalize(word));
        }

        return result.toString();
    }

    private List<String> lowerAll(List<String> words) {
        List<String> result = new ArrayList<>();
        for (String word : words) {
            result.add(word.toLowerCase(Locale.ROOT));
        }
        return result;
    }

    private List<String> capitalizeAll(List<String> words) {
        List<String> result = new ArrayList<>();
        for (String word : words) {
            result.add(capitalize(word.toLowerCase(Locale.ROOT)));
        }
        return result;
    }

    private String capitalize(String word) {
        return word.isEmpty()
                ? word
                : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
    }
}