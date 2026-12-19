package circuitsim.engine.digital;

import java.util.Arrays;

public abstract class DigitalElement {
    private final String name;
    final int[] inputs;
    final int[] outputs;
    private double delay;
    final Logic[] scheduled;
    final Logic[] driven;

    protected DigitalElement(String name, int[] inputs, int[] outputs, double delay) {
        this.name = name;
        this.inputs = inputs.clone();
        this.outputs = outputs.clone();
        this.scheduled = new Logic[outputs.length];
        this.driven = new Logic[outputs.length];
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
    }

    boolean isCombinational() { return false; }

    protected abstract void evaluate(DigitalSimulator sim);

    protected void reset() {}

    protected void start(DigitalSimulator sim) { evaluate(sim); }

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

    public Logic output(int i) { return driven[i]; }
}
