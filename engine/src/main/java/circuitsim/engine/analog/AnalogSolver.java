package circuitsim.engine.analog;

import circuitsim.engine.SimulationException;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** DC operating point and transient analysis using MNA, companion models and Newton-Raphson. */
public final class AnalogSolver {
    static final double GMIN = 1e-12;
    private static final int MAX_ITERATIONS = 150;
    private static final int MAX_HALVINGS = 12;

    private final List<AnalogElement> elements;
    private final String[] nodeNames;
    private final Mna mna;
    private final AnalogState st;
    private final boolean nonlinear;
    private int worstRow = -1;

    /**
     * @param nodeNames names of nodes 0..n (index 0 is ground), used in error messages
     */
    public AnalogSolver(List<AnalogElement> elements, String[] nodeNames) {
        this.elements = List.copyOf(elements);
        this.nodeNames = nodeNames.clone();
        int nodes = nodeNames.length - 1;
        int branches = 0;
        boolean nl = false;
        for (AnalogElement e : this.elements) {
            if (e.branchCount() > 0) {
                e.assignBranch(branches);
                branches += e.branchCount();
            }
            nl |= e.isNonlinear();
        }
        this.nonlinear = nl;
        this.mna = new Mna(nodes, branches);
        this.st = new AnalogState(nodes, mna.size);
        reset();
    }

    public void reset() {
        Arrays.fill(st.x, 0);
        Arrays.fill(st.prev, 0);
        st.time = 0;
        st.dc = true;
        for (AnalogElement e : elements) e.reset();
    }

    /** Call after an abrupt change (switch toggled, value edited). */
    public void markDiscontinuity() {}

    public double time() { return st.time; }

    public int nodeCount() { return mna.nodes + 1; }

    public double voltage(int node) { return node == 0 ? 0 : st.prev[node - 1]; }

    public double current(AnalogElement e) {
        double[] saved = st.x;
        st.x = st.prev;
        try {
            return e.current(st);
        } finally {
            st.x = saved;
        }
    }

    public double nextBreakpoint(double t) {
        double bp = Double.POSITIVE_INFINITY;
        for (AnalogElement e : elements) bp = Math.min(bp, e.nextBreakpoint(t));
        return bp;
    }

    /** Solves the DC operating point at the current time and makes it the start of transient analysis. */
    public void solveDc() throws SimulationException {
        st.dc = true;
        st.dt = 0;
        st.stepStart = st.time;
        st.x = st.prev.clone();
        st.sourceScale = 1;
        if (!newton(false)) {
            // Source stepping: ramp all sources up from zero, using each solution as the next guess.
            st.x = new double[mna.size];
            boolean ok = true;
            for (int k = 1; k <= 10 && ok; k++) {
                st.sourceScale = k / 10.0;
                ok = newton(true);
            }
            st.sourceScale = 1;
            if (!ok) throw lastFailure != null ? lastFailure : convergenceError("the DC operating point");
        }
        accept();
    }

    /** Advances the transient analysis by dt, splitting at source breakpoints and halving if Newton fails. */
    public void advance(double dt) throws SimulationException {
        if (!(dt > 0) || !Double.isFinite(dt)) throw new IllegalArgumentException("Time step must be positive");
        double target = st.time + dt;
        double eps = Math.min(dt * 0.25, Math.max(Math.ulp(target), dt * 1e-12));
        while (st.time < target - eps) {
            double lookEps = Math.max(Math.ulp(st.time), dt * 1e-15);
            double bp = nextBreakpoint(st.time + lookEps);
            double next = Math.min(target, bp);
            double stepDt = next - st.time;
            if (stepDt <= 0) break;
            advanceSegment(stepDt, 0);
            if (Math.abs(st.time - bp) <= Math.max(eps, lookEps)) markDiscontinuity();
        }
    }

