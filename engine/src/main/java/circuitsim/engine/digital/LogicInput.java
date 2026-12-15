package circuitsim.engine.digital;

/** A switch the user toggles to drive 0 or 1. */
public class LogicInput extends DigitalElement {
    private boolean initial;
    private boolean high;

    public LogicInput(String name, int output, boolean initial) {
        super(name, new int[0], new int[] {output}, 0);
        this.initial = initial;
        this.high = initial;
    }

    public boolean isHigh() { return high; }

    /** Changes the switch position; call from the simulation thread. */
    public void set(DigitalSimulator sim, boolean high) {
        this.high = high;
        sim.poke(this);
    }

    /** Updates both the current and initial switch position (used when editing properties live). */
    public void setInitial(DigitalSimulator sim, boolean high) {
        this.initial = high;
        set(sim, high);
    }

    @Override
    protected void reset() { high = initial; }

    @Override
    protected void evaluate(DigitalSimulator sim) { out(sim, 0, Logic.of(high)); }
}
