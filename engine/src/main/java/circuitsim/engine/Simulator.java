package circuitsim.engine;

import circuitsim.engine.analog.AnalogSolver;
import circuitsim.engine.digital.DigitalSimulator;

/**
 * Runs the analog solver and the digital engine on one time line.
 */
public final class Simulator {
    private final AnalogSolver analog;
    private final DigitalSimulator digital;
    private double time;

    /** Either side may be null when the circuit has no parts of that kind. */
    public Simulator(AnalogSolver analog, DigitalSimulator digital) {
        this.analog = analog;
        this.digital = digital;
        reset();
    }

    public AnalogSolver analog() { return analog; }

    public DigitalSimulator digital() { return digital; }

    public double time() { return time; }

    public void reset() {
        time = 0;
        if (analog != null) analog.reset();
        if (digital != null) digital.reset();
    }

    /** Computes the DC operating point at the current time (capacitors open, inductors shorted). */
    public void solveOperatingPoint() throws SimulationException {
        if (digital != null) digital.settleOperatingPoint();
        if (analog != null) analog.solveDc();
    }

    /** Advances simulated time by dt. */
    public void step(double dt) throws SimulationException {
        if (!(dt > 0) || !Double.isFinite(dt)) throw new IllegalArgumentException("Time step must be positive");
        double target = time + dt;
        if (analog != null) {
            analog.advance(dt);
            time = analog.time();
        } else {
            time = target;
        }
        if (digital != null) digital.runUntil(time);
    }
}
