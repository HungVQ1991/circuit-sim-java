package circuitsim.engine.digital;

/** Combinational gate with one output. */
public class Gate extends DigitalElement {
    public enum Type { AND, OR, XOR, NOT, BUFFER }

    private final Type type;

    public Gate(String name, Type type, int[] inputs, int output, double delay) {
        super(name, inputs, new int[] {output}, delay);
        if (inputs.length < 1) throw new IllegalArgumentException(type + " gate requires at least 1 input");
        if ((type == Type.NOT || type == Type.BUFFER) && inputs.length != 1) {
            throw new IllegalArgumentException(type + " gate requires exactly 1 input");
        }
        this.type = type;
    }

    @Override
    boolean isCombinational() { return true; }

    @Override
    protected void evaluate(DigitalSimulator sim) {
        Logic[] v = new Logic[inputs.length];
        for (int i = 0; i < v.length; i++) v[i] = in(sim, i);
        out(sim, 0, compute(type, v));
    }

    /** Truth function with unknown propagation: a controlling input wins over X (e.g. 0 AND X = 0). */
    public static Logic compute(Type type, Logic... v) {
        return switch (type) {
            case AND -> and(v);
            case OR -> or(v);
            case XOR -> xor(v);
            case NOT -> v[0].asInput().not();
            case BUFFER -> v[0].asInput();
        };
    }

    private static Logic and(Logic[] v) {
        boolean unknown = false;
        for (Logic l : v) {
            if (l == Logic.LOW) return Logic.LOW;
            if (l != Logic.HIGH) unknown = true;
        }
        return unknown ? Logic.X : Logic.HIGH;
    }

    private static Logic or(Logic[] v) {
        boolean unknown = false;
        for (Logic l : v) {
            if (l == Logic.HIGH) return Logic.HIGH;
            if (l != Logic.LOW) unknown = true;
        }
        return unknown ? Logic.X : Logic.LOW;
    }

    private static Logic xor(Logic[] v) {
        boolean odd = false;
        for (Logic l : v) {
            if (!l.isKnown()) return Logic.X;
            odd ^= l == Logic.HIGH;
        }
        return Logic.of(odd);
    }
}
