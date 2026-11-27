package circuitsim.core.parts;

import circuitsim.engine.Simulator;
import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.analog.Capacitor;
import circuitsim.engine.analog.Diode;
import circuitsim.engine.analog.Inductor;
import circuitsim.engine.analog.OpAmp;
import circuitsim.engine.analog.Resistor;
import circuitsim.engine.analog.Switch;
import circuitsim.engine.analog.VoltageSource;
import circuitsim.engine.analog.Waveform;
import circuitsim.engine.digital.Clock;
import circuitsim.engine.digital.FlipFlop;
import circuitsim.engine.digital.Gate;
import circuitsim.engine.digital.LogicInput;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static circuitsim.core.parts.PinDef.analog;
import static circuitsim.core.parts.PinDef.in;
import static circuitsim.core.parts.PinDef.out;
import static circuitsim.core.parts.PropertyDef.choice;
import static circuitsim.core.parts.PropertyDef.flag;
import static circuitsim.core.parts.PropertyDef.number;
import static circuitsim.core.parts.PropertyDef.positive;

/** The catalogue of all parts. */
public final class Parts {
    public static final String GROUND = "ground";
    public static final String VOLTAGE_PROBE = "voltage-probe";
    public static final String AMMETER = "ammeter";
    public static final String LAMP = "lamp";
    public static final String LED = "led";

    /** Forward-voltage of LED colours at 10 mA. */
    public static final Map<String, Double> LED_COLORS = Map.of(
            "red", 1.8, "yellow", 2.0, "green", 2.1, "blue", 3.0, "white", 3.0);

    private static final Map<String, PartDef> BY_ID = new LinkedHashMap<>();
    private static final int[][] TWO_PIN_PATH = {{0, 1}};
    private static final int[][] NO_PATH = {};
    private static final int[] TWO_PIN_BOUNDS = {0, -1, 4, 1};

    private Parts() {}

    public static Collection<PartDef> all() { return Collections.unmodifiableCollection(BY_ID.values()); }

    public static Optional<PartDef> find(String id) { return Optional.ofNullable(BY_ID.get(id)); }

    public static PartDef get(String id) {
        PartDef d = BY_ID.get(id);
        if (d == null) throw new IllegalArgumentException("Unknown part type '" + id + "'");
        return d;
    }

    private static void register(PartDef d) {
        if (BY_ID.put(d.id(), d) != null) throw new IllegalStateException("Duplicate part " + d.id());
    }

    // ---------------------------------------------------------------- bindings

    private static Binding fixed(AnalogElement e) {
        return new Binding() {
            @Override public AnalogElement measured() { return e; }
        };
    }

    private static Binding twoPinSource(BuildContext ctx, Function<BuildContext, Waveform> waveform) {
        VoltageSource s = new VoltageSource(ctx.name(), ctx.node(0), ctx.node(1), waveform.apply(ctx));
        ctx.add(s);
        return fixed(s);
    }

    private static Binding gate(BuildContext ctx, Gate.Type type, int inputs) {
        int[] in = new int[inputs];
        for (int i = 0; i < inputs; i++) in[i] = ctx.net(i);
        ctx.add(new Gate(ctx.name(), type, in, ctx.net(inputs), ctx.number("delay")));
        return Binding.NONE;
    }

    private static double ledSaturationCurrent(String color) {
        double vf = LED_COLORS.getOrDefault(color, 1.8);
        return 0.01 / Math.exp(vf / (2 * 0.025852));
    }

    // ---------------------------------------------------------------- catalogue

