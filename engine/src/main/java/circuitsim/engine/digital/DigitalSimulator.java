package circuitsim.engine.digital;

import circuitsim.engine.SimulationException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/** Event-driven logic simulator. Only parts whose inputs changed are re-evaluated. */
public final class DigitalSimulator {
    /** Notified when a net's resolved value changes. */
    public interface NetListener {
        void changed(double time, Logic value);
    }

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
    private final List<List<DigitalElement>> fanout = new ArrayList<>();
    private final List<List<NetListener>> listeners = new ArrayList<>();
    private final List<DigitalElement> elements = new ArrayList<>();
    private final PriorityQueue<Event> queue = new PriorityQueue<>();
    private double time;
    private long seq;
    private long changeCount;
    private boolean needsInit;
    private boolean zeroDelayMode;

    public DigitalSimulator(int netCount) {
        value = new Logic[netCount];
        for (int i = 0; i < netCount; i++) {
            drivers.add(new ArrayList<>());
            fanout.add(new ArrayList<>());
            listeners.add(new ArrayList<>());
        }
        Arrays.fill(value, Logic.Z);
    }

    public int netCount() { return value.length; }

    public void add(DigitalElement e) {
        elements.add(e);
        for (int i = 0; i < e.outputs.length; i++) {
            if (e.outputs[i] >= 0) drivers.get(e.outputs[i]).add(new Driver(e, i));
        }
        for (int net : e.inputs) {
            if (net >= 0 && !fanout.get(net).contains(e)) fanout.get(net).add(e);
        }
    }

    public void listen(int net, NetListener l) { listeners.get(net).add(l); }

    /** Number of parts driving a net (used to warn about conflicting outputs). */
    public int driverCount(int net) { return drivers.get(net).size(); }

    public void reset() {
        time = 0;
        seq = 0;
        changeCount = 0;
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

    public long changeCount() { return changeCount; }

    public double time() { return time; }

    public Logic value(int net) { return value[net]; }

    /** Time of the next live pending event, or +∞. */
    public double nextEventTime() {
        Event e = peekLive();
        return e == null ? Double.POSITIVE_INFINITY : e.time;
    }

    private Event peekLive() {
        while (!queue.isEmpty()) {
            Event e = queue.peek();
            boolean live = e.output < 0 ? e.seq == e.element.pendingWakeSeq : e.seq == e.element.pendingSeq[e.output];
            if (live) return e;
            queue.poll();
        }
        return null;
    }

    void schedule(DigitalElement e, int output, Logic v, double delay) {
        if (e.scheduled[output] == v) return;
        e.scheduled[output] = v;
        long s = ++seq;
        e.pendingSeq[output] = s;
        if (e.driven[output] == v) return;
        double d = zeroDelayMode ? 0 : delay;
        queue.add(new Event(time + d, s, e, output, v));
    }

    /** Asks for {@link DigitalElement#wake} to be called at time t. */
    public void wakeAt(DigitalElement e, double t) {
        if (!(t >= time) || !Double.isFinite(t)) {
            throw new IllegalArgumentException("Wake time must not be before current time");
        }
        long s = ++seq;
        e.pendingWakeSeq = s;
        queue.add(new Event(t, s, e, -1, null));
    }

    /** Re-evaluates a part after an outside change, such as a user toggling a switch. */
    public void poke(DigitalElement e) { e.evaluate(this); }

    /** Settles combinational and t=0 logic using zero gate delay (used for DC operating point). */
    public void settleOperatingPoint() throws SimulationException {
        settleOperatingPoint(null);
    }

    /** Runs {@code preAction} and settles resulting logic using zero gate delay. */
    public void settleOperatingPoint(Runnable preAction) throws SimulationException {
        zeroDelayMode = true;
        try {
            if (preAction != null) preAction.run();
            runUntil(time);
        } finally {
            zeroDelayMode = false;
        }
    }

    /** Processes all events up to and including time t. */
    public void runUntil(double t) throws SimulationException {
        if (needsInit) {
            needsInit = false;
            drainDeltaCyclesAt(time);
            for (DigitalElement e : elements) {
                if (e.isCombinational()) e.start(this);
            }
        }
        while (!queue.isEmpty() && queue.peek().time <= t) {
            double now = queue.peek().time;
            time = Math.max(time, now);
            drainDeltaCyclesAt(now);
        }
        time = Math.max(time, t);
    }

    private void drainDeltaCyclesAt(double now) throws SimulationException {
        int cycles = 0;
        while (!queue.isEmpty() && queue.peek().time <= now) {
            if (++cycles > MAX_DELTA_CYCLES) {
                throw new SimulationException(
                        "The logic never settles: parts keep changing each other with no delay.",
                        "Break the feedback loop, or give a gate in the loop a delay greater than 0.",
                        queue.peek().element.name());
            }
            deltaCycle();
        }
    }

    private void deltaCycle() {
        double now = queue.peek().time;
        Set<Integer> touched = new LinkedHashSet<>();
        List<DigitalElement> wakes = new ArrayList<>();
        while (!queue.isEmpty() && queue.peek().time <= now) {
            Event ev = queue.poll();
            if (ev.output < 0) {
                if (ev.seq == ev.element.pendingWakeSeq) wakes.add(ev.element);
            } else if (ev.seq == ev.element.pendingSeq[ev.output]) {
                ev.element.driven[ev.output] = ev.value;
                int net = ev.element.outputs[ev.output];
                if (net >= 0) touched.add(net);
            }
        }
        Set<DigitalElement> toEvaluate = new LinkedHashSet<>();
        for (int net : touched) {
            Logic v = Logic.Z;
            for (Driver d : drivers.get(net)) v = Logic.resolve(v, d.element.driven[d.output]);
            if (v != value[net]) {
                value[net] = v;
                changeCount++;
                toEvaluate.addAll(fanout.get(net));
                for (NetListener l : listeners.get(net)) l.changed(time, v);
            }
        }
        for (DigitalElement e : wakes) e.wake(this);
        for (DigitalElement e : toEvaluate) e.evaluate(this);
    }
}
