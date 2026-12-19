package circuitsim.app;

import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Wire;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class Document {
    enum Change {
        STRUCTURE,
        PROPERTY,
        SELECTION
    }

    interface Listener {
        void changed(Change change, String componentId);
    }

    private Circuit circuit = new Circuit();
    private final Set<String> selectedParts = new LinkedHashSet<>();
    private final Set<Wire> selectedWires = new LinkedHashSet<>();
    private final List<Listener> listeners = new ArrayList<>();
    private long revision;

    Circuit circuit() { return circuit; }

    long revision() { return revision; }

    void addListener(Listener l) { listeners.add(l); }

    private void fire(Change c, String id) {
        for (Listener l : List.copyOf(listeners)) l.changed(c, id);
    }

    void load(Circuit c) {
        this.circuit = c;
        selectedParts.clear();
        selectedWires.clear();
        revision++;
        fire(Change.STRUCTURE, null);
    }

    void edit(Consumer<Circuit> change) {
        change.accept(circuit);
        revision++;
        dropStaleSelection();
        fire(Change.STRUCTURE, null);
    }

    void preview(Circuit c) {
        circuit = c;
        revision++;
        fire(Change.STRUCTURE, null);
    }

    void commit() {
        revision++;
        dropStaleSelection();
        fire(Change.STRUCTURE, null);
    }

    void updateComponent(Component updated) {
        circuit.replace(updated);
        fire(Change.PROPERTY, updated.id());
    }

    Set<String> selectedParts() { return Set.copyOf(selectedParts); }

    Set<Wire> selectedWires() { return Set.copyOf(selectedWires); }

    boolean isSelected(String id) { return selectedParts.contains(id); }

    boolean isSelected(Wire w) { return selectedWires.contains(w); }

    boolean hasSelection() { return !selectedParts.isEmpty() || !selectedWires.isEmpty(); }

    void select(Set<String> parts, Set<Wire> wires) {
        selectedParts.clear();
        selectedParts.addAll(parts);
        selectedWires.clear();
        selectedWires.addAll(wires);
        fire(Change.SELECTION, null);
    }

    void clearSelection() { select(Set.of(), Set.of()); }

    Component singleSelectedPart() {
        if (selectedParts.size() != 1 || !selectedWires.isEmpty()) return null;
        return circuit.find(selectedParts.iterator().next()).orElse(null);
    }

    private void dropStaleSelection() {
        selectedParts.removeIf(id -> circuit.find(id).isEmpty());
        selectedWires.retainAll(Set.copyOf(circuit.wires()));
    }
}
