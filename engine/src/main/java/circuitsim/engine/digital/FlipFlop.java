package circuitsim.engine.digital;

/**
 * Rising-edge flip-flops. Q starts at 0.
 * D type: inputs D, CLK. JK type: inputs J, CLK, K. Outputs Q, Q̅.
 */
public class FlipFlop extends DigitalElement {
    public enum Type { D, JK }

    private final Type type;
    private Logic q = Logic.LOW;
    private Logic lastClock = Logic.X;

    public FlipFlop(String name, Type type, int[] inputs, int q, int qBar, double delay) {
        super(name, inputs, new int[] {q, qBar}, delay);
        if (inputs.length < (type == Type.JK ? 3 : 2)) {
            throw new IllegalArgumentException(type + " flip-flop requires at least " + (type == Type.JK ? 3 : 2) + " inputs");
        }
        this.type = type;
    }

    private int clockInput() { return 1; }

    @Override
    protected void reset() {
        q = Logic.LOW;
        lastClock = Logic.X;
    }

    @Override
    protected void start(DigitalSimulator sim) {
        lastClock = in(sim, clockInput());
        outImmediate(sim, 0, q);
        outImmediate(sim, 1, q.not());
    }

    @Override
    protected void evaluate(DigitalSimulator sim) {
        Logic clk = in(sim, clockInput());
        if (lastClock == Logic.LOW && clk == Logic.HIGH) {
            q = switch (type) {
                case D -> in(sim, 0);
                case JK -> next(in(sim, 0), in(sim, 2));
            };
        }
        lastClock = clk;
        drive(sim);
    }

    private Logic next(Logic j, Logic k) {
        if (!j.isKnown() || !k.isKnown()) return Logic.X;
        if (j == Logic.HIGH && k == Logic.HIGH) return q.not();
        if (j == Logic.HIGH) return Logic.HIGH;
        if (k == Logic.HIGH) return Logic.LOW;
        return q;
    }

    private void drive(DigitalSimulator sim) {
        out(sim, 0, q);
        out(sim, 1, q.not());
    }
}
