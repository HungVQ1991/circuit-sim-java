package circuitsim.engine;

public final class SimulationException extends Exception {
    private final String hint;
    private final String culprit;

    public SimulationException(String message, String hint, String culprit) {
        super(message);
        this.hint = hint;
        this.culprit = culprit;
    }

    public String hint() { return hint; }

    public String culprit() { return culprit; }
}
