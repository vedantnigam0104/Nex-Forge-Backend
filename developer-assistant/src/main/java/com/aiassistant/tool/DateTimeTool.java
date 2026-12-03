package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Current date and time, Unix timestamps and date differences.
 * Language models do not know today's date, so these are exact lookups.
 */
@Component
public class DateTimeTool {

    private static final DateTimeFormatter READABLE =
            DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy HH:mm:ss", Locale.ENGLISH);

    // Timestamps from this value upward are treated as milliseconds
    private static final long MILLISECONDS_THRESHOLD = 100_000_000_000L;

    private final Clock clock;

    public DateTimeTool() {
        this(Clock.systemUTC());
    }

    DateTimeTool(Clock clock) {
        this.clock = clock;
    }

    @Tool("Returns the current date and time in a timezone, with the Unix "
            + "timestamp. Use this for any question about today's date or the "
            + "current time.")
    public String currentDateTime(
            @P("IANA timezone such as Asia/Kolkata or America/New_York. Use UTC if the user gave none") String timezone) {

        try {
            ZoneId zone = resolveZone(timezone);
            ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));

            return "Current date and time in " + zone + ": "
                    + describe(now) + "\n"
                    + "ISO-8601: " + now.toOffsetDateTime() + "\n"
                    + "Unix timestamp: " + now.toEpochSecond() + " seconds ("
                    + now.toInstant().toEpochMilli() + " milliseconds)";

        } catch (IllegalArgumentException | DateTimeException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    @Tool("Converts a Unix timestamp (seconds or milliseconds since 1970) to a "
            + "readable date and time in UTC and in a timezone.")
    public String convertTimestamp(
            @P("The Unix timestamp, for example 1700000000") String timestamp,
            @P("IANA timezone such as Asia/Kolkata. Use UTC if the user gave none") String timezone) {

        try {
            if (timestamp == null || timestamp.isBlank()) {
                return "Error: the timestamp is empty.";
            }

            long value = Long.parseLong(timestamp.trim());
            boolean millis = Math.abs(value) >= MILLISECONDS_THRESHOLD;

            Instant instant = millis
                    ? Instant.ofEpochMilli(value)
                    : Instant.ofEpochSecond(value);

            ZoneId zone = resolveZone(timezone);

            return "Interpreted as " + (millis ? "milliseconds" : "seconds")
                    + " since the Unix epoch.\n"
                    + "UTC: " + describe(instant.atZone(ZoneOffset.UTC)) + "\n"
                    + "In " + zone + ": " + describe(instant.atZone(zone)) + "\n"
                    + "ISO-8601: " + instant;

        } catch (NumberFormatException ex) {
            return "Error: '" + timestamp.trim() + "' is not a valid Unix timestamp.";
        } catch (IllegalArgumentException | DateTimeException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    @Tool("Converts a date or date-time such as 2026-12-01 10:30:00 to a Unix "
            + "timestamp in seconds and milliseconds.")
    public String toEpoch(
            @P("Date or date-time in ISO format, for example 2026-12-01T10:30:00") String dateTime,
            @P("Timezone to use when the date has none, for example Asia/Kolkata. Use UTC if the user gave none") String timezone) {

        try {
            if (dateTime == null || dateTime.isBlank()) {
                return "Error: the date is empty.";
            }

            ZonedDateTime parsed = parseDateTime(dateTime.trim(), resolveZone(timezone));

            return dateTime.trim() + " (" + parsed.getZone() + ")\n"
                    + "Unix timestamp: " + parsed.toEpochSecond() + " seconds ("
                    + parsed.toInstant().toEpochMilli() + " milliseconds)\n"
                    + "UTC: " + describe(parsed.withZoneSameInstant(ZoneOffset.UTC));

        } catch (IllegalArgumentException | DateTimeException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    @Tool("Calculates the number of days between two dates and the difference "
            + "in years, months and days.")
    public String daysBetween(
            @P("Start date in ISO format, for example 2026-01-01") String startDate,
            @P("End date in ISO format, for example 2026-12-01") String endDate) {

        try {
            LocalDate start = parseDate(startDate);
            LocalDate end = parseDate(endDate);

            long days = ChronoUnit.DAYS.between(start, end);
            Period period = Period.between(start, end);

            StringBuilder result = new StringBuilder();
            result.append("From ").append(start).append(" to ").append(end)
                    .append(": ").append(days).append(" days");

            long absDays = Math.abs(days);
            result.append(" (").append(absDays / 7).append(" weeks and ")
                    .append(absDays % 7).append(" days)");

            result.append("\nCalendar difference: ")
                    .append(Math.abs(period.getYears())).append(" years, ")
                    .append(Math.abs(period.getMonths())).append(" months, ")
                    .append(Math.abs(period.getDays())).append(" days");

            if (days < 0) {
                result.append("\nThe end date is before the start date.");
            }

            return result.toString();

        } catch (IllegalArgumentException | DateTimeException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    // ----------------------------------------------------------- helpers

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

    private String describe(ZonedDateTime time) {
        return time.format(READABLE) + " (UTC" + time.getOffset().getId().replace("Z", "+00:00") + ")";
    }

    private ZonedDateTime parseDateTime(String text, ZoneId defaultZone) {

        try {
            return ZonedDateTime.parse(text);
        } catch (DateTimeParseException ignored) {
            // try the next format
        }

        try {
            return LocalDateTime.parse(text.replace(' ', 'T')).atZone(defaultZone);
        } catch (DateTimeParseException ignored) {
            // try the next format
        }

        try {
            return LocalDate.parse(text).atStartOfDay(defaultZone);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Could not read '" + text + "'. Use a format like "
                            + "2026-12-01 or 2026-12-01T10:30:00.");
        }
    }

    private LocalDate parseDate(String text) {

        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A date is empty.");
        }

        String trimmed = text.trim();

        try {
            return LocalDate.parse(trimmed.length() >= 10
                    ? trimmed.substring(0, 10)
                    : trimmed);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Could not read the date '" + trimmed
                            + "'. Use the format 2026-12-01.");
        }
    }
}