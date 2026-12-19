package circuitsim.engine.analog;

public abstract class AnalogElement {
    private final String name;
    protected final int[] n;
    protected int branch = -1;

    protected AnalogElement(String name, int... nodes) {
        this.name = name;
        this.n = nodes.clone();
    }

    public String name() { return name; }

    public int[] nodes() { return n.clone(); }

    public int branchCount() { return 0; }

    final void assignBranch(int first) { branch = first; }

    public abstract void stamp(Mna m, AnalogState s);

    public boolean isNonlinear() { return false; }

    public void accept(AnalogState s) {}

    public void reset() {}

    public abstract double current(AnalogState s);
}
