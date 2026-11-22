package circuitsim.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The schematic: components, wires and simulation settings. */
public final class Circuit {
    private final List<Component> components;
    private final List<Wire> wires;
    private SimulationSettings settings;

    public Circuit() {
        this(List.of(), List.of(), SimulationSettings.DEFAULT);
    }

    public Circuit(List<Component> components, List<Wire> wires, SimulationSettings settings) {
        this.components = new ArrayList<>(components);
        this.wires = new ArrayList<>(wires);
        this.settings = Objects.requireNonNull(settings);
    }

    /** Live, mutable list. */
    public List<Component> components() { return components; }

    /** Live, mutable list. */
    public List<Wire> wires() { return wires; }

    public SimulationSettings settings() { return settings; }

    public void setSettings(SimulationSettings settings) { this.settings = Objects.requireNonNull(settings); }

    /** An independent copy (components and wires are immutable, so copying the lists is enough). */
    public Circuit copy() { return new Circuit(components, wires, settings); }

    public Optional<Component> find(String id) {
        return components.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    public void replace(Component updated) {
        for (int i = 0; i < components.size(); i++) {
            if (components.get(i).id().equals(updated.id())) {
                components.set(i, updated);
                return;
            }
        }
        throw new IllegalArgumentException("No component " + updated.id());
    }

    /** Next free id with the given prefix, e.g. R3. */
    public String nextId(String prefix) {
        long max = 0;
        for (Component c : components) {
            String id = c.id();
            if (id.startsWith(prefix) && id.length() > prefix.length()) {
                try {
                    long n = Long.parseLong(id.substring(prefix.length()));
                    if (n > max) max = n;
                } catch (NumberFormatException ignored) {
                    // a custom id; not part of the numbering
                }
            }
        }
        long next = max + 1;
        while (find(prefix + next).isPresent()) next++;
        return prefix + next;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Circuit c && components.equals(c.components) && wires.equals(c.wires)
                && settings.equals(c.settings);
    }

    @Override
    public int hashCode() { return Objects.hash(components, wires, settings); }
}
