package com.aiassistant.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which tool groups are worth offering for a message.
 *
 * Offering every tool on every request makes a small model slower and worse
 * at choosing. A message that matches no group goes to the fast chat model
 * with no tools. When a group matches, the tool model gets only the tools of
 * the matching groups and decides by itself whether to call one or answer
 * directly.
 */
@Component
public class ToolRouter {

    private static final Logger log = LoggerFactory.getLogger(ToolRouter.class);

    private static final int MAX_ANALYZED_CHARS = 4_000;

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.DOTALL;

    private static final Map<ToolGroup, Pattern> PATTERNS = new EnumMap<>(ToolGroup.class);

    static {
        PATTERNS.put(ToolGroup.MATH, Pattern.compile(
                "\\d\\s*[+*/^%×÷]\\s*\\d"
                        + "|\\d\\s+-\\s+\\d"
                        + "|\\d\\s*x\\s*\\d"
                        + "|\\d\\s*%"
                        + "|\\b(?:calculate|compute|calculator)\\b(?=.*\\d)"
                        + "|\\b(?:sqrt|square root|squared|cubed|percent(?:age)?)\\b"
                        + "|\\b(?:sum|product|average|mean) of\\s+-?\\d"
                        + "|\\b(?:multiply|divide|subtract|add)\\s+-?\\d"
                        + "|\\bhow many (?:bytes|kilobytes|megabytes|gigabytes|terabytes|kb|mb|gb|tb|kib|mib|gib"
                        + "|bits|seconds|minutes|hours|days|weeks|milliseconds|ms|meters|metres|kilometers|km"
                        + "|miles|feet|inches|grams|kilograms|kg|pounds|lbs|ounces)\\b"
                        + "|(?<![\\d.])\\d+(?:\\.\\d+)?\\s*(?:kb|mb|gb|tb|kib|mib|gib|ms|km|kg|lbs?|°\\s*[cf])\\b"
                        + "|\\b(?:celsius|fahrenheit|kelvin)\\b"
                        + "|\\b(?:to|in|into|as)\\s+(?:hex|hexadecimal|binary|octal)\\b"
                        + "|\\b(?:hex|hexadecimal|binary|octal)\\s+(?:of|value|representation|number)\\b"
                        + "|\\bin\\s+base\\s+\\d", FLAGS));

        PATTERNS.put(ToolGroup.DATE_TIME, Pattern.compile(
                "\\bwhat(?:'s|\\s+is)\\s+(?:the\\s+)?(?:current\\s+|today'?s\\s+)?(?:date|time|day)\\b"
                        + "|\\b(?:current|today'?s)\\s+(?:date|time|datetime|day)\\b"
                        + "|\\b(?:date|time)\\s+(?:today|now)\\b"
                        + "|\\bwhat day of the week\\b"
                        + "|\\b(?:unix|epoch)\\b"
                        + "|\\b(?:convert|translate|decode|readable)\\b.*\\btimestamp\\b"
                        + "|\\btimestamp\\b.*\\b(?:to|into)\\s+(?:a\\s+)?(?:date|time|human|readable|iso)\\b"
                        + "|\\btime ?zones?\\b"
                        + "|\\b(?:utc|gmt)\\b"
                        + "|\\bdays?\\s+(?:between|until|since|left|ago)\\b"
                        + "|\\bhow many (?:days|weeks|months|years)\\b"
                        + "|\\b\\d{4}-\\d{2}-\\d{2}\\b"
                        + "|\\b\\d{10}(?:\\d{3})?\\b", FLAGS));

        PATTERNS.put(ToolGroup.ENCODING, Pattern.compile(
                "\\b(?:base[- ]?64|md5|sha[- ]?(?:1|224|256|384|512)|checksum|uuids?|guids?)\\b"
                        + "|\\burl[- ]?(?:encode|decode|encoding|decoding|encoded|decoded)\\b"
                        + "|\\bpercent[- ]?encod\\w*"
                        + "|\\b(?:encode|decode)\\s+(?:this|the following|it|my|a|the)\\b"
                        + "|\\bhash\\s+(?:of|for|this|the following)\\b"
                        + "|\\b(?:compute|calculate|generate|give me|get)\\s+(?:the\\s+|a\\s+)?(?:\\w+\\s+)?hash\\b",
                FLAGS));

        PATTERNS.put(ToolGroup.JSON, Pattern.compile(
                "\\bjson\\b.{0,60}\\b(?:pretty|prettify|beautify|format|minify|minified|validate|valid|lint|indent|fix)\\w*"
                        + "|\\b(?:pretty|prettify|beautify|format|minify|validate|lint|fix|check)\\w*\\b.{0,60}\\bjson\\b"
                        + "|\\{\\s*\"[^\"\\n]{1,100}\"\\s*:", FLAGS));

        PATTERNS.put(ToolGroup.REGEX, Pattern.compile(
                "\\b(?:regex|regexp|regexes|regular expressions?)\\b", FLAGS));

        PATTERNS.put(ToolGroup.CRON, Pattern.compile(
                "\\bcron(?:tab)?\\b"
                        + "|\\bnext (?:runs?|executions?)\\b", FLAGS));

        PATTERNS.put(ToolGroup.NETWORK, Pattern.compile(
                "\\b(?:cidr|subnet(?:\\s+mask)?|netmask|network address|broadcast address|ip range|usable hosts?)\\b"
                        + "|\\b\\d{1,3}(?:\\.\\d{1,3}){3}/\\d{1,2}\\b"
                        + "|\\bhttp\\s+(?:status\\s+)?(?:code\\s+)?[1-5]\\d{2}\\b"
                        + "|\\b(?:status code|http status|http error)\\b"
                        + "|\\bwhat does (?:a |an )?(?:http )?[1-5]\\d{2}\\b"
                        + "|\\b[1-5]\\d{2}\\s+(?:error|status)\\b"
                        + "|\\b(?:error|status)\\s+(?:code\\s+)?[1-5]\\d{2}\\b", FLAGS));

        PATTERNS.put(ToolGroup.TEXT, Pattern.compile(
                "\\b(?:camel\\s?case|pascal\\s?case|snake[_ ]?case|kebab[- ]?case|screaming[_ ]snake"
                        + "|upper[_ ]snake|title\\s?case|sentence\\s?case|constant\\s?case)\\b"
                        + "|\\bconvert\\b.{0,60}\\b(?:upper|lower)\\s?case\\b"
                        + "|\\bto\\s+(?:upper|lower)\\s?case\\b", FLAGS));
    }

