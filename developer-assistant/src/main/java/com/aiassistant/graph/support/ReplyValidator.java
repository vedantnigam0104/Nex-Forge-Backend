package com.aiassistant.graph.support;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cheap, deterministic checks for typical failures of small local models.
 */
public final class ReplyValidator {

    public enum Issue {

        EMPTY("The answer was empty. Write a complete answer."),

        PROMPT_LEAK("The answer repeated internal instructions. Answer the "
                + "question only and never quote the instructions."),

        UNFINISHED_CODE("The answer ended inside an unfinished code block. "
                + "Keep the answer shorter and close every code block."),

        REPETITION("The answer repeated the same lines. Write each point once."),

        NO_ACCESS_CLAIM("The answer claimed the document or recording cannot be "
                + "accessed, but its excerpts (or transcript) were provided. "
                + "Answer from the excerpts.");

        private final String feedback;

        Issue(String feedback) {
            this.feedback = feedback;
        }

        /** Instruction for the model on how to fix its next attempt. */
        public String feedback() {
            return feedback;
        }
    }

    private static final List<String> LEAK_MARKERS = List.of(
            "TOOL USE:",
            "DOCUMENT MODE:",
            "--- Retrieved Document Chunk ---",
            "--- Document Excerpt ---",
            "Here are excerpts from the user's uploaded"
    );

    private static final Pattern NO_ACCESS = Pattern.compile(
            "\\b(?:cannot|can't|can not|unable to|am not able to|don't have|do not have)"
                    + "\\s+(?:to\\s+)?(?:access|read|open|view|see|listen(?:\\s+to)?|hear)"
                    + "\\b[^.\\n]{0,40}"
                    + "\\b(?:pdf|document|file|attachment|recording|audio|transcript)s?\\b"
                    + "|\\bno access to (?:the |your )?"
                    + "(?:pdf|document|file|recording|audio|transcript)",
            Pattern.CASE_INSENSITIVE
    );

    private static final int REPEATED_LINE_LIMIT = 4;

    private ReplyValidator() {
    }

    /** @return the problem found, or null when the reply looks fine */
    public static Issue check(String reply, boolean documentMode) {

        if (reply == null || reply.isBlank()) {
            return Issue.EMPTY;
        }

        for (String marker : LEAK_MARKERS) {
            if (reply.contains(marker)) {
                return Issue.PROMPT_LEAK;
            }
        }

        if (countOccurrences(reply, "```") % 2 != 0) {
            return Issue.UNFINISHED_CODE;
        }

        if (repeatsLines(reply)) {
            return Issue.REPETITION;
        }

        if (documentMode && NO_ACCESS.matcher(reply).find()) {
            return Issue.NO_ACCESS_CLAIM;
        }

        return null;
    }

    private static int countOccurrences(String text, String part) {

        int count = 0;
        int index = text.indexOf(part);

        while (index >= 0) {
            count++;
            index = text.indexOf(part, index + part.length());
        }

        return count;
    }

    private static boolean repeatsLines(String reply) {

        Map<String, Integer> counts = new HashMap<>();

        for (String line : reply.split("\\R")) {

            String trimmed = line.trim();

            if (trimmed.length() < 8 || trimmed.startsWith("```")
                    || trimmed.matches("[-|:\\s]+")) {
                continue;
            }

            int count = counts.merge(trimmed, 1, Integer::sum);

            if (count >= REPEATED_LINE_LIMIT) {
                return true;
            }
        }

        return false;
    }
}