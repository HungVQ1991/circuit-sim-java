package circuitsim.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record Component(String id, String type, int x, int y, int rotation, Map<String, String> properties) {
    public Component {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Component id must not be blank");
        Objects.requireNonNull(type);
        rotation = Math.floorMod(rotation, 4);
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : properties.entrySet()) {
            copy.put(Objects.requireNonNull(e.getKey()), Objects.requireNonNull(e.getValue()));
        }
        properties = Collections.unmodifiableMap(copy);
    }

    public String property(String key) { return properties.get(key); }

    public Component withPosition(int nx, int ny) { return new Component(id, type, nx, ny, rotation, properties); }

    public Component withRotation(int r) { return new Component(id, type, x, y, r, properties); }

    public Component withProperty(String key, String value) {
        Map<String, String> p = new LinkedHashMap<>(properties);
        p.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
        return new Component(id, type, x, y, rotation, p);
    }
}