    // Five space separated cron fields. A match only counts if it contains
    // a "*" (checked in code, a lookahead here would be slow on long text).
    private static final Pattern CRON_FIELDS = Pattern.compile(
            "(?<![\\w/*])(?:[\\d*/,\\-]+\\s+){4}[\\d*/,\\-]+(?![\\w/*])");

    private final boolean enabled;

    public ToolRouter(@Value("${tools.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public ToolSelection select(String message) {

        if (!enabled || message == null || message.isBlank()) {
            return ToolSelection.none();
        }

        String text = message.length() > MAX_ANALYZED_CHARS
                ? message.substring(0, MAX_ANALYZED_CHARS)
                : message;

        List<ToolGroup> groups = new ArrayList<>();

        for (Map.Entry<ToolGroup, Pattern> entry : PATTERNS.entrySet()) {
            if (entry.getValue().matcher(text).find()) {
                groups.add(entry.getKey());
            }
        }

        if (!groups.contains(ToolGroup.CRON) && looksLikeCron(text)) {
            groups.add(ToolGroup.CRON);
        }

        if (!groups.isEmpty()) {
            log.info("Tool router offered groups {}", groups);
        }

        return new ToolSelection(List.copyOf(groups));
    }

    private boolean looksLikeCron(String text) {

        Matcher matcher = CRON_FIELDS.matcher(text);

        while (matcher.find()) {
            if (matcher.group().indexOf('*') >= 0) {
                return true;
            }
        }

        return false;
    }
}