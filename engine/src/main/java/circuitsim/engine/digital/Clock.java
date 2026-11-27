package circuitsim.engine.digital;

/** Square-wave source: starts low and toggles every half period. */
public class Clock extends DigitalElement {
    private double frequency;
    private boolean high;
    private double phaseOrigin;
    private long halfCycles;

    public Clock(String name, int output, double frequency) {
        super(name, new int[0], new int[] {output}, 0);
        setFrequency(frequency);
    }

    public final void setFrequency(double frequency) {
        if (!(frequency > 0) || !Double.isFinite(frequency)) {
            throw new IllegalArgumentException("Frequency must be positive");
        }
        this.frequency = frequency;
    }

    public void setFrequency(double frequency, DigitalSimulator sim) {
        setFrequency(frequency);
        if (sim != null) {
            phaseOrigin = sim.time();
            halfCycles = 0;
            scheduleNext(sim);
        }
    }

    @Override
    protected void reset() {
        high = false;
        phaseOrigin = 0;
        halfCycles = 0;
    }

    @Override
    protected void start(DigitalSimulator sim) {
        phaseOrigin = sim.time();
        halfCycles = 0;
        evaluate(sim);
        scheduleNext(sim);
    }

    @Override
    protected void wake(DigitalSimulator sim) {
        high = !high;
        evaluate(sim);
        scheduleNext(sim);
    }

    private void scheduleNext(DigitalSimulator sim) {
        halfCycles++;
        sim.wakeAt(this, phaseOrigin + halfCycles * (0.5 / frequency));
    }

    @Override
    protected void evaluate(DigitalSimulator sim) { out(sim, 0, Logic.of(high)); }
}
