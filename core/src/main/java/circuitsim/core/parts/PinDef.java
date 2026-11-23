package circuitsim.core.parts;

import circuitsim.core.model.Point;

/** A connection point of a part, relative to the part's origin before rotation. */
public record PinDef(String name, int x, int y, Kind kind) {
    public enum Kind {
        ANALOG, DIGITAL_IN, DIGITAL_OUT;

        public boolean isDigital() { return this != ANALOG; }
    }

    public Point offset() { return new Point(x, y); }

    static PinDef analog(String name, int x, int y) { return new PinDef(name, x, y, Kind.ANALOG); }

    static PinDef in(String name, int x, int y) { return new PinDef(name, x, y, Kind.DIGITAL_IN); }

    static PinDef out(String name, int x, int y) { return new PinDef(name, x, y, Kind.DIGITAL_OUT); }
}
