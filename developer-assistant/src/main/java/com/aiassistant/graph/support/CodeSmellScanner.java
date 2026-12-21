package com.aiassistant.graph.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Quick static checks for common Java problems. The findings are hints for
 * the code review agent, not a replacement for a real analysis.
 */
public final class CodeSmellScanner {

    private static final Map<Pattern, String> RULES = new LinkedHashMap<>();

    static {
        rule("catch\\s*\\([^)]*\\)\\s*\\{\\s*\\}",
                "Empty catch block swallows the exception.");
        rule("\\.printStackTrace\\s*\\(",
                "Uses printStackTrace(); log the exception with a logger instead.");
        rule("System\\.(?:out|err)\\.print",
                "Prints with System.out/err; use a logger.");
        rule("\"[^\"\\n]*\"\\s*[!=]=|[!=]=\\s*\"[^\"\\n]*\"",
                "Compares strings with == or !=; use equals().");
        rule("@Autowired\\s+(?:private|protected)\\s+",
                "Field injection with @Autowired; prefer constructor injection.");
        rule("(?i)(?:password|passwd|secret|api[_-]?key|token)\\s*=\\s*\"[^\"]{3,}\"",
                "Possible hard-coded secret.");
        rule("(?i)\"\\s*(?:select|insert|update|delete)\\b[^\"]*\"\\s*\\+",
                "SQL built by string concatenation (SQL injection risk); use parameters.");
        rule("catch\\s*\\(\\s*(?:Exception|Throwable)\\s+\\w+\\s*\\)",
                "Catches Exception or Throwable too broadly.");
    }

    private CodeSmellScanner() {
    }

    private static void rule(String regex, String finding) {
        RULES.put(Pattern.compile(regex), finding);
    }

    /** The findings, or an empty string when nothing was found. */
    public static String scan(String text) {

        if (text == null || text.isBlank()) {
            return "";
        }

        List<String> findings = new ArrayList<>();

        for (Map.Entry<Pattern, String> rule : RULES.entrySet()) {
            if (rule.getKey().matcher(text).find()) {
                findings.add(rule.getValue());
            }
        }

        if (findings.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder(
                "Static scan findings (verify them before using them):");

        for (String finding : findings) {
            result.append("\n- ").append(finding);
        }

        return result.toString();
    }
}