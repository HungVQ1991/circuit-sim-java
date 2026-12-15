package circuitsim.core.netlist;

import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.parts.PartDef;
import circuitsim.core.parts.Parts;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out which pins and wires form one net. Connections are made where a wire's vertex (end or corner)
 * touches a pin, another wire's vertex, or the inside of another wire; where pins sit on top of each other;
 * and along each wire. A wire merely crossing another wire or passing over a pin does not connect.
 */
public final class Connectivity {
    /** Identifies one pin of a component. */
    public record PinRef(String componentId, int pin) {}

    private final Map<PinRef, Integer> pinNet = new HashMap<>();
    private final int[] wireNet;
    private final int netCount;
    private final List<Point> junctions = new ArrayList<>();
    private final Set<PinRef> unconnected = new LinkedHashSet<>();
    private final List<List<PinRef>> netPins = new ArrayList<>();

    private Connectivity(Circuit c) {
        List<Component> comps = c.components();
        List<Wire> wires = c.wires();
        List<PinRef> pins = new ArrayList<>();
        List<Point> pinPos = new ArrayList<>();
        for (Component comp : comps) {
            PartDef def = Parts.get(comp.type());
            for (int i = 0; i < def.pins().size(); i++) {
                pins.add(new PinRef(comp.id(), i));
                pinPos.add(def.pinPosition(comp, i));
            }
        }
        // Items: pins first, then wires.
        int nPins = pins.size();
        UnionFind uf = new UnionFind(nPins + wires.size());
        Map<Point, List<Integer>> pinsAt = new HashMap<>();
        for (int i = 0; i < nPins; i++) pinsAt.computeIfAbsent(pinPos.get(i), k -> new ArrayList<>()).add(i);
        for (List<Integer> group : pinsAt.values()) for (int i = 1; i < group.size(); i++) uf.union(group.getFirst(), group.get(i));

        Map<Point, Integer> directions = new HashMap<>();
        for (int w = 0; w < wires.size(); w++) {
            Wire wire = wires.get(w);
            List<Point> pts = wire.points();
            for (int k = 0; k < pts.size(); k++) {
                Point p = pts.get(k);
                directions.merge(p, (k == 0 || k == pts.size() - 1) ? 1 : 2, Integer::sum);
                for (int pin : pinsAt.getOrDefault(p, List.of())) uf.union(nPins + w, pin);
                for (int w2 = 0; w2 < wires.size(); w2++) {
                    if (w2 != w && wires.get(w2).contains(p)) {
                        uf.union(nPins + w, nPins + w2);
                        if (wires.get(w2).passesThrough(p)) directions.merge(p, 2, Integer::sum);
                    }
                }
            }
        }
        for (Map.Entry<Point, List<Integer>> e : pinsAt.entrySet()) {
            if (directions.containsKey(e.getKey())) directions.merge(e.getKey(), e.getValue().size(), Integer::sum);
            else if (e.getValue().size() >= 3) junctions.add(e.getKey());
        }
        for (Map.Entry<Point, Integer> e : directions.entrySet()) {
            if (e.getValue() >= 3) junctions.add(e.getKey());
        }

        Map<Integer, Integer> rootToNet = new HashMap<>();
        for (int i = 0; i < nPins + wires.size(); i++) rootToNet.computeIfAbsent(uf.find(i), k -> rootToNet.size());
        netCount = rootToNet.size();
        for (int i = 0; i < netCount; i++) netPins.add(new ArrayList<>());
        for (int i = 0; i < nPins; i++) {
            int net = rootToNet.get(uf.find(i));
            pinNet.put(pins.get(i), net);
            netPins.get(net).add(pins.get(i));
        }
        for (int i = 0; i < nPins; i++) {
            int net = pinNet.get(pins.get(i));
            if (netPins.get(net).size() <= 1) unconnected.add(pins.get(i));
        }
        wireNet = new int[wires.size()];
        for (int w = 0; w < wires.size(); w++) wireNet[w] = rootToNet.get(uf.find(nPins + w));
    }

    public static Connectivity of(Circuit c) { return new Connectivity(c); }

    public int netCount() { return netCount; }

    public int netOf(String componentId, int pin) {
        Integer n = pinNet.get(new PinRef(componentId, pin));
        if (n == null) throw new IllegalArgumentException("No pin " + componentId + "." + pin);
        return n;
    }

    /** Net of the wire at the given index in the circuit's wire list. */
    public int netOfWire(int wireIndex) { return wireNet[wireIndex]; }

    /** Pins belonging to a net. */
    public List<PinRef> pinsOf(int net) { return List.copyOf(netPins.get(net)); }

    /** Points where three or more connections meet; drawn as dots. */
    public List<Point> junctions() { return List.copyOf(junctions); }

    /** Pins that touch nothing at all. */
    public Set<PinRef> unconnectedPins() { return Set.copyOf(unconnected); }

    private static final class UnionFind {
        private final int[] parent;

        UnionFind(int n) {
            parent = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
        }

        int find(int i) {
            while (parent[i] != i) {
                parent[i] = parent[parent[i]];
                i = parent[i];
            }
            return i;
        }

        void union(int a, int b) { parent[find(a)] = find(b); }
    }
}
