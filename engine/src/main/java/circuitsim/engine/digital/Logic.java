package circuitsim.engine.digital;

public enum Logic {
    LOW('0'), HIGH('1'), X('X'), Z('Z');

    private final char symbol;

    Logic(char symbol) { this.symbol = symbol; }

    public char symbol() { return symbol; }

    public static Logic of(boolean high) { return high ? HIGH : LOW; }

    public Logic asInput() { return this == Z ? X : this; }

    public Logic not() {
        return switch (this) {
            case LOW -> HIGH;
            case HIGH -> LOW;
            default -> X;
        };
    }

    public boolean isKnown() { return this == LOW || this == HIGH; }

    public static Logic resolve(Logic a, Logic b) {
        if (a == Z) return b;
        if (b == Z) return a;
        return a == b ? a : X;
    }
}
