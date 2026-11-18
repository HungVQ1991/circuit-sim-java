package circuitsim.engine;

/**
 * A simulation failure explained in plain language, with a suggested fix.
 * The simulator stops safely when this is thrown; no partial results are published.
 */
public class SimulationException extends Exception {
    private final String hint;
    private final String culprit;

    public SimulationException(String message, String hint, String culprit) {
        super(message);
        this.hint = hint;
        this.culprit = culprit;
    }

    /** A suggested fix the user can try. */
    public String hint() { return hint; }

    /** Name of the node or element where the problem was detected, or null. */
    public String culprit() { return culprit; }
}
