package circuitsim.engine.analog;

/** What an element needs to know while stamping: time, step and the current solution guess. */
public final class AnalogState {
    final int nodes;
    double time;
    double dt;
    boolean dc = true;
    double sourceScale = 1;
    boolean limited;
    int iteration;
    double stepStart;
    double[] x;
    double[] prev;

    AnalogState(int nodes, int size) {
        this.nodes = nodes;
        this.x = new double[size];
        this.prev = new double[size];
    }

    /** Time at the end of the step being solved (seconds). */
    public double time() { return time; }

    /** Step size in seconds; 0 during DC analysis. */
    public double dt() { return dt; }

    /** True during DC operating-point analysis (capacitors open, inductors shorted). */
    public boolean isDc() { return dc; }

    /** Factor applied to independent sources (used for source stepping in DC). */
    public double sourceScale() { return sourceScale; }

    /** Current Newton iteration index (0-based) within the active solve attempt. */
    public int iteration() { return iteration; }

    /** Time at the start of the active transient step (seconds). */
    public double stepStart() { return stepStart; }

    /** Voltage of a node in the current Newton guess. */
    public double v(int node) { return node == 0 ? 0 : x[node - 1]; }

    /** Branch current in the current Newton guess. */
    public double branch(int b) { return x[nodes + b]; }

    /** Elements call this when they limited a voltage step, so the iteration is not yet converged. */
    public void markLimited() { limited = true; }
}
