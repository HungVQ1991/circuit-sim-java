package circuitsim.engine.analog;

public final class AnalogState {
    final int nodes;
    double time;
    double dt;
    boolean dc = true;
    double sourceScale = 1;
    boolean limited;
    int iteration;
    double[] x;
    double[] prev;

    AnalogState(int nodes, int size) {
        this.nodes = nodes;
        this.x = new double[size];
        this.prev = new double[size];
    }

    public double time() { return time; }

    public double dt() { return dt; }

    public boolean isDc() { return dc; }

    public double sourceScale() { return sourceScale; }

    public int iteration() { return iteration; }

    public double v(int node) { return node == 0 ? 0 : x[node - 1]; }

    public double branch(int b) { return x[nodes + b]; }

    public void markLimited() { limited = true; }
}
