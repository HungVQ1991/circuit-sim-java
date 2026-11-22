package circuitsim.core.model;

/** A grid position. One grid unit is the spacing between pins. */
public record Point(int x, int y) {
    public Point plus(int dx, int dy) { return new Point(x + dx, y + dy); }

    /** Rotates around the origin by quarter turns, clockwise on screen (y points down). */
    public Point rotate(int quarterTurns) {
        return switch (Math.floorMod(quarterTurns, 4)) {
            case 1 -> new Point(-y, x);
            case 2 -> new Point(-x, -y);
            case 3 -> new Point(y, -x);
            default -> this;
        };
    }
}
