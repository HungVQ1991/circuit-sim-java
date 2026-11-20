package circuitsim.core.model;

import java.util.ArrayList;
import java.util.List;

/** A wire made of right-angle segments between consecutive points. Immutable. */
public record Wire(List<Point> points) {
    public Wire {
        points = List.copyOf(points);
        if (points.size() < 2) throw new IllegalArgumentException("A wire needs at least two points");
        for (int i = 0; i + 1 < points.size(); i++) {
            Point a = points.get(i), b = points.get(i + 1);
            if (a.equals(b) || (a.x() != b.x() && a.y() != b.y())) {
                throw new IllegalArgumentException("Wire segments must be non-empty and orthogonal");
            }
        }
    }

    public Point start() { return points.getFirst(); }

    public Point end() { return points.getLast(); }

    public Wire translate(int dx, int dy) {
        return new Wire(points.stream().map(p -> p.plus(dx, dy)).toList());
    }

    /** True if p lies on the wire (on a vertex or inside a segment). */
    public boolean contains(Point p) {
        for (int i = 0; i + 1 < points.size(); i++) {
            if (onSegment(points.get(i), points.get(i + 1), p)) return true;
        }
        return false;
    }

    /** True if p lies strictly inside a segment (not on a vertex). */
    public boolean passesThrough(Point p) {
        return contains(p) && !points.contains(p);
    }

    public static boolean onSegment(Point a, Point b, Point p) {
        if (a.x() == b.x() && p.x() == a.x()) return between(p.y(), a.y(), b.y());
        if (a.y() == b.y() && p.y() == a.y()) return between(p.x(), a.x(), b.x());
        return false;
    }

    private static boolean between(int v, int a, int b) { return v >= Math.min(a, b) && v <= Math.max(a, b); }

    /**
     * Builds a tidy wire through the given points: inserts an elbow wherever two consecutive points are
     * not aligned, and drops duplicate and collinear points. Returns null if nothing is left.
     */
    public static Wire route(List<Point> raw) {
        List<Point> pts = new ArrayList<>();
        for (Point p : raw) {
            if (!pts.isEmpty()) {
                Point last = pts.getLast();
                if (last.x() != p.x() && last.y() != p.y()) pts.add(new Point(p.x(), last.y()));
            }
            pts.add(p);
        }
        List<Point> clean = new ArrayList<>();
        for (Point p : pts) {
            if (!clean.isEmpty() && clean.getLast().equals(p)) continue;
            if (clean.size() >= 2) {
                Point a = clean.get(clean.size() - 2), b = clean.getLast();
                boolean collinear = (a.x() == b.x() && b.x() == p.x()) || (a.y() == b.y() && b.y() == p.y());
                // Only merge when the middle point lies between (no back-tracking over itself).
                if (collinear && onSegment(a, p, b)) clean.removeLast();
            }
            clean.add(p);
        }
        return clean.size() < 2 ? null : new Wire(clean);
    }
}
