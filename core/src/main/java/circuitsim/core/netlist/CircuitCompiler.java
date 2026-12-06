package circuitsim.core.netlist;

import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.parts.Binding;
import circuitsim.core.parts.BuildContext;
import circuitsim.core.parts.PartDef;
import circuitsim.core.parts.PinDef;
import circuitsim.core.parts.Parts;
import circuitsim.core.parts.PropertyDef;
import circuitsim.core.parts.Values;
import circuitsim.engine.Simulator;
import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.analog.AnalogSolver;
import circuitsim.engine.digital.DigitalElement;
import circuitsim.engine.digital.DigitalSimulator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Checks a circuit and turns it into a {@link CompiledCircuit}. */
public final class CircuitCompiler {
    /** The result of compiling: problems found, and the runnable circuit if there were no errors. */
    public record Result(List<Problem> problems, CompiledCircuit compiled) {
        public Result {
            problems = List.copyOf(problems);
        }

        public boolean ok() { return compiled != null; }
    }

    private CircuitCompiler() {}

    static String validateCrossProperties(PartDef def, Component c) {
        PropertyReader pr = new PropertyReader(def, c);
        return switch (c.type()) {
            case "opamp" -> pr.number("vPos") > pr.number("vNeg") ? null : "Positive rail must be above negative rail.";
            default -> null;
        };
    }

    /** Only runs the checks. */
    public static List<Problem> check(Circuit circuit) {
        return new Run(circuit).analyse();
    }

    public static Result compile(Circuit circuit) {
        Run run = new Run(circuit);
        List<Problem> problems = run.analyse();
        if (problems.stream().anyMatch(Problem::isError)) return new Result(problems, null);
        List<Problem> all = new ArrayList<>(problems);
        CompiledCircuit compiled = run.build(all);
        return new Result(all, compiled);
    }

    /** Reads validated property values of one component. */
    static class PropertyReader implements BuildContext {
        private final PartDef def;
        private final Component component;

        PropertyReader(PartDef def, Component component) {
            this.def = def;
            this.component = component;
        }

        @Override public String name() { return component.id(); }

        @Override public String text(String key) {
            String v = component.property(key);
            if (v == null) {
                PropertyDef p = def.property(key);
                if (p == null) throw new IllegalArgumentException("No property " + key);
                v = p.defaultValue();
            }
            return v.strip();
        }

        @Override public double number(String key) { return Values.parse(text(key)); }

        @Override public boolean flag(String key) { return Boolean.parseBoolean(text(key)); }

        @Override public int node(int pin) { throw new UnsupportedOperationException(); }

        @Override public int net(int pin) { throw new UnsupportedOperationException(); }

        @Override public void add(AnalogElement e) { throw new UnsupportedOperationException(); }

        @Override public void add(DigitalElement e) { throw new UnsupportedOperationException(); }
    }

    private static final class Run {
        private final Circuit circuit;
        private final List<Component> parts = new ArrayList<>();
        private Connectivity con;
        private int[] analogNode;
        private int[] digitalNet;
        private int analogCount;
        private int digitalCount;

        Run(Circuit circuit) { this.circuit = circuit; }

