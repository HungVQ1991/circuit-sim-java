package circuitsim.core.netlist;

import circuitsim.core.model.SimulationSettings;
import circuitsim.core.parts.Binding;
import circuitsim.engine.SimulationException;
import circuitsim.engine.Simulator;
import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.digital.Logic;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** A circuit turned into a ready-to-run simulator, with the mapping back to parts and nets. */
public final class CompiledCircuit {
    private final Simulator simulator;
    private final Connectivity connectivity;
    private final int[] analogNode;
    private final int[] digitalNet;
    private final Map<String, Binding> bindings;
    private final SimulationSettings settings;

    CompiledCircuit(Simulator simulator, Connectivity connectivity, int[] analogNode, int[] digitalNet,
                    Map<String, Binding> bindings, SimulationSettings settings) {
        this.simulator = simulator;
        this.connectivity = connectivity;
        this.analogNode = analogNode;
        this.digitalNet = digitalNet;
        this.bindings = new LinkedHashMap<>(bindings);
        this.settings = settings;
    }

    public Simulator simulator() { return simulator; }

    public Connectivity connectivity() { return connectivity; }

    public SimulationSettings settings() { return settings; }

    public double time() { return simulator.time(); }

    /** Name of a net as used in messages: "ground", "N3" for analog nodes, "logic net 2" for digital ones. */
    public String netName(int net) {
        if (analogNode[net] == 0) return "ground";
        if (analogNode[net] > 0) return "N" + analogNode[net];
        if (digitalNet[net] >= 0) return "logic net " + (digitalNet[net] + 1);
        return "unconnected";
    }

    public boolean isAnalog(int net) { return analogNode[net] >= 0; }

    public void reset() { simulator.reset(); }

    public void solveOperatingPoint() throws SimulationException { simulator.solveOperatingPoint(); }

    /** Advances by one time step from the settings. */
    public void step() throws SimulationException { simulator.step(settings.timeStep()); }

    public boolean isToggleable(String componentId) {
        Binding b = bindings.get(componentId);
        return b != null && b.toggleable();
    }

    public void toggle(String componentId) {
        Binding b = bindings.get(componentId);
        if (b != null && b.toggleable()) b.toggle(simulator);
    }

    public Snapshot snapshot() {
        int n = connectivity.netCount();
        double[] volts = new double[n];
        Logic[] logic = new Logic[n];
        Arrays.fill(volts, Double.NaN);
        for (int net = 0; net < n; net++) {
            if (analogNode[net] == 0) volts[net] = 0.0;
            else if (analogNode[net] > 0 && simulator.analog() != null) volts[net] = simulator.analog().voltage(analogNode[net]);
            if (digitalNet[net] >= 0) logic[net] = simulator.digital().value(digitalNet[net]);
        }
        Map<String, Double> currents = new HashMap<>();
        Map<String, Boolean> switches = new HashMap<>();
        for (Map.Entry<String, Binding> e : bindings.entrySet()) {
            AnalogElement m = e.getValue().measured();
            if (m != null) currents.put(e.getKey(), simulator.analog().current(m));
            if (e.getValue().toggleable()) switches.put(e.getKey(), e.getValue().isOn());
        }
        return new Snapshot(simulator.time(), volts, logic, currents, switches);
    }
}
