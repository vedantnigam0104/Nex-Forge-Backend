package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Parses a standard 5-field cron expression and lists its next run times.
 */
@Component
public class CronTool {

    private static final List<String> MONTH_NAMES = List.of(
            "JAN", "FEB", "MAR", "APR", "MAY", "JUN",
            "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");

    private static final List<String> DAY_NAMES = List.of(
            "SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT");

    private static final DateTimeFormatter RUN_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm (EEE) xxx", Locale.ENGLISH);

    // Enough to find a run on February 29th
    private static final int MAX_DAYS_AHEAD = 366 * 5;

    private final Clock clock;

    public CronTool() {
        this(Clock.systemUTC());
    }

    CronTool(Clock clock) {
        this.clock = clock;
    }

    @Tool("Explains a standard 5-field cron expression (minute hour "
            + "day-of-month month day-of-week) and lists its next run times. "
            + "Does not support the 6-field Spring format with seconds.")
    public String cronNextRuns(
            @P("The cron expression, for example 0 */6 * * *") String expression,
            @P("How many upcoming runs to list, 1 to 10") int count,
            @P("IANA timezone such as Asia/Kolkata. Use UTC if the user gave none") String timezone) {

        if (expression == null || expression.isBlank()) {
            return "Error: the cron expression is empty.";
        }

        String[] fields = expression.trim().split("\\s+");

        if (fields.length == 6) {
            return "Error: this looks like a 6-field expression with seconds. "
                    + "Only standard 5-field cron (minute hour day-of-month "
                    + "month day-of-week) is supported.";
        }

        if (fields.length != 5) {
            return "Error: a cron expression needs 5 fields (minute hour "
                    + "day-of-month month day-of-week) but has " + fields.length + ".";
        }

        try {
            TreeSet<Integer> minutes = parseField(fields[0], 0, 59, null, "minute");
            TreeSet<Integer> hours = parseField(fields[1], 0, 23, null, "hour");
            TreeSet<Integer> daysOfMonth = parseField(fields[2], 1, 31, null, "day-of-month");
            TreeSet<Integer> months = parseField(fields[3], 1, 12, MONTH_NAMES, "month");
            TreeSet<Integer> daysOfWeek = parseField(fields[4], 0, 7, DAY_NAMES, "day-of-week");

            // 7 means Sunday as well
            if (daysOfWeek.remove(7)) {
                daysOfWeek.add(0);
            }

            boolean domRestricted = !isWildcard(fields[2]);
            boolean dowRestricted = !isWildcard(fields[4]);

            ZoneId zone = resolveZone(timezone);
            int runs = Math.max(1, Math.min(count, 10));

            List<ZonedDateTime> upcoming = nextRuns(
                    minutes, hours, daysOfMonth, months, daysOfWeek,
                    domRestricted, dowRestricted, zone, runs);

            StringBuilder result = new StringBuilder();
            result.append("Cron expression: ").append(expression.trim()).append('\n');
            result.append("minute: ").append(describe(minutes, 0, 59, null)).append('\n');
            result.append("hour: ").append(describe(hours, 0, 23, null)).append('\n');
            result.append("day-of-month: ").append(describe(daysOfMonth, 1, 31, null)).append('\n');
            result.append("month: ").append(describe(months, 1, 12, MONTH_NAMES)).append('\n');
            result.append("day-of-week: ").append(describe(daysOfWeek, 0, 6, DAY_NAMES)).append('\n');

            if (domRestricted && dowRestricted) {
                result.append("Note: when both day-of-month and day-of-week are "
                        + "set, cron runs when EITHER matches.\n");
            }

            if (upcoming.isEmpty()) {
                result.append("This expression never runs within the next five years.");
            } else {
                result.append("Next ").append(upcoming.size()).append(" runs in ")
                        .append(zone).append(":");
                for (int i = 0; i < upcoming.size(); i++) {
                    result.append("\n").append(i + 1).append(". ")
                            .append(upcoming.get(i).format(RUN_FORMAT));
                }
            }

            return result.toString();

        } catch (IllegalArgumentException | DateTimeException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    // ----------------------------------------------------------- scheduling

    private List<ZonedDateTime> nextRuns(
            TreeSet<Integer> minutes,
            TreeSet<Integer> hours,
            TreeSet<Integer> daysOfMonth,
            TreeSet<Integer> months,
            TreeSet<Integer> daysOfWeek,
            boolean domRestricted,
            boolean dowRestricted,
            ZoneId zone,
            int count) {

        ZonedDateTime start = ZonedDateTime.now(clock.withZone(zone))
                .truncatedTo(ChronoUnit.MINUTES)
                .plusMinutes(1);

        List<ZonedDateTime> runs = new ArrayList<>();
        LocalDate date = start.toLocalDate();

        for (int day = 0; day < MAX_DAYS_AHEAD && runs.size() < count; day++) {

            if (months.contains(date.getMonthValue())
                    && dayMatches(date, daysOfMonth, daysOfWeek,
                    domRestricted, dowRestricted)) {

                for (int hour : hours) {
                    for (int minute : minutes) {
                        ZonedDateTime candidate = ZonedDateTime.of(
                                date, LocalTime.of(hour, minute), zone);

                        if (!candidate.isBefore(start) && runs.size() < count) {
                            runs.add(candidate);
                        }
                    }
                }
            }

            date = date.plusDays(1);
        }

        return runs;
    }

    private boolean dayMatches(
            LocalDate date,
            TreeSet<Integer> daysOfMonth,
            TreeSet<Integer> daysOfWeek,
            boolean domRestricted,
            boolean dowRestricted) {

        boolean domMatch = daysOfMonth.contains(date.getDayOfMonth());
        // Monday=1 ... Sunday=7  ->  Sunday=0
        boolean dowMatch = daysOfWeek.contains(date.getDayOfWeek().getValue() % 7);

        if (domRestricted && dowRestricted) {
            return domMatch || dowMatch;
        }

        return domMatch && dowMatch;
    }

    // ------------------------------------------------------------- parsing

    private boolean isWildcard(String field) {
        return field.startsWith("*") || field.equals("?");
    }

    private TreeSet<Integer> parseField(
            String field,
            int min,
            int max,
            List<String> names,
            String label) {

        TreeSet<Integer> values = new TreeSet<>();

        for (String part : field.split(",")) {

            if (part.isEmpty()) {
                throw new IllegalArgumentException(
                        "The " + label + " field has an empty entry.");
            }

            String[] stepSplit = part.split("/", -1);

            if (stepSplit.length > 2) {
                throw new IllegalArgumentException(
                        "Invalid step in the " + label + " field: '" + part + "'.");
            }

            int step = 1;

            if (stepSplit.length == 2) {
                step = parseNumber(stepSplit[1], null, label);
                if (step < 1) {
                    throw new IllegalArgumentException(
                            "The step in the " + label + " field must be at least 1.");
                }
            }

            String range = stepSplit[0];
            int start;
            int end;

            if (range.equals("*") || range.equals("?")) {
                start = min;
                end = max;
            } else if (range.contains("-")) {
                String[] bounds = range.split("-", -1);
                if (bounds.length != 2) {
                    throw new IllegalArgumentException(
                            "Invalid range in the " + label + " field: '" + range + "'.");
                }
                start = parseNumber(bounds[0], names, label);
                end = parseNumber(bounds[1], names, label);
            } else {
                start = parseNumber(range, names, label);
                end = stepSplit.length == 2 ? max : start;
            }

            if (start < min || end > max || start > end) {
                throw new IllegalArgumentException(
                        "The " + label + " field value '" + part + "' is outside "
                                + min + "-" + max + ".");
            }

            for (int value = start; value <= end; value += step) {
                values.add(value);
            }
        }

        return values;
    }

    private int parseNumber(String text, List<String> names, String label) {

        String upper = text.trim().toUpperCase(Locale.ROOT);

        if (names != null) {
            int index = names.indexOf(upper);

            if (index >= 0) {
                // months start at 1, days of the week at 0
                return names == MONTH_NAMES ? index + 1 : index;
            }
        }

        try {
            return Integer.parseInt(upper);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Invalid value '" + text + "' in the " + label + " field.");
        }
    }

    private ZoneId resolveZone(String timezone) {

        if (timezone == null || timezone.isBlank()) {
            return ZoneOffset.UTC;
        }

        try {
            return ZoneId.of(timezone.trim(), ZoneId.SHORT_IDS);
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException(
                    "Unknown timezone '" + timezone.trim()
                            + "'. Use an IANA name such as Asia/Kolkata or UTC.");
        }
    }

    private String describe(
            TreeSet<Integer> values,
            int min,
            int max,
            List<String> names) {

        if (values.size() == max - min + 1) {
            return "every value";
        }

        List<String> parts = new ArrayList<>();

        for (int value : values) {
            if (names == null) {
                parts.add(String.valueOf(value));
            } else if (names == MONTH_NAMES) {
                parts.add(MONTH_NAMES.get(value - 1));
            } else {
                parts.add(DAY_NAMES.get(value));
            }
        }

        return String.join(", ", parts);
    }
}