    private void advanceSegment(double dt, int depth) throws SimulationException {
        if (tryStep(dt)) return;
        if (depth >= MAX_HALVINGS) {
            throw lastFailure != null ? lastFailure : convergenceError("time " + String.format(Locale.ROOT, "%.4g s", st.time + dt));
        }
        advanceSegment(dt / 2, depth + 1);
        advanceSegment(dt / 2, depth + 1);
    }

    private boolean tryStep(double dt) throws SimulationException {
        double t0 = st.time, prevDt = st.dt, prevStepStart = st.stepStart;
        boolean prevDc = st.dc;
        st.dc = false;
        st.dt = dt;
        st.stepStart = t0;
        st.time = t0 + dt;
        st.x = st.prev.clone();
        boolean accepted = false;
        try {
            if (newton(true)) {
                accept();
                accepted = true;
                return true;
            }
            return false;
        } finally {
            if (!accepted) {
                st.time = t0;
                st.dt = prevDt;
                st.stepStart = prevStepStart;
                st.dc = prevDc;
            }
        }
    }

    private void accept() {
        st.prev = st.x.clone();
        for (AnalogElement e : elements) e.accept(st);
    }

    private SimulationException lastFailure;

    private boolean newton(boolean allowRetry) throws SimulationException {
        lastFailure = null;
        int iterations = nonlinear ? MAX_ITERATIONS : 1;
        for (int iter = 0; iter < iterations; iter++) {
            st.iteration = iter;
            mna.clear();
            for (int i = 0; i < mna.nodes; i++) mna.a[i][i] += GMIN;
            st.limited = false;
            for (AnalogElement e : elements) e.stamp(mna, st);
            double[] rhs = mna.b.clone();
            double[][] a = new double[mna.size][];
            for (int i = 0; i < mna.size; i++) a[i] = mna.a[i].clone();
            try {
                LuSolver.solve(a, rhs);
            } catch (LuSolver.SingularException ex) {
                String who = unknownName(ex.column);
                SimulationException err = new SimulationException(
                        "The circuit cannot be solved near " + who + ".",
                        "Look for voltage sources or inductors connected in a loop, or a source shorted by a wire.",
                        who);
                if (!nonlinear || (!allowRetry && iter == 0)) throw err;
                lastFailure = err;
                return false;
            }
            double maxErr = 0;
            int worst = -1;
            for (int i = 0; i < rhs.length; i++) {
                if (!Double.isFinite(rhs[i])) {
                    SimulationException err = new SimulationException(
                            "The simulation produced an invalid value near " + unknownName(i) + ".",
                            "Check for extreme component values, or reduce the time step.",
                            unknownName(i));
                    if (!nonlinear || (!allowRetry && iter == 0)) throw err;
                    lastFailure = err;
                    return false;
                }
                double tol = 1e-6 * Math.max(Math.abs(rhs[i]), Math.abs(st.x[i])) + (i < mna.nodes ? 1e-9 : 1e-12);
                double err = Math.abs(rhs[i] - st.x[i]) / tol;
                if (err > maxErr) {
                    maxErr = err;
                    worst = i;
                }
            }
            st.x = rhs;
            if (!nonlinear) return true;
            if (iter > 0 && maxErr <= 1 && !st.limited) return true;
            worstRow = worst;
        }
        return false;
    }

    private SimulationException convergenceError(String where) {
        String who = worstRow >= 0 ? unknownName(worstRow) : "the circuit";
        return new SimulationException(
                "The simulation did not converge at " + where + " (problem near " + who + ").",
                "Try a smaller time step, add a series resistor to diodes and LEDs, or check op-amp feedback.",
                who);
    }

    private String unknownName(int row) {
        if (row < mna.nodes) return "node " + nodeNames[row + 1];
        int b = row - mna.nodes;
        for (AnalogElement e : elements) {
            if (e.branch >= 0 && b >= e.branch && b < e.branch + e.branchCount()) return e.name();
        }
        return "branch " + b;
    }
}
