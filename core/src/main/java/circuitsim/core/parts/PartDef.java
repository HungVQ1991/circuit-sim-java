package circuitsim.core.parts;

import circuitsim.core.model.Component;
import circuitsim.core.model.Point;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record PartDef(String id, String name, String category, String prefix,
                      List<PinDef> pins, List<PropertyDef> properties, int[] bounds, int[][] dcPaths,
                      boolean sourceLike, String mainValue, Builder builder) {
    @FunctionalInterface
    public interface Builder {
        Binding build(BuildContext ctx);
    }

    public PartDef {
        pins = List.copyOf(pins);
        properties = List.copyOf(properties);
        bounds = bounds.clone();
        int[][] paths = new int[dcPaths.length][];
        for (int i = 0; i < dcPaths.length; i++) paths[i] = dcPaths[i].clone();
        dcPaths = paths;
    }

    @Override
    public int[] bounds() { return bounds.clone(); }

    @Override
    public int[][] dcPaths() {
        int[][] copy = new int[dcPaths.length][];
        for (int i = 0; i < dcPaths.length; i++) copy[i] = dcPaths[i].clone();
        return copy;
    }

    public boolean isDigital() {
        return pins.stream().anyMatch(p -> p.kind().isDigital()) && pins.stream().noneMatch(p -> !p.kind().isDigital());
    }

    public PropertyDef property(String key) {
        return properties.stream().filter(p -> p.key().equals(key)).findFirst().orElse(null);
    }

    public Map<String, String> defaultProperties() {
        Map<String, String> m = new LinkedHashMap<>();
        for (PropertyDef p : properties) m.put(p.key(), p.defaultValue());
        return m;
    }

    public Point pinPosition(Component c, int i) {
        Point r = pins.get(i).offset().rotate(c.rotation());
        return new Point(c.x() + r.x(), c.y() + r.y());
    }

    public int[] worldBounds(Component c) {
        Point a = new Point(bounds[0], bounds[1]).rotate(c.rotation());
        Point b = new Point(bounds[2], bounds[3]).rotate(c.rotation());
        return new int[] {
                c.x() + Math.min(a.x(), b.x()), c.y() + Math.min(a.y(), b.y()),
                c.x() + Math.max(a.x(), b.x()), c.y() + Math.max(a.y(), b.y())};
    }

    public boolean isGround() { return id.equals(Parts.GROUND); }
}
