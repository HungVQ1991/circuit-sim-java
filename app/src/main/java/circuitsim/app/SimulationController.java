package circuitsim.app;

import circuitsim.core.model.Circuit;
import circuitsim.core.netlist.CircuitCompiler;
import circuitsim.core.netlist.CompiledCircuit;
import circuitsim.core.netlist.Problem;
import circuitsim.core.netlist.Snapshot;
import circuitsim.engine.SimulationException;
import javafx.application.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs the simulation on a background thread so the window stays responsive. The UI thread calls the
 * public methods; results come back as immutable snapshots.
 */
final class SimulationController {
    enum State { STOPPED, RUNNING, PAUSED, FAILED }

    /** Called on the UI thread when the state or problems change. */
    interface Listener {
        void stateChanged(State state, String message, List<Problem> problems);
    }

    private record Published(int gen, Snapshot snapshot) {}

    private record Loop(int gen, ScheduledFuture<?> future) {}

    private static final long TICK_MS = 16;
    private static final long BUDGET_NS = 12_000_000;

    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "simulation");
        t.setDaemon(true);
        return t;
    });
    private final AtomicReference<Published> latest = new AtomicReference<>();
    private final AtomicReference<Loop> loopRef = new AtomicReference<>();
    private final Listener listener;
    private volatile State state = State.STOPPED;
    private final AtomicInteger generation = new AtomicInteger();
    private CompiledCircuit compiled;      // touched by the simulation thread once running
    private long revision = -1;
    private double targetTime;

    SimulationController(Listener listener) { this.listener = listener; }

    State state() { return state; }

    boolean isActive() { return state == State.RUNNING || state == State.PAUSED; }

    /** Latest results, or null when there are none (stopped, or after an error). */
    Snapshot latest() {
        Published p = latest.get();
        return p != null && p.gen() == generation.get() ? p.snapshot() : null;
    }

    CompiledCircuit compiled() { return compiled; }

    /** True if the running simulation was built from this document revision. */
    boolean matches(long docRevision) { return compiled != null && revision == docRevision; }

    // ------------------------------------------------------------ commands from the UI thread

    void run(Circuit circuit, long docRevision) {
        if (state == State.RUNNING || exec.isShutdown()) return;
        if (!ensureCompiled(circuit, docRevision)) return;
        int gen = generation.get();
        CompiledCircuit cc = compiled;
        targetTime = cc.time();
        setState(State.RUNNING, "Running", problems);
        try {
            loopRef.set(new Loop(gen, exec.scheduleWithFixedDelay(() -> tick(gen, cc), 0, TICK_MS, TimeUnit.MILLISECONDS)));
        } catch (RejectedExecutionException ignored) {
            cancelLoop(gen);
        }
    }

    void pause() {
        if (state != State.RUNNING) return;
        cancelLoop();
        setState(State.PAUSED, "Paused");
    }

    /** Stops and discards the simulation; values return to their initial state. */
    void reset(String message) {
        cancelLoop();
        generation.incrementAndGet();
        compiled = null;
        revision = -1;
        targetTime = 0;
        latest.set(null);
        setState(State.STOPPED, message == null ? "Stopped" : message, List.of());
    }

    /** Flips a switch in the running simulation. */
    void toggle(String componentId) {
        if (!isActive() || exec.isShutdown()) return;
        int gen = generation.get();
        CompiledCircuit cc = compiled;
        executeAsync(() -> {
            if (gen != generation.get()) return;
            cc.toggle(componentId);
            publish(gen, cc);
        });
    }

    void shutdown() {
        cancelLoop();
        generation.incrementAndGet();
        exec.shutdownNow();
    }

    private void executeAsync(Runnable task) {
        if (exec.isShutdown()) return;
        try {
            exec.execute(task);
        } catch (RejectedExecutionException ignored) {
            // shutting down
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
        Snapshot initial = compiled.snapshot();
        latest.set(new Published(generation.get(), initial));
        problems = result.problems();
        return true;
    }

    private List<Problem> problems = List.of();

    private void tick(int gen, CompiledCircuit cc) {
        if (gen != generation.get()) return;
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
            fail(gen, e);
            return;
        } catch (RuntimeException e) {
            fail(gen, unexpected(e));
            return;
        }
        publish(gen, cc);
        if (stop > 0 && cc.time() >= stop - dt * 1e-6) {
            cancelLoop(gen);
            Platform.runLater(() -> {
                if (gen == generation.get() && state == State.RUNNING) {
                    setState(State.PAUSED, "Reached the stop time");
                }
            });
        }
    }

    private static SimulationException unexpected(RuntimeException e) {
        return new SimulationException("The simulation stopped unexpectedly: " + e,
                "Reset and try again; please report this with your circuit file.", null);
    }

    private void publish(int gen, CompiledCircuit cc) {
        if (gen != generation.get()) return;
        Snapshot snap = cc.snapshot();
        if (gen == generation.get()) {
            latest.updateAndGet(cur -> cur == null || cur.gen() <= gen ? new Published(gen, snap) : cur);
        }
    }

    private void fail(int gen, SimulationException e) {
        cancelLoop(gen);
        if (!generation.compareAndSet(gen, gen + 1)) return;
        int failedGen = gen + 1;
        latest.getAndUpdate(p -> p != null && p.gen() == gen ? null : p); // never show values from a failed step
        Platform.runLater(() -> {
            if (generation.get() != failedGen) return;
            List<String> ids = new ArrayList<>();
            // Element names are component ids, so the part can be highlighted.
            if (e.culprit() != null) ids.add(e.culprit());
            Problem p = Problem.error(e.getMessage(), e.hint() == null ? "" : e.hint(), ids);
            setState(State.FAILED, "Stopped: " + e.getMessage(), List.of(p));
        });
    }

    private void cancelLoop() {
        Loop cur = loopRef.getAndSet(null);
        if (cur != null) cur.future().cancel(false);
    }

    private void cancelLoop(int gen) {
        Loop cur = loopRef.get();
        if (cur != null && cur.gen() == gen && loopRef.compareAndSet(cur, null)) {
            cur.future().cancel(false);
        }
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
