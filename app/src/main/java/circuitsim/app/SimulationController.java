package circuitsim.app;

import circuitsim.core.model.Circuit;
import circuitsim.core.netlist.CircuitCompiler;
import circuitsim.core.netlist.CompiledCircuit;
import circuitsim.core.netlist.Problem;
import circuitsim.core.netlist.Snapshot;
import circuitsim.engine.SimulationException;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the simulation on the JavaFX thread. {@link #tick()} is called once per frame and does at most
 * {@link #BUDGET_NS} of work, so the window stays responsive. Results are exposed as immutable snapshots.
 */
final class SimulationController {
    enum State { STOPPED, RUNNING, PAUSED, FAILED }

    /** Called when the state or problems change. */
    interface Listener {
        void stateChanged(State state, String message, List<Problem> problems);
    }

    private static final long TICK_MS = 16;
    private static final long BUDGET_NS = 8_000_000;

    private final Listener listener;
    private State state = State.STOPPED;
    private CompiledCircuit compiled;
    private Snapshot latest;
    private long revision = -1;
    private double targetTime;
    private List<Problem> problems = List.of();

    SimulationController(Listener listener) { this.listener = listener; }

    State state() { return state; }

    boolean isActive() { return state == State.RUNNING || state == State.PAUSED; }

    /** Latest results, or null when there are none (stopped, or after an error). */
    Snapshot latest() { return latest; }

    CompiledCircuit compiled() { return compiled; }

    /** True if the running simulation was built from this document revision. */
    boolean matches(long docRevision) { return compiled != null && revision == docRevision; }

    // ------------------------------------------------------------ commands

    void run(Circuit circuit, long docRevision) {
        if (state == State.RUNNING) return;
        if (!ensureCompiled(circuit, docRevision)) return;
        targetTime = compiled.time();
        setState(State.RUNNING, "Running", problems);
    }

    void pause() {
        if (state != State.RUNNING) return;
        setState(State.PAUSED, "Paused");
    }

    /** Stops and discards the simulation; values return to their initial state. */
    void reset(String message) {
        compiled = null;
        revision = -1;
        targetTime = 0;
        latest = null;
        setState(State.STOPPED, message == null ? "Stopped" : message, List.of());
    }

    /** Flips a switch in the running or paused simulation. */
    void toggle(String componentId) {
        if (!isActive() || compiled == null) return;
        compiled.toggle(componentId);
        latest = compiled.snapshot();
    }

    void shutdown() { reset(null); }

    /** Advances the simulation by one frame's worth of circuit time. Called by the UI's AnimationTimer. */
    void tick() {
        if (state != State.RUNNING || compiled == null) return;
        CompiledCircuit cc = compiled;
        double dt = cc.settings().timeStep();
        double slice = cc.settings().speed() * TICK_MS / 1000.0;
        targetTime = Math.min(targetTime + slice, cc.time() + Math.max(dt * 2, slice * 4));
        double stop = cc.settings().stopTime();
        if (stop > 0) targetTime = Math.min(targetTime, stop);
        long start = System.nanoTime();
        try {
            while (cc.time() < targetTime - dt * 1e-6 && System.nanoTime() - start < BUDGET_NS) {
                cc.step();
            }
        } catch (SimulationException e) {
            fail(e);
            return;
        } catch (RuntimeException e) {
            fail(unexpected(e));
            return;
        }
        latest = cc.snapshot();
        if (stop > 0 && cc.time() >= stop - dt * 1e-6) {
            setState(State.PAUSED, "Reached the stop time");
        }
    }

    // ------------------------------------------------------------ internals

    private boolean ensureCompiled(Circuit circuit, long docRevision) {
        if (compiled != null && revision == docRevision && state != State.FAILED) return true;
        reset(null);
        CircuitCompiler.Result result = CircuitCompiler.compile(circuit.copy());
        if (!result.ok()) {
            setState(State.STOPPED, "Fix the problems listed below before running", result.problems());
            return false;
        }
        compiled = result.compiled();
        revision = docRevision;
        latest = compiled.snapshot();
        problems = result.problems();
        return true;
    }

    private static SimulationException unexpected(RuntimeException e) {
        return new SimulationException("The simulation stopped unexpectedly: " + e,
                "Reset and try again; please report this with your circuit file.", null);
    }

    private void fail(SimulationException e) {
        latest = null; // never show values from a failed step
        List<String> ids = new ArrayList<>();
        // Element names are component ids, so the part can be highlighted.
        if (e.culprit() != null) ids.add(e.culprit());
        Problem p = Problem.error(e.getMessage(), e.hint() == null ? "" : e.hint(), ids);
        setState(State.FAILED, "Stopped: " + e.getMessage(), List.of(p));
    }

    private void setState(State s, String message) {
        setState(s, message, problems);
    }

    private void setState(State s, String message, List<Problem> list) {
        state = s;
        problems = List.copyOf(list);
        listener.stateChanged(s, message, problems);
    }
}
