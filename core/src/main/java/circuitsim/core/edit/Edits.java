package circuitsim.core.edit;

import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.parts.PartDef;
import circuitsim.core.parts.Parts;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Editing operations on a circuit that keep existing connections intact. */
public final class Edits {
    private Edits() {}

    /** Places a new part with default properties and returns it. */
    public static Component place(Circuit c, String type, int x, int y, int rotation) {
        PartDef def = Parts.get(type);
        Component comp = new Component(c.nextId(def.prefix()), type, x, y, rotation, def.defaultProperties());
        c.components().add(comp);
        return comp;
    }

    /** Moves parts and wires; wires attached to moved pins stretch to follow them. */
    public static void move(Circuit c, Set<String> componentIds, Set<Wire> wires, int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        relocate(c, componentIds, wires, comp -> comp.withPosition(comp.x() + dx, comp.y() + dy), w -> w.translate(dx, dy));
    }

    /** Rotates each selected part a quarter turn clockwise around its own origin; connected wires follow. */
    public static void rotate(Circuit c, Set<String> componentIds) {
        relocate(c, componentIds, Set.of(), comp -> comp.withRotation(comp.rotation() + 1), UnaryOperator.identity());
    }

    private static void relocate(Circuit c, Set<String> ids, Set<Wire> selectedWires,
                                 UnaryOperator<Component> change, UnaryOperator<Wire> wireChange) {
        Map<Point, List<Point>> pinMoves = new HashMap<>();
        Set<Point> stationaryPins = new HashSet<>();
        for (int i = 0; i < c.components().size(); i++) {
            Component old = c.components().get(i);
            PartDef def = Parts.get(old.type());
            if (!ids.contains(old.id())) {
                for (int p = 0; p < def.pins().size(); p++) stationaryPins.add(def.pinPosition(old, p));
                continue;
            }
            Component moved = change.apply(old);
            for (int p = 0; p < def.pins().size(); p++) {
                pinMoves.computeIfAbsent(def.pinPosition(old, p), k -> new ArrayList<>())
                        .add(def.pinPosition(moved, p));
            }
            c.components().set(i, moved);
        }

        Set<Point> wireVertices = new HashSet<>();
        Set<Point> allPins = new HashSet<>(stationaryPins);
        allPins.addAll(pinMoves.keySet());
        for (Wire w : c.wires()) wireVertices.addAll(w.points());

        List<Wire> expanded = new ArrayList<>();
        for (Wire w : c.wires()) {
            if (!selectedWires.contains(w) && (pinMoves.containsKey(w.start()) || pinMoves.containsKey(w.end()))) {
                expanded.addAll(splitAt(w, c.wires(), allPins));
            } else {
                expanded.add(w);
            }
        }

        List<Wire> result = new ArrayList<>();
        List<Wire> stationaryWires = new ArrayList<>();
        for (Wire w : expanded) {
            if (selectedWires.contains(w)) {
                result.add(wireChange.apply(w));
                continue;
            }
            Point start = w.start(), end = w.end();
            boolean moveStart = pinMoves.containsKey(start), moveEnd = pinMoves.containsKey(end);
            if (!moveStart && !moveEnd) {
                result.add(w);
                stationaryWires.add(w);
                continue;
            }
            if (moveStart && moveEnd) {
                Point ds = delta(start, pinMoves.get(start).getFirst());
                Point de = delta(end, pinMoves.get(end).getFirst());
                if (ds.equals(de)) {
                    // Both ends move together: shift the whole wire and keep its shape.
                    result.add(w.translate(ds.x(), ds.y()));
                    continue;
                }
            }
            List<Point> pts = new ArrayList<>(w.points());
            if (moveStart) pts.set(0, pinMoves.get(start).getFirst());
            if (moveEnd) pts.set(pts.size() - 1, pinMoves.get(end).getFirst());
            Wire routed = Wire.route(pts);
            if (routed != null) result.add(routed);
        }
        // A moved pin that touched a part or a connected wire point gets a new wire to keep the connection.
        for (Map.Entry<Point, List<Point>> m : pinMoves.entrySet()) {
            Point from = m.getKey();
            List<Point> tos = m.getValue().stream().distinct().toList();
            boolean touchesStationary = stationaryPins.contains(from) || stationaryWires.stream().anyMatch(
                    w -> w.points().contains(from) || (wireVertices.contains(from) && w.passesThrough(from)));
            if (touchesStationary) {
                for (Point to : tos) {
                    if (!from.equals(to)) {
                        Wire bridge = Wire.route(List.of(from, to));
                        if (bridge != null) result.add(bridge);
                    }
                }
            } else if (tos.size() > 1) {
                Point anchor = tos.getFirst();
                for (int i = 1; i < tos.size(); i++) {
                    Wire bridge = Wire.route(List.of(anchor, tos.get(i)));
                    if (bridge != null) result.add(bridge);
                }
            }
        }
        c.wires().clear();
        c.wires().addAll(result);
    }

    private static List<Wire> splitAt(Wire w, List<Wire> allWires, Set<Point> allPins) {
        Set<Point> otherWireVertices = new HashSet<>();
        for (Wire other : allWires) {
            if (other != w) otherWireVertices.addAll(other.points());
        }
        List<Wire> out = new ArrayList<>();
        List<Point> cur = new ArrayList<>();
        List<Point> pts = w.points();
        cur.add(pts.getFirst());
        for (int i = 0; i + 1 < pts.size(); i++) {
            Point a = pts.get(i), b = pts.get(i + 1);
            List<Point> mids = new ArrayList<>();
            for (Point p : otherWireVertices) {
                if (!p.equals(a) && !p.equals(b) && Wire.onSegment(a, b, p)) mids.add(p);
            }
            mids.sort(Comparator.comparingInt(p -> Math.abs(p.x() - a.x()) + Math.abs(p.y() - a.y())));
            for (Point m : mids) {
                cur.add(m);
                out.add(new Wire(cur));
                cur = new ArrayList<>();
                cur.add(m);
            }
            cur.add(b);
            if (i + 1 < pts.size() - 1) {
                boolean cornerConnected = allPins.contains(b);
                if (!cornerConnected) {
                    for (Wire other : allWires) {
                        if (other != w && other.contains(b)) {
                            cornerConnected = true;
                            break;
                        }
                    }
                }
                if (cornerConnected) {
                    out.add(new Wire(cur));
                    cur = new ArrayList<>();
                    cur.add(b);
                }
            }
        }
        if (cur.size() >= 2) out.add(new Wire(cur));
        return out;
    }

    private static Point delta(Point from, Point to) { return new Point(to.x() - from.x(), to.y() - from.y()); }

    public static void delete(Circuit c, Set<String> componentIds, Set<Wire> wires) {
        c.components().removeIf(comp -> componentIds.contains(comp.id()));
        c.wires().removeIf(wires::contains);
    }
}
