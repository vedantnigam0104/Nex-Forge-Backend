package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Exact math: expression evaluation, unit conversion and number bases.
 */
@Component
public class MathTool {

    private static final int MAX_EXPRESSION_LENGTH = 200;

    @Tool("Evaluates a math expression exactly. Supports + - * / % (modulo) "
            + "^ (power), parentheses, the functions sqrt, abs, round, floor, "
            + "ceil, log (base 10), ln, sin, cos, tan (radians), min, max, pow "
            + "and the constants pi and e. For percentages write for example "
            + "240*15/100.")
    public String calculate(
            @P("The math expression, for example (17 + 25) * 3") String expression) {

        if (expression == null || expression.isBlank()) {
            return "Error: the expression is empty.";
        }

        if (expression.length() > MAX_EXPRESSION_LENGTH) {
            return "Error: the expression is too long.";
        }

        try {
            double result = new ExpressionParser(normalize(expression)).evaluate();
            return expression.trim() + " = " + formatNumber(result);
        } catch (IllegalArgumentException | ArithmeticException ex) {
            return "Error: " + ex.getMessage();
        }
    }

    @Tool("Converts a value between units. Data: bit, byte, KB, MB, GB, TB, PB "
            + "(decimal, 1000) and KiB, MiB, GiB, TiB (binary, 1024). Time: "
            + "ns, us, ms, s, min, h, d, wk. Length: mm, cm, m, km, in, ft, yd, "
            + "mi. Mass: mg, g, kg, lb, oz. Temperature: C, F, K.")
    public String convertUnits(
            @P("The numeric value to convert") double value,
            @P("The unit of the value, for example GB") String fromUnit,
            @P("The unit to convert to, for example MB") String toUnit) {

        if (fromUnit == null || toUnit == null
                || fromUnit.isBlank() || toUnit.isBlank()) {
            return "Error: both units are required.";
        }

        String from = fromUnit.trim().toLowerCase(Locale.ROOT);
        String to = toUnit.trim().toLowerCase(Locale.ROOT);

        double result;

        if (isTemperature(from) && isTemperature(to)) {
            result = fromKelvin(toKelvin(value, from), to);
        } else {
            Unit source = UNITS.get(from);
            Unit target = UNITS.get(to);

            if (source == null) {
                return "Error: unknown unit '" + fromUnit.trim() + "'.";
            }

            if (target == null) {
                return "Error: unknown unit '" + toUnit.trim() + "'.";
            }

            if (!source.category().equals(target.category())) {
                return "Error: cannot convert " + source.category()
                        + " units to " + target.category() + " units.";
            }

            result = value * source.toBase() / target.toBase();
        }

        return formatNumber(value) + " " + fromUnit.trim() + " = "
                + formatNumber(result) + " " + toUnit.trim();
    }

    @Tool("Converts an integer between number bases from 2 to 36, for example "
            + "decimal to hexadecimal or binary. Prefixes such as 0x and 0b "
            + "are accepted.")
    public String convertNumberBase(
            @P("The number to convert, for example 255, FF or 0xFF") String value,
            @P("The base of the given number, 2 to 36 (10 for decimal, 16 for hex)") int fromBase,
            @P("The base to convert to, 2 to 36") int toBase) {

        if (value == null || value.isBlank()) {
            return "Error: the number is empty.";
        }

        if (fromBase < 2 || fromBase > 36 || toBase < 2 || toBase > 36) {
            return "Error: bases must be between 2 and 36.";
        }

        String cleaned = value.trim().replace("_", "").replace(" ", "");
        boolean negative = cleaned.startsWith("-");

        if (negative || cleaned.startsWith("+")) {
            cleaned = cleaned.substring(1);
        }

        String lower = cleaned.toLowerCase(Locale.ROOT);

        if (fromBase == 16 && lower.startsWith("0x")
                || fromBase == 2 && lower.startsWith("0b")
                || fromBase == 8 && lower.startsWith("0o")) {
            cleaned = cleaned.substring(2);
        }

        if (cleaned.isEmpty()) {
            return "Error: the number is empty.";
        }

        try {
            BigInteger number = new BigInteger(cleaned, fromBase);

            if (negative) {
                number = number.negate();
            }

            return value.trim() + " (base " + fromBase + ") = "
                    + number.toString(toBase).toUpperCase(Locale.ROOT)
                    + " (base " + toBase + ")";

        } catch (NumberFormatException ex) {
            return "Error: '" + value.trim() + "' is not a valid base "
                    + fromBase + " number.";
        }
    }

