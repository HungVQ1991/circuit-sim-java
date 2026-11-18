package circuitsim.engine.digital;

import java.util.Arrays;

/**
 * A digital part connected to nets by index (-1 = unconnected). Subclasses read inputs and drive outputs
 * in {@link #evaluate}; the simulator re-evaluates a part only when one of its inputs changes.
 */
public abstract class DigitalElement {
    private final String name;
    final int[] inputs;
    final int[] outputs;
    private double delay;
    final Logic[] scheduled;
    final Logic[] driven;
    final long[] pendingSeq;
    long pendingWakeSeq;

    protected DigitalElement(String name, int[] inputs, int[] outputs, double delay) {
        this.name = name;
        this.inputs = inputs.clone();
        this.outputs = outputs.clone();
        this.scheduled = new Logic[outputs.length];
        this.driven = new Logic[outputs.length];
        this.pendingSeq = new long[outputs.length];
        setDelay(delay);
        clearOutputs();
    }

    public String name() { return name; }

    public double delay() { return delay; }

    public void setDelay(double delay) {
        if (!(delay >= 0) || !Double.isFinite(delay)) throw new IllegalArgumentException("Delay must not be negative");
        this.delay = delay;
    }

    final void clearOutputs() {
        Arrays.fill(scheduled, Logic.Z);
        Arrays.fill(driven, Logic.Z);
        Arrays.fill(pendingSeq, 0L);
        pendingWakeSeq = 0L;
    }

    boolean isCombinational() { return false; }

    /** Recomputes outputs from inputs. */
    protected abstract void evaluate(DigitalSimulator sim);

    /** Restores the initial internal state (flip-flop contents, switch position). */
    protected void reset() {}

    /** Called at time 0 after reset; by default evaluates once so outputs get defined values. */
    protected void start(DigitalSimulator sim) { evaluate(sim); }

    /** Timer callback requested with {@link DigitalSimulator#wakeAt}. */
    protected void wake(DigitalSimulator sim) {}

    protected final Logic in(DigitalSimulator sim, int i) {
        int net = inputs[i];
        return net < 0 ? Logic.X : sim.value(net).asInput();
    }

    protected final void out(DigitalSimulator sim, int i, Logic v) {
        sim.schedule(this, i, v, delay);
    }

    protected final void outImmediate(DigitalSimulator sim, int i, Logic v) {
        sim.schedule(this, i, v, 0);
    }

    /** The value this element currently drives on output i. */
    public Logic output(int i) { return driven[i]; }
}
