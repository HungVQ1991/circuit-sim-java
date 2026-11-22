package circuitsim.core.parts;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses and formats engineering values such as 4.7k, 10u, 2M or 100mA. */
public final class Values {
    private static final Pattern NUMBER = Pattern.compile(
            "\\s*([+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)\\s*(meg|MEG|Meg|[fpnuµ\u03BCmkKMGT])?\\s*"
                    + "(ohms?|Ohms?|OHMS?|\u03A9|\u2126|Hz|hz|HZ|[FfHhVvAaSs])?\\s*");

    private Values() {}

    /** @throws IllegalArgumentException with a message a student can act on */
    public static double parse(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Enter a value.");
        Matcher m = NUMBER.matcher(text);
        if (!m.matches()) {
            throw new IllegalArgumentException(
                    "'" + text.strip() + "' is not a value. Use a number with an optional suffix, like 4.7k, 10u or 2M.");
        }
        double v = Double.parseDouble(m.group(1));
        String prefix = m.group(2);
        if (prefix != null) v *= multiplier(prefix);
        if (!Double.isFinite(v)) throw new IllegalArgumentException("'" + text.strip() + "' is too large.");
        return v;
    }

    private static double multiplier(String p) {
        if (p.equalsIgnoreCase("meg")) return 1e6;
        return switch (p) {
            case "f" -> 1e-15;
            case "p" -> 1e-12;
            case "n" -> 1e-9;
            case "u", "µ", "\u03BC" -> 1e-6;
            case "m" -> 1e-3;
            case "k", "K" -> 1e3;
            case "M" -> 1e6;
            case "G" -> 1e9;
            case "T" -> 1e12;
            default -> throw new IllegalArgumentException(p);
        };
    }

    private static final String[] PREFIXES = {"f", "p", "n", "µ", "m", "", "k", "M", "G", "T"};

    /** Formats with three significant digits and an SI prefix, e.g. "4.70 kΩ" or "-12.0 mA". */
    public static String format(double v, String unit) {
        if (Double.isNaN(v)) return "—";
        if (!Double.isFinite(v)) return v > 0 ? "∞" : "-∞";
        String u = unit == null ? "" : unit;
        if (v == 0) return u.isEmpty() ? "0" : "0 " + u;
        double abs = Math.abs(v);
        int exp = (int) Math.floor(Math.log10(abs) / 3);
        exp = Math.max(-5, Math.min(4, exp));
        double scaled = v / Math.pow(1000, exp);
        if (Math.abs(scaled) >= 999.5 && exp < 4) {
            exp++;
            scaled = v / Math.pow(1000, exp);
        }
        String digits;
        double a = Math.abs(scaled);
        if (a >= 99.95) digits = String.format(Locale.ROOT, "%.0f", scaled);
        else if (a >= 9.995) digits = String.format(Locale.ROOT, "%.1f", scaled);
        else digits = String.format(Locale.ROOT, "%.2f", scaled);
        String suffix = PREFIXES[exp + 5] + u;
        return suffix.isEmpty() ? digits : digits + " " + suffix;
    }
}
