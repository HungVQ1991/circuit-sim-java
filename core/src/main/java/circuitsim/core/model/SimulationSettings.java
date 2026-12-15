package circuitsim.core.model;

/**
 * @param timeStep analog time step in seconds
 * @param stopTime the simulation pauses at this time; 0 runs until paused
 * @param speed    simulated seconds per real second while running
 */
public record SimulationSettings(double timeStep, double stopTime, double speed) {
    public static final SimulationSettings DEFAULT = new SimulationSettings(10e-6, 0, 10e-3);

    public SimulationSettings {
        if (!Double.isFinite(timeStep) || !(timeStep > 0)) {
            throw new IllegalArgumentException("The time step must be greater than 0.");
        }
        if (!Double.isFinite(stopTime) || !(stopTime >= 0)) {
            throw new IllegalArgumentException("The stop time must not be negative.");
        }
        if (!Double.isFinite(speed) || !(speed > 0)) {
            throw new IllegalArgumentException("The speed must be greater than 0.");
        }
    }
}
