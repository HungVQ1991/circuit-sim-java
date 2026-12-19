package circuitsim.engine.digital;

import circuitsim.engine.SimulationException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

/** Event-driven logic simulator. When any net changes in a delta cycle, every part is re-evaluated. */
public final class DigitalSimulator {
    private record Driver(DigitalElement element, int output) {}

    private record Event(double time, long seq, DigitalElement element, int output, Logic value)
            implements Comparable<Event> {
        public int compareTo(Event o) {
            int c = Double.compare(time, o.time);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }

    private static final int MAX_DELTA_CYCLES = 1000;

    private final Logic[] value;
    private final List<List<Driver>> drivers = new ArrayList<>();
    private final List<DigitalElement> elements = new ArrayList<>();
    private final PriorityQueue<Event> queue = new PriorityQueue<>();
    private double time;
    private long seq;
    private boolean needsInit;
    private boolean zeroDelayMode;

    public DigitalSimulator(int netCount) {
        value = new Logic[netCount];
        for (int i = 0; i < netCount; i++) drivers.add(new ArrayList<>());
        Arrays.fill(value, Logic.Z);
    }

    public int netCount() { return value.length; }

    public void add(DigitalElement e) {
        elements.add(e);
        for (int i = 0; i < e.outputs.length; i++) {
            if (e.outputs[i] >= 0) drivers.get(e.outputs[i]).add(new Driver(e, i));
        }
    }

    public void reset() {
        time = 0;
        seq = 0;
        needsInit = true;
        zeroDelayMode = false;
        queue.clear();
        Arrays.fill(value, Logic.Z);
        for (DigitalElement e : elements) {
            e.clearOutputs();
            e.reset();
        }
        for (DigitalElement e : elements) {
            if (!e.isCombinational()) e.start(this);
        }
    }

    public double time() { return time; }

    public Logic value(int net) { return value[net]; }

    /** Time of the next pending event, or +∞. */
    public double nextEventTime() {
        return queue.isEmpty() ? Double.POSITIVE_INFINITY : queue.peek().time;
    }

    void schedule(DigitalElement e, int output, Logic v, double delay) {
        if (e.scheduled[output] == v) return;
        e.scheduled[output] = v;
        // A newer value replaces any change still pending on this output.
        queue.removeIf(ev -> ev.element == e && ev.output == output);
        if (e.driven[output] == v) return;
        double d = zeroDelayMode ? 0 : delay;
        queue.add(new Event(time + d, ++seq, e, output, v));
    }

    /** Asks for {@link DigitalElement#wake} to be called at time t, replacing any earlier request. */
    public void wakeAt(DigitalElement e, double t) {
        if (!(t >= time) || !Double.isFinite(t)) {
            throw new IllegalArgumentException("Wake time must not be before current time");
        }
        queue.removeIf(ev -> ev.element == e && ev.output < 0);
        queue.add(new Event(t, ++seq, e, -1, null));
    }

    /** Re-evaluates a part after an outside change, such as a user toggling a switch. */
    public void poke(DigitalElement e) { e.evaluate(this); }

    /** Settles combinational and t=0 logic using zero gate delay (used for DC operating point). */
    public void settleOperatingPoint() throws SimulationException {
        zeroDelayMode = true;
        try {
            runUntil(time);
        } finally {
            zeroDelayMode = false;
        }
    }

    /** Processes all events up to and including time t. */
    public void runUntil(double t) throws SimulationException {
        if (needsInit) {
            // Phase 1: settle what the stateful parts drove in reset(); phase 2: start the gates on those values.
            needsInit = false;
            drainDeltaCyclesAt(time, true);
            for (DigitalElement e : elements) {
                if (e.isCombinational()) e.start(this);
            }
        }
        while (!queue.isEmpty() && queue.peek().time <= t) {
            double now = queue.peek().time;
            time = Math.max(time, now);
            drainDeltaCyclesAt(now, false);
        }
        time = Math.max(time, t);
    }

    private void drainDeltaCyclesAt(double now, boolean initializing) throws SimulationException {
        int cycles = 0;
        while (!queue.isEmpty() && queue.peek().time <= now) {
            if (++cycles > MAX_DELTA_CYCLES) {
                throw new SimulationException(
                        "The logic never settles: parts keep changing each other with no delay.",
                        "Break the feedback loop, or give a gate in the loop a delay greater than 0.",
                        queue.peek().element.name());
            }
            deltaCycle(initializing);
        }
    }

    /** One delta cycle: apply due events, resolve every net, then re-evaluate every part if anything changed. */
    private void deltaCycle(boolean initializing) {
        double now = queue.peek().time;
        List<DigitalElement> wakes = new ArrayList<>();
        while (!queue.isEmpty() && queue.peek().time <= now) {
            Event ev = queue.poll();
            if (ev.output < 0) wakes.add(ev.element);
            else ev.element.driven[ev.output] = ev.value;
        }
        boolean anyChanged = false;
        for (int net = 0; net < value.length; net++) {
            Logic v = Logic.Z;
            for (Driver d : drivers.get(net)) v = Logic.resolve(v, d.element.driven[d.output]);
            if (v != value[net]) {
                value[net] = v;
                anyChanged = true;
            }
        }
        for (DigitalElement e : wakes) e.wake(this);
        if (anyChanged) {
            for (DigitalElement e : elements) {
                if (!initializing || !e.isCombinational()) e.evaluate(this);
            }
        }
    }
}
