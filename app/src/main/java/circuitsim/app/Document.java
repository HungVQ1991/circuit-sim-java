package circuitsim.app;

import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Wire;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** The open circuit: content, selection and revision tracking. UI thread only. */
final class Document {
    enum Change {
        /** Parts or wires were added, removed or moved: connectivity may differ. */
        STRUCTURE,
        /** A property of one part changed (component id given). */
        PROPERTY,
        /** Only the selection changed. */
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

    /** Increases whenever connectivity may have changed; results computed for an older revision are stale. */
    long revision() { return revision; }

    void addListener(Listener l) { listeners.add(l); }

    private void fire(Change c, String id) {
        for (Listener l : List.copyOf(listeners)) l.changed(c, id);
    }

    /** Replaces the whole document. */
    void load(Circuit c) {
        this.circuit = c;
        selectedParts.clear();
        selectedWires.clear();
        revision++;
        fire(Change.STRUCTURE, null);
    }

    /** Applies a structural edit. */
    void edit(Consumer<Circuit> change) {
        change.accept(circuit);
        revision++;
        dropStaleSelection();
        fire(Change.STRUCTURE, null);
    }

    /** Shows an in-progress edit (such as a drag) without bumping revision for final commit. */
    void preview(Circuit c) {
        circuit = c;
        revision++;
        fire(Change.STRUCTURE, null);
    }

    /** Finalizes an edit previewed with {@link #preview}. */
    void commit() {
        revision++;
        dropStaleSelection();
        fire(Change.STRUCTURE, null);
    }

    void updateComponent(Component updated) {
        circuit.replace(updated);
        fire(Change.PROPERTY, updated.id());
    }

    // ------------------------------------------------------------ selection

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

    /** The single selected part, or null. */
    Component singleSelectedPart() {
        if (selectedParts.size() != 1 || !selectedWires.isEmpty()) return null;
        return circuit.find(selectedParts.iterator().next()).orElse(null);
    }

    private void dropStaleSelection() {
        selectedParts.removeIf(id -> circuit.find(id).isEmpty());
        selectedWires.retainAll(Set.copyOf(circuit.wires()));
    }
}
