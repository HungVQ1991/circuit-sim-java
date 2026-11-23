package circuitsim.core.parts;

import java.util.List;

/** An editable property of a part, with its default and validation rule. */
public record PropertyDef(String key, String label, String defaultValue, String unit, Kind kind, List<String> choices) {
    public enum Kind {
        /** Any number. */
        NUMBER,
        /** A number greater than zero. */
        POSITIVE,
        /** A number of zero or more. */
        NON_NEGATIVE,
        /** A number between 0 and 1 (exclusive). */
        FRACTION,
        /** "true" or "false". */
        BOOLEAN,
        /** One of {@link #choices()}. */
        CHOICE
    }

    public PropertyDef {
        choices = List.copyOf(choices);
    }

    static PropertyDef number(String key, String label, String def, String unit) {
        return new PropertyDef(key, label, def, unit, Kind.NUMBER, List.of());
    }

    static PropertyDef positive(String key, String label, String def, String unit) {
        return new PropertyDef(key, label, def, unit, Kind.POSITIVE, List.of());
    }

    static PropertyDef nonNegative(String key, String label, String def, String unit) {
        return new PropertyDef(key, label, def, unit, Kind.NON_NEGATIVE, List.of());
    }

    static PropertyDef fraction(String key, String label, String def) {
        return new PropertyDef(key, label, def, "", Kind.FRACTION, List.of());
    }

    static PropertyDef flag(String key, String label, boolean def) {
        return new PropertyDef(key, label, Boolean.toString(def), "", Kind.BOOLEAN, List.of());
    }

    static PropertyDef choice(String key, String label, List<String> choices) {
        return new PropertyDef(key, label, choices.getFirst(), "", Kind.CHOICE, choices);
    }

    /** Returns null if the text is acceptable, otherwise a message explaining what to enter. */
    public String validate(String text) {
        if (text == null) return "Enter a value.";
        String trimmed = text.strip();
        switch (kind) {
            case BOOLEAN:
                return "true".equals(trimmed) || "false".equals(trimmed) ? null : label + " must be true or false.";
            case CHOICE:
                return choices.contains(trimmed) ? null : label + " must be one of " + String.join(", ", choices) + ".";
            default:
                break;
        }
        double v;
        try {
            v = Values.parse(trimmed);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        return switch (kind) {
            case POSITIVE -> v > 0 ? null : label + " must be greater than 0.";
            case NON_NEGATIVE -> v >= 0 ? null : label + " must not be negative.";
            case FRACTION -> v > 0 && v < 1 ? null : label + " must be between 0 and 1, for example 0.5.";
            default -> null;
        };
    }
}