    static {
        PropertyDef delay = positive("delay", "Delay", "10n", "s");

        // Analog
        register(new PartDef("resistor", "Resistor", "Analog", "R ohm", "R",
                List.of(analog("a", 0, 0), analog("b", 4, 0)),
                List.of(positive("resistance", "Resistance", "1k", "Ω")),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, false, "resistance", ctx -> {
                    Resistor r = new Resistor(ctx.name(), ctx.node(0), ctx.node(1), ctx.number("resistance"));
                    ctx.add(r);
                    return fixed(r);
                }));
        register(new PartDef("capacitor", "Capacitor", "Analog", "C farad", "C",
                List.of(analog("a", 0, 0), analog("b", 4, 0)),
                List.of(positive("capacitance", "Capacitance", "1u", "F"),
                        number("initialVoltage", "Initial voltage", "0", "V")),
                TWO_PIN_BOUNDS, NO_PATH, false, "capacitance", ctx -> {
                    Capacitor c = new Capacitor(ctx.name(), ctx.node(0), ctx.node(1),
                            ctx.number("capacitance"), ctx.number("initialVoltage"));
                    ctx.add(c);
                    return fixed(c);
                }));
        register(new PartDef("inductor", "Inductor", "Analog", "L coil henry", "L",
                List.of(analog("a", 0, 0), analog("b", 4, 0)),
                List.of(positive("inductance", "Inductance", "1m", "H"),
                        number("initialCurrent", "Initial current", "0", "A")),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, false, "inductance", ctx -> {
                    Inductor l = new Inductor(ctx.name(), ctx.node(0), ctx.node(1),
                            ctx.number("inductance"), ctx.number("initialCurrent"));
                    ctx.add(l);
                    return fixed(l);
                }));
        register(new PartDef("dc-voltage", "DC voltage source", "Sources", "battery supply V", "V",
                List.of(analog("+", 0, 0), analog("−", 4, 0)),
                List.of(number("voltage", "Voltage", "5", "V")),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, true, "voltage",
                ctx -> twoPinSource(ctx, p -> new Waveform.Dc(p.number("voltage")))));
        register(new PartDef("ac-voltage", "AC (sine) source", "Sources", "sine wave signal generator V", "V",
                List.of(analog("+", 0, 0), analog("−", 4, 0)),
                List.of(positive("amplitude", "Amplitude", "1", "V"),
                        positive("frequency", "Frequency", "1k", "Hz"),
                        number("offset", "DC offset", "0", "V")),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, true, "frequency",
                ctx -> twoPinSource(ctx, p -> new Waveform.Sine(
                        p.number("amplitude"), p.number("frequency"), p.number("offset")))));
        register(new PartDef(GROUND, "Ground", "Sources", "GND 0V earth common", "GND",
                List.of(analog("gnd", 0, 0)), List.of(),
                new int[] {-1, 0, 1, 2}, new int[][] {{0, -1}}, false, null, ctx -> Binding.NONE));
        register(new PartDef("switch", "Switch", "Analog", "SPST toggle button", "S",
                List.of(analog("a", 0, 0), analog("b", 4, 0)),
                List.of(flag("closed", "Closed", false)),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, false, null, ctx -> {
                    Switch s = new Switch(ctx.name(), ctx.node(0), ctx.node(1), ctx.flag("closed"));
                    ctx.add(s);
                    return new Binding() {
                        @Override public AnalogElement measured() { return s; }
                        @Override public boolean toggleable() { return true; }
                        @Override public boolean isOn() { return s.isClosed(); }
                        @Override public void toggle(Simulator sim) {
                            s.setClosed(!s.isClosed());
                            sim.analog().markDiscontinuity();
                        }
                    };
                }));
        register(new PartDef("diode", "Diode", "Analog", "D rectifier silicon", "D",
                List.of(analog("anode", 0, 0), analog("cathode", 4, 0)),
                List.of(positive("is", "Saturation current", "10f", "A"),
                        positive("n", "Emission coefficient", "1", "")),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, false, null, ctx -> {
                    Diode d = new Diode(ctx.name(), ctx.node(0), ctx.node(1), ctx.number("is"), ctx.number("n"));
                    ctx.add(d);
                    return fixed(d);
                }));
        register(new PartDef(LED, "LED", "Analog", "light emitting diode lamp", "D",
                List.of(analog("anode", 0, 0), analog("cathode", 4, 0)),
                List.of(choice("color", "Colour", List.of("red", "green", "yellow", "blue", "white"))),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, false, "color", ctx -> {
                    Diode d = new Diode(ctx.name(), ctx.node(0), ctx.node(1), ledSaturationCurrent(ctx.text("color")), 2);
                    ctx.add(d);
                    return fixed(d);
                }));
        register(new PartDef("opamp", "Op-amp (ideal)", "Analog", "operational amplifier comparator", "U",
                List.of(analog("+", 0, -1), analog("−", 0, 1), analog("out", 4, 0)),
                List.of(positive("gain", "Open-loop gain", "100k", ""),
                        number("vPos", "Positive rail", "15", "V"),
                        number("vNeg", "Negative rail", "-15", "V")),
                new int[] {0, -2, 4, 2}, new int[][] {{2, -1}}, false, null, ctx -> {
                    OpAmp op = new OpAmp(ctx.name(), ctx.node(0), ctx.node(1), ctx.node(2),
                            ctx.number("gain"), ctx.number("vPos"), ctx.number("vNeg"));
                    ctx.add(op);
                    return fixed(op);
                }));
        register(new PartDef(AMMETER, "Current probe (ammeter)", "Measure", "current meter A probe", "A",
                List.of(analog("in", 0, 0), analog("out", 4, 0)), List.of(),
                TWO_PIN_BOUNDS, TWO_PIN_PATH, true, null, ctx -> {
                    VoltageSource s = new VoltageSource(ctx.name(), ctx.node(0), ctx.node(1), new Waveform.Dc(0));
                    ctx.add(s);
                    return fixed(s);
                }));
        register(new PartDef(VOLTAGE_PROBE, "Voltage probe", "Measure", "voltmeter scope channel P", "P",
                List.of(analog("in", 0, 0)), List.of(),
                new int[] {0, -2, 2, 0}, NO_PATH, false, null, ctx -> Binding.NONE));

        // Digital
        for (Gate.Type t : List.of(Gate.Type.AND, Gate.Type.OR, Gate.Type.XOR)) {
            register(new PartDef(t.name().toLowerCase(Locale.ROOT), t.name() + " gate", "Logic", "logic gate", "G",
                    List.of(in("A", 0, -1), in("B", 0, 1), out("Y", 4, 0)), List.of(delay),
                    new int[] {0, -2, 4, 2}, NO_PATH, false, null, ctx -> gate(ctx, t, 2)));
        }
        register(new PartDef("not", "NOT gate (inverter)", "Logic", "inverter logic gate", "G",
                List.of(in("A", 0, 0), out("Y", 4, 0)), List.of(delay),
                TWO_PIN_BOUNDS, NO_PATH, false, null, ctx -> gate(ctx, Gate.Type.NOT, 1)));
        register(new PartDef("buffer", "Buffer", "Logic", "logic gate", "G",
                List.of(in("A", 0, 0), out("Y", 4, 0)), List.of(delay),
                TWO_PIN_BOUNDS, NO_PATH, false, null, ctx -> gate(ctx, Gate.Type.BUFFER, 1)));
        register(new PartDef("logic-switch", "Logic switch", "Logic", "input toggle 0 1 button", "SW",
                List.of(out("Y", 2, 0)), List.of(flag("on", "On (1)", false)),
                new int[] {-1, -1, 2, 1}, NO_PATH, false, null, ctx -> {
                    LogicInput in = new LogicInput(ctx.name(), ctx.net(0), ctx.flag("on"));
                    ctx.add(in);
                    return new Binding() {
                        @Override public boolean toggleable() { return true; }
                        @Override public boolean isOn() { return in.isHigh(); }
                        @Override public void toggle(Simulator sim) { in.set(sim.digital(), !in.isHigh()); }
                    };
                }));
        register(new PartDef("clock", "Clock", "Logic", "oscillator square pulse timer", "CLK",
                List.of(out("Y", 2, 0)), List.of(positive("frequency", "Frequency", "1", "Hz")),
                new int[] {-1, -1, 2, 1}, NO_PATH, false, "frequency", ctx -> {
                    ctx.add(new Clock(ctx.name(), ctx.net(0), ctx.number("frequency")));
                    return Binding.NONE;
                }));
        register(new PartDef(LAMP, "Lamp", "Logic", "output light indicator", "L",
                List.of(in("A", 0, 0)), List.of(),
                new int[] {0, -1, 3, 1}, NO_PATH, false, null, ctx -> Binding.NONE));
        register(new PartDef("dff", "D flip-flop", "Logic", "register latch memory edge", "FF",
                List.of(in("D", 0, 0), in("CLK", 0, 2), out("Q", 5, 0), out("Q̅", 5, 2)), List.of(delay),
                new int[] {0, -1, 5, 3}, NO_PATH, false, null, ctx -> {
                    ctx.add(new FlipFlop(ctx.name(), FlipFlop.Type.D, new int[] {ctx.net(0), ctx.net(1)},
                            ctx.net(2), ctx.net(3), ctx.number("delay")));
                    return Binding.NONE;
                }));
        register(new PartDef("jkff", "JK flip-flop", "Logic", "toggle register memory edge", "FF",
                List.of(in("J", 0, 0), in("CLK", 0, 1), in("K", 0, 2), out("Q", 5, 0), out("Q̅", 5, 2)), List.of(delay),
                new int[] {0, -1, 5, 3}, NO_PATH, false, null, ctx -> {
                    ctx.add(new FlipFlop(ctx.name(), FlipFlop.Type.JK, new int[] {ctx.net(0), ctx.net(1), ctx.net(2)},
                            ctx.net(3), ctx.net(4), ctx.number("delay")));
                    return Binding.NONE;
                }));
    }
}
