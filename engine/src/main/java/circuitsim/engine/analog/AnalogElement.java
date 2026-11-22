package circuitsim.engine.analog;

/**
 * A circuit element that stamps itself into the MNA equations. New components are added by
 * subclassing this; the solver itself never changes.
 */
public abstract class AnalogElement {
    private final String name;
    protected final int[] n;
    protected int branch = -1;

    protected AnalogElement(String name, int... nodes) {
        this.name = name;
        this.n = nodes.clone();
    }

    public String name() { return name; }

    public int[] nodes() { return n.clone(); }

    /** Number of extra branch-current unknowns this element needs. */
    public int branchCount() { return 0; }

    final void assignBranch(int first) { branch = first; }

    /** Adds this element's contribution to the equations for the current Newton iteration. */
    public abstract void stamp(Mna m, AnalogState s);

    /** True if the element needs Newton iteration. */
    public boolean isNonlinear() { return false; }

    /** Called once a DC point or time step has been accepted. */
    public void accept(AnalogState s) {}

    /** Restores the initial state. */
    public void reset() {}

    /** Current flowing into pin 0 and through the element to pin 1 (amperes). */
    public abstract double current(AnalogState s);

    /** Next time after t where the element changes abruptly; the solver steps exactly onto it. */
    public double nextBreakpoint(double t) { return Double.POSITIVE_INFINITY; }
}