        List<Problem> analyse() {
            List<Problem> problems = new ArrayList<>();
            if (circuit.components().isEmpty()) {
                problems.add(Problem.error("The circuit is empty.",
                        "Add parts from the list on the left before running.", List.of()));
                return problems;
            }
            Set<String> ids = new LinkedHashSet<>();
            for (Component c : circuit.components()) {
                if (!ids.add(c.id())) {
                    problems.add(Problem.error("Two parts have the same name " + c.id() + ".",
                            "Delete one of them, or open the file in a newer version.", List.of(c.id())));
                }
                Optional<PartDef> def = Parts.find(c.type());
                if (def.isEmpty()) {
                    problems.add(Problem.error("Unknown part type '" + c.type() + "' (" + c.id() + ").",
                            "Delete the part.", List.of(c.id())));
                    continue;
                }
                boolean propErr = false;
                for (PropertyDef p : def.get().properties()) {
                    String value = c.properties().getOrDefault(p.key(), p.defaultValue());
                    String err = p.validate(value);
                    if (err != null) {
                        problems.add(Problem.error(c.id() + ": " + err, "Fix the value in the Properties panel.", List.of(c.id())));
                        propErr = true;
                    }
                }
                if (!propErr) {
                    String crossErr = validateCrossProperties(def.get(), c);
                    if (crossErr != null) {
                        problems.add(Problem.error(c.id() + ": " + crossErr, "Fix the value in the Properties panel.", List.of(c.id())));
                    }
                }
                parts.add(c);
            }
            if (!problems.isEmpty()) return problems;
            con = Connectivity.of(circuit);
            int n = con.netCount();
            boolean[] isAnalog = new boolean[n], isDigital = new boolean[n], isGround = new boolean[n];
            boolean[] hasNonGroundAnalog = new boolean[n];
            List<Set<String>> netParts = new ArrayList<>();
            List<Set<String>> netDrivers = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                netParts.add(new LinkedHashSet<>());
                netDrivers.add(new LinkedHashSet<>());
            }
            for (Component c : parts) {
                PartDef def = Parts.get(c.type());
                for (int i = 0; i < def.pins().size(); i++) {
                    int net = con.netOf(c.id(), i);
                    PinDef.Kind kind = def.pins().get(i).kind();
                    netParts.get(net).add(c.id());
                    if (kind.isDigital()) isDigital[net] = true;
                    else {
                        isAnalog[net] = true;
                        if (!def.isGround() && !c.type().equals(Parts.VOLTAGE_PROBE)) hasNonGroundAnalog[net] = true;
                    }
                    if (kind == PinDef.Kind.DIGITAL_OUT) netDrivers.get(net).add(c.id());
                    if (def.isGround()) isGround[net] = true;
                }
            }

            for (int net = 0; net < n; net++) {
                if (isAnalog[net] && isDigital[net]) {
                    problems.add(Problem.error(
                            "An analog pin is wired directly to a logic pin (" + String.join(", ", netParts.get(net)) + ").",
                            "Keep analog and logic circuits separate.",
                            List.copyOf(netParts.get(net))));
                }
                if (netDrivers.get(net).size() > 1) {
                    problems.add(Problem.warning(
                            "Several logic outputs drive the same wire (" + String.join(", ", netDrivers.get(net)) + ").",
                            "The wire shows X when they disagree. Use a tri-state buffer or separate the outputs.",
                            List.copyOf(netDrivers.get(net))));
                }
            }

            analogNode = new int[n];
            digitalNet = new int[n];
            boolean anyGround = false, anyAnalog = false;
            for (int net = 0; net < n; net++) {
                analogNode[net] = -1;
                digitalNet[net] = -1;
                if (isAnalog[net] && isGround[net]) {
                    analogNode[net] = 0;
                    if (hasNonGroundAnalog[net]) anyGround = true;
                } else if (isAnalog[net]) {
                    analogNode[net] = ++analogCount;
                    anyAnalog = true;
                } else if (isDigital[net]) {
                    digitalNet[net] = digitalCount++;
                }
            }
            if (anyAnalog && !anyGround) {
                problems.add(Problem.error("The circuit has no ground.",
                        "Add a Ground part and wire it to the negative side of your source; voltages are measured from it.",
                        List.of()));
            }
            if (!anyAnalog && digitalCount == 0
                    && parts.stream().allMatch(c -> c.type().equals(Parts.GROUND) || c.type().equals(Parts.VOLTAGE_PROBE))) {
                problems.add(Problem.error("The circuit has nothing active to simulate.",
                        "Add sources, components, or logic parts before running.",
                        List.of()));
            }

            Set<Connectivity.PinRef> loose = con.unconnectedPins();
            for (Component c : parts) {
                PartDef def = Parts.get(c.type());
                for (int i = 0; i < def.pins().size(); i++) {
                    // Unused logic outputs (such as Q̅) are normal and not worth a warning.
                    PinDef.Kind kind = def.pins().get(i).kind();
                    if (kind == PinDef.Kind.DIGITAL_OUT) continue;
                    if (loose.contains(new Connectivity.PinRef(c.id(), i))) {
                        problems.add(Problem.warning("Pin '" + def.pins().get(i).name() + "' of " + c.id() + " is not connected.",
                                kind.isDigital() ? "An unconnected logic input reads as X (unknown)."
                                        : "End a wire exactly on the pin to connect it.", List.of(c.id())));
                    }
                }
            }
            if (problems.stream().anyMatch(Problem::isError)) return problems;