    // ----------------------------------------------------------- helpers

    static String formatNumber(double value) {

        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return String.valueOf(value);
        }

        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.valueOf((long) value);
        }

        BigDecimal rounded = new BigDecimal(value)
                .round(new MathContext(12, RoundingMode.HALF_UP))
                .stripTrailingZeros();

        if (Math.abs(value) >= 1e15 || Math.abs(value) < 1e-6) {
            return rounded.toString();
        }

        return rounded.toPlainString();
    }

    private static String normalize(String expression) {

        String result = expression.toLowerCase(Locale.ROOT)
                .replace('×', '*')
                .replace('÷', '/')
                .replace('−', '-')
                .replaceAll("\\s+", "");

        // "1,000 + 5": thousands separators (not for function arguments)
        if (!result.matches(".*[a-z]\\(.*")) {
            result = result.replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", "");
        }

        return result;
    }

    private static boolean isTemperature(String unit) {
        return unit.equals("c") || unit.equals("celsius")
                || unit.equals("f") || unit.equals("fahrenheit")
                || unit.equals("k") || unit.equals("kelvin");
    }

    private static double toKelvin(double value, String unit) {
        return switch (unit.charAt(0)) {
            case 'c' -> value + 273.15;
            case 'f' -> (value - 32) * 5 / 9 + 273.15;
            default -> value;
        };
    }

    private static double fromKelvin(double kelvin, String unit) {
        return switch (unit.charAt(0)) {
            case 'c' -> kelvin - 273.15;
            case 'f' -> (kelvin - 273.15) * 9 / 5 + 32;
            default -> kelvin;
        };
    }

    private record Unit(String category, double toBase) {}

    private static final Map<String, Unit> UNITS = new HashMap<>();

    private static void add(String category, double toBase, String... names) {
        for (String name : names) {
            UNITS.put(name, new Unit(category, toBase));
        }
    }

    static {
        // data (base: byte)
        add("data", 0.125, "bit", "bits");
        add("data", 1, "b", "byte", "bytes");
        add("data", 1e3, "kb", "kilobyte", "kilobytes");
        add("data", 1e6, "mb", "megabyte", "megabytes");
        add("data", 1e9, "gb", "gigabyte", "gigabytes");
        add("data", 1e12, "tb", "terabyte", "terabytes");
        add("data", 1e15, "pb", "petabyte", "petabytes");
        add("data", 1024d, "kib", "kibibyte", "kibibytes");
        add("data", 1024d * 1024, "mib", "mebibyte", "mebibytes");
        add("data", 1024d * 1024 * 1024, "gib", "gibibyte", "gibibytes");
        add("data", 1024d * 1024 * 1024 * 1024, "tib", "tebibyte", "tebibytes");
        add("data", 125, "kbit", "kilobit", "kilobits");
        add("data", 125e3, "mbit", "megabit", "megabits");
        add("data", 125e6, "gbit", "gigabit", "gigabits");

        // time (base: second)
        add("time", 1e-9, "ns", "nanosecond", "nanoseconds");
        add("time", 1e-6, "us", "µs", "microsecond", "microseconds");
        add("time", 1e-3, "ms", "millisecond", "milliseconds");
        add("time", 1, "s", "sec", "secs", "second", "seconds");
        add("time", 60, "min", "mins", "minute", "minutes");
        add("time", 3600, "h", "hr", "hrs", "hour", "hours");
        add("time", 86400, "d", "day", "days");
        add("time", 604800, "wk", "week", "weeks");

        // length (base: meter)
        add("length", 1e-3, "mm", "millimeter", "millimeters", "millimetre", "millimetres");
        add("length", 1e-2, "cm", "centimeter", "centimeters", "centimetre", "centimetres");
        add("length", 1, "m", "meter", "meters", "metre", "metres");
        add("length", 1e3, "km", "kilometer", "kilometers", "kilometre", "kilometres");
        add("length", 0.0254, "in", "inch", "inches");
        add("length", 0.3048, "ft", "foot", "feet");
        add("length", 0.9144, "yd", "yard", "yards");
        add("length", 1609.344, "mi", "mile", "miles");

        // mass (base: gram)
        add("mass", 1e-3, "mg", "milligram", "milligrams");
        add("mass", 1, "g", "gram", "grams");
        add("mass", 1e3, "kg", "kilogram", "kilograms");
        add("mass", 453.59237, "lb", "lbs", "pound", "pounds");
        add("mass", 28.349523125, "oz", "ounce", "ounces");
    }

    // ------------------------------------------------- expression parser

    private static final class ExpressionParser {

        private final String text;

        private int pos;

        ExpressionParser(String text) {
            this.text = text;
        }

        double evaluate() {

            double value = parseExpression();

            if (pos < text.length()) {
                throw new IllegalArgumentException(
                        "Unexpected '" + text.charAt(pos) + "' at position "
                                + (pos + 1));
            }

            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw new ArithmeticException(
                        "The result is not a finite number.");
            }

            return value;
        }

        private double parseExpression() {

            double value = parseTerm();

            while (true) {
                if (match('+')) {
                    value += parseTerm();
                } else if (match('-')) {
                    value -= parseTerm();
                } else {
                    return value;
                }
            }
        }

        private double parseTerm() {

            double value = parseUnary();

            while (true) {
                if (match('*')) {
                    value *= parseUnary();
                } else if (match('/')) {
                    double divisor = parseUnary();
                    if (divisor == 0) {
                        throw new ArithmeticException("Division by zero.");
                    }
                    value /= divisor;
                } else if (match('%')) {
                    double divisor = parseUnary();
                    if (divisor == 0) {
                        throw new ArithmeticException("Division by zero.");
                    }
                    value %= divisor;
                } else {
                    return value;
                }
            }
        }

        private double parseUnary() {

            if (match('-')) {
                return -parseUnary();
            }

            if (match('+')) {
                return parseUnary();
            }

            return parsePower();
        }

        private double parsePower() {

            double base = parsePrimary();

            if (match('^')) {
                return Math.pow(base, parseUnary());
            }

            return base;
        }

        private double parsePrimary() {

            if (pos >= text.length()) {
                throw new IllegalArgumentException(
                        "The expression ends unexpectedly.");
            }

            char c = text.charAt(pos);

            if (c == '(') {
                pos++;
                double value = parseExpression();
                expect(')');
                return value;
            }

            if (Character.isDigit(c) || c == '.') {
                return parseNumber();
            }

            if (Character.isLetter(c)) {
                return parseNameOrFunction();
            }

            throw new IllegalArgumentException(
                    "Unexpected '" + c + "' at position " + (pos + 1));
        }

        private double parseNumber() {

            int start = pos;

            while (pos < text.length()
                    && (Character.isDigit(text.charAt(pos))
                    || text.charAt(pos) == '.')) {
                pos++;
            }

            // scientific notation such as 1e5 or 2.5e-3
            if (pos < text.length() && text.charAt(pos) == 'e') {
                int lookahead = pos + 1;

                if (lookahead < text.length()
                        && (text.charAt(lookahead) == '+'
                        || text.charAt(lookahead) == '-')) {
                    lookahead++;
                }

                if (lookahead < text.length()
                        && Character.isDigit(text.charAt(lookahead))) {
                    pos = lookahead;
                    while (pos < text.length()
                            && Character.isDigit(text.charAt(pos))) {
                        pos++;
                    }
                }
            }

            String number = text.substring(start, pos);

            try {
                return Double.parseDouble(number);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException(
                        "Invalid number '" + number + "'.");
            }
        }

        private double parseNameOrFunction() {

            int start = pos;

            while (pos < text.length()
                    && Character.isLetter(text.charAt(pos))) {
                pos++;
            }

            String name = text.substring(start, pos);

            if (!match('(')) {
                return switch (name) {
                    case "pi" -> Math.PI;
                    case "e" -> Math.E;
                    default -> throw new IllegalArgumentException(
                            "Unknown name '" + name + "'.");
                };
            }

            List<Double> args = new ArrayList<>();

            if (!match(')')) {
                do {
                    args.add(parseExpression());
                } while (match(','));
                expect(')');
            }

            return applyFunction(name, args);
        }

        private double applyFunction(String name, List<Double> args) {

            switch (name) {
                case "sqrt" -> {
                    require(name, args, 1);
                    if (args.get(0) < 0) {
                        throw new ArithmeticException(
                                "Cannot take the square root of a negative number.");
                    }
                    return Math.sqrt(args.get(0));
                }
                case "abs" -> {
                    require(name, args, 1);
                    return Math.abs(args.get(0));
                }
                case "floor" -> {
                    require(name, args, 1);
                    return Math.floor(args.get(0));
                }
                case "ceil" -> {
                    require(name, args, 1);
                    return Math.ceil(args.get(0));
                }
                case "round" -> {
                    if (args.size() == 1) {
                        return Math.round(args.get(0));
                    }
                    require(name, args, 2);
                    return BigDecimal.valueOf(args.get(0))
                            .setScale(args.get(1).intValue(), RoundingMode.HALF_UP)
                            .doubleValue();
                }
                case "log" -> {
                    require(name, args, 1);
                    if (args.get(0) <= 0) {
                        throw new ArithmeticException(
                                "log needs a positive number.");
                    }
                    return Math.log10(args.get(0));
                }
                case "ln" -> {
                    require(name, args, 1);
                    if (args.get(0) <= 0) {
                        throw new ArithmeticException(
                                "ln needs a positive number.");
                    }
                    return Math.log(args.get(0));
                }
                case "sin" -> {
                    require(name, args, 1);
                    return Math.sin(args.get(0));
                }
                case "cos" -> {
                    require(name, args, 1);
                    return Math.cos(args.get(0));
                }
                case "tan" -> {
                    require(name, args, 1);
                    return Math.tan(args.get(0));
                }
                case "pow" -> {
                    require(name, args, 2);
                    return Math.pow(args.get(0), args.get(1));
                }
                case "min" -> {
                    requireAtLeast(name, args, 2);
                    return args.stream().mapToDouble(Double::doubleValue).min().orElse(0);
                }
                case "max" -> {
                    requireAtLeast(name, args, 2);
                    return args.stream().mapToDouble(Double::doubleValue).max().orElse(0);
                }
                default -> throw new IllegalArgumentException(
                        "Unknown function '" + name + "'.");
            }
        }

        private void require(String name, List<Double> args, int count) {
            if (args.size() != count) {
                throw new IllegalArgumentException(
                        name + " needs " + count + " argument(s).");
            }
        }

        private void requireAtLeast(String name, List<Double> args, int count) {
            if (args.size() < count) {
                throw new IllegalArgumentException(
                        name + " needs at least " + count + " arguments.");
            }
        }

        private boolean match(char expected) {
            if (pos < text.length() && text.charAt(pos) == expected) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char expected) {
            if (!match(expected)) {
                throw new IllegalArgumentException(
                        "Expected '" + expected + "' at position " + (pos + 1));
            }
        }
    }
}