package net.closecommand;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses human-friendly time strings such as:
 *   "5 minutes", "3 minutes 12 seconds", "3:12 minutes",
 *   "5h", "5 min", "3.141 milliseconds", "3.141 seconds 12 minutes safe"
 *
 * All numeric terms are summed. A trailing/leading "safe" toggles a clean shutdown.
 * Units span milliseconds -> years.
 */
public final class TimeParser {

    private TimeParser() {}

    /** Result of a successful parse. */
    public static final class Result {
        public final double millis;
        public final boolean safe;

        Result(double millis, boolean safe) {
            this.millis = millis;
            this.safe = safe;
        }
    }

    /** Thrown when the input can't be understood. The message is user-facing. */
    public static final class ParseException extends Exception {
        public ParseException(String message) {
            super(message);
        }
    }

    // Canonical units (high -> low). Used to step down through colon notation (e.g. 1:30:45 hours).
    private static final String[] LADDER = {
            "year", "month", "week", "day", "hour", "minute", "second", "millisecond"
    };

    // Canonical unit -> milliseconds.
    private static final Map<String, Double> UNIT_MS = new LinkedHashMap<>();

    // Alias (what the user types) -> canonical unit.
    private static final Map<String, String> ALIAS = new LinkedHashMap<>();

    static {
        UNIT_MS.put("millisecond", 1.0);
        UNIT_MS.put("second", 1_000.0);
        UNIT_MS.put("minute", 60_000.0);
        UNIT_MS.put("hour", 3_600_000.0);
        UNIT_MS.put("day", 86_400_000.0);
        UNIT_MS.put("week", 604_800_000.0);
        UNIT_MS.put("month", 2_592_000_000.0);   // 30 days
        UNIT_MS.put("year", 31_536_000_000.0);   // 365 days

        alias("millisecond", "ms", "milli", "millis", "millisec", "millisecs", "millisecond", "milliseconds");
        alias("second", "s", "sec", "secs", "second", "seconds");
        alias("minute", "m", "min", "mins", "minute", "minutes");
        alias("hour", "h", "hr", "hrs", "hour", "hours");
        alias("day", "d", "day", "days");
        alias("week", "w", "wk", "wks", "week", "weeks");
        alias("month", "mo", "mon", "month", "months");
        alias("year", "y", "yr", "yrs", "year", "years");
    }

    private static void alias(String canonical, String... names) {
        for (String name : names) {
            ALIAS.put(name, canonical);
        }
    }

    // A number (with optional decimal and optional colon-groups) OR a word.
    private static final Pattern TOKEN =
            Pattern.compile("(\\d+(?:\\.\\d+)?(?::\\d+(?:\\.\\d+)?)*)|([a-zA-Z]+)");

    public static Result parse(String input) throws ParseException {
        if (input == null || input.isBlank()) {
            throw new ParseException("No time given. Try: /close 5 minutes");
        }

        Matcher matcher = TOKEN.matcher(input.toLowerCase());
        double totalMs = 0;
        boolean safe = false;
        boolean sawValue = false;
        String pendingNumber = null;

        while (matcher.find()) {
            String number = matcher.group(1);
            String word = matcher.group(2);

            if (number != null) {
                // Two numbers in a row: the earlier one had no unit -> treat it as seconds.
                if (pendingNumber != null) {
                    totalMs += valueFor(pendingNumber, "second");
                    sawValue = true;
                }
                pendingNumber = number;
                continue;
            }

            // word token
            if (word.equals("safe")) {
                safe = true;
                continue;
            }
            if (word.equals("unsafe") || word.equals("force") || word.equals("hard")) {
                safe = false;
                continue;
            }

            String canonical = ALIAS.get(word);
            if (canonical == null) {
                throw new ParseException("Unknown unit: '" + word + "'. Use ms..years, e.g. min, h, days.");
            }
            if (pendingNumber == null) {
                throw new ParseException("Unit '" + word + "' has no number in front of it.");
            }
            totalMs += valueFor(pendingNumber, canonical);
            pendingNumber = null;
            sawValue = true;
        }

        // A leftover number with no unit defaults to seconds.
        if (pendingNumber != null) {
            totalMs += valueFor(pendingNumber, "second");
            sawValue = true;
        }

        if (!sawValue) {
            throw new ParseException("Couldn't find a time. Try: /close 5 minutes");
        }
        if (totalMs < 0) {
            throw new ParseException("Time travel isn't supported (negative time).");
        }
        return new Result(totalMs, safe);
    }

    private static double valueFor(String number, String canonicalUnit) throws ParseException {
        try {
            if (number.indexOf(':') >= 0) {
                // Colon notation: first part is the named unit, each following part steps one unit down.
                String[] parts = number.split(":");
                int idx = ladderIndex(canonicalUnit);
                double sum = 0;
                for (String part : parts) {
                    if (idx >= LADDER.length) {
                        break; // ran out of smaller units
                    }
                    sum += Double.parseDouble(part) * UNIT_MS.get(LADDER[idx]);
                    idx++;
                }
                return sum;
            }
            return Double.parseDouble(number) * UNIT_MS.get(canonicalUnit);
        } catch (NumberFormatException e) {
            throw new ParseException("That's not a number I understand: '" + number + "'");
        }
    }

    private static int ladderIndex(String canonical) {
        for (int i = 0; i < LADDER.length; i++) {
            if (LADDER[i].equals(canonical)) {
                return i;
            }
        }
        return LADDER.length - 1;
    }

    /** Turns milliseconds into "1 hour, 30 minutes, 12 seconds" for the confirmation message. */
    public static String humanize(double ms) {
        long total = Math.round(ms);
        if (total <= 0) {
            return "0 milliseconds";
        }
        long[] divisors = {
                31_536_000_000L, 2_592_000_000L, 604_800_000L, 86_400_000L,
                3_600_000L, 60_000L, 1_000L, 1L
        };
        String[] names = {"year", "month", "week", "day", "hour", "minute", "second", "millisecond"};

        StringBuilder sb = new StringBuilder();
        long remaining = total;
        for (int i = 0; i < divisors.length; i++) {
            long count = remaining / divisors[i];
            if (count > 0) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(count).append(' ').append(names[i]).append(count == 1 ? "" : "s");
                remaining %= divisors[i];
            }
        }
        return sb.toString();
    }
}