            // Shorted sources, op-amp outputs, and loops of ideal voltage sources make the equations unsolvable.
            int[] loopSet = new int[analogCount + 1];
            for (int i = 0; i < loopSet.length; i++) loopSet[i] = i;
            for (Component c : parts) {
                PartDef def = Parts.get(c.type());
                if (c.type().equals("opamp")) {
                    int out = analogNode[con.netOf(c.id(), 2)];
                    if (out == 0) {
                        problems.add(Problem.error(c.id() + " output is shorted to ground.",
                                "Remove the wire connecting the op-amp output directly to ground.", List.of(c.id())));
                    } else if (out > 0) {
                        if (find(loopSet, out) == find(loopSet, 0)) {
                            problems.add(Problem.error(c.id() + " output forms a loop with voltage sources or other op-amp outputs.",
                                    "Do not connect op-amp outputs directly together or to a voltage source.", List.of(c.id())));
                        } else {
                            loopSet[find(loopSet, out)] = find(loopSet, 0);
                        }
                    }
                    continue;
                }
                if (!def.sourceLike()) continue;
                int a = analogNode[con.netOf(c.id(), 0)], b = analogNode[con.netOf(c.id(), 1)];
                if (a == b) {
                    problems.add(Problem.error(c.id() + " is shorted: both of its pins are connected together.",
                            "Remove the wire that joins its two pins.", List.of(c.id())));
                } else if (find(loopSet, a) == find(loopSet, b)) {
                    problems.add(Problem.error(c.id() + " forms a loop with other voltage sources or current probes.",
                            "Two ideal voltage sources cannot be wired in parallel; add a resistor in series.", List.of(c.id())));
                } else {
                    loopSet[find(loopSet, a)] = find(loopSet, b);
                }
            }

            // Every analog node needs a DC path to ground, or its voltage is undefined.
            int[] dcSet = new int[analogCount + 1];
            for (int i = 0; i < dcSet.length; i++) dcSet[i] = i;
            for (Component c : parts) {
                PartDef def = Parts.get(c.type());
                for (int[] group : def.dcPaths()) {
                    int first = -2;
                    for (int pin : group) {
                        int node = pin < 0 ? 0 : analogNode[con.netOf(c.id(), pin)];
                        if (node < 0) continue;
                        if (first == -2) first = node;
                        else dcSet[find(dcSet, node)] = find(dcSet, first);
                    }
                }
            }
            if (anyGround) {
                for (int net = 0; net < n; net++) {
                    int node = analogNode[net];
                    if (node > 0 && find(dcSet, node) != find(dcSet, 0) && con.pinsOf(net).size() > 1) {
                        problems.add(Problem.warning("Node " + nodeName(node) + " is floating: it has no DC path to ground.",
                                "It connects only through capacitors, current sources or op-amp inputs. Add a resistor to ground.",
                                List.copyOf(netParts.get(net))));
                    }
                }
            }
            return problems;
        }

        private static int find(int[] set, int i) {
            while (set[i] != i) i = set[i] = set[set[i]];
            return i;
        }

        private static String nodeName(int node) { return "N" + node; }

        CompiledCircuit build(List<Problem> problems) {
            List<AnalogElement> analog = new ArrayList<>();
            List<DigitalElement> digital = new ArrayList<>();
            Map<String, Binding> bindings = new LinkedHashMap<>();

            for (Component c : parts) {
                PartDef def = Parts.get(c.type());
                BuildContext ctx = new PropertyReader(def, c) {
                    @Override public int node(int pin) { return Math.max(0, analogNode[con.netOf(c.id(), pin)]); }

                    @Override public int net(int pin) { return digitalNet[con.netOf(c.id(), pin)]; }

                    @Override public void add(AnalogElement e) { analog.add(e); }

                    @Override public void add(DigitalElement e) { digital.add(e); }
                };
                try {
                    bindings.put(c.id(), def.builder().build(ctx));
                } catch (IllegalArgumentException e) {
                    problems.add(Problem.error(c.id() + ": " + e.getMessage(), "Fix the value in the Properties panel.", List.of(c.id())));
                    return null;
                }
            }

            AnalogSolver solver = null;
            if (analogCount > 0 || !analog.isEmpty()) {
                String[] names = new String[analogCount + 1];
                names[0] = "ground";
                for (int i = 1; i <= analogCount; i++) names[i] = nodeName(i);
                solver = new AnalogSolver(analog, names);
            }
            DigitalSimulator dsim = null;
            if (digitalCount > 0 || !digital.isEmpty()) {
                dsim = new DigitalSimulator(digitalCount);
                for (DigitalElement e : digital) dsim.add(e);
            }
            Simulator sim = new Simulator(solver, dsim);
            return new CompiledCircuit(sim, con, analogNode, digitalNet, bindings, circuit.settings());
        }
    }
}
