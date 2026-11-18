package circuitsim.engine.analog;

import java.util.Arrays;

/**
 * Modified nodal analysis system A·x = b. Unknowns are node voltages (node 1..n; node 0 is ground)
 * followed by branch currents of voltage-defined elements.
 */
public final class Mna {
    final int nodes;   // excluding ground
    final int size;
    final double[][] a;
    final double[] b;

    Mna(int nodes, int branches) {
        this.nodes = nodes;
        this.size = nodes + branches;
        this.a = new double[size][size];
        this.b = new double[size];
    }

    void clear() {
        for (double[] row : a) Arrays.fill(row, 0);
        Arrays.fill(b, 0);
    }

    /** Matrix row of a node, or -1 for ground. */
    public int nodeRow(int node) { return node - 1; }

    /** Matrix row of a branch current. */
    public int branchRow(int branch) { return nodes + branch; }

    public void add(int row, int col, double v) {
        if (row >= 0 && col >= 0) a[row][col] += v;
    }

    public void addRhs(int row, double v) {
        if (row >= 0) b[row] += v;
    }

    /** Conductance g between nodes n1 and n2. */
    public void conductance(int n1, int n2, double g) {
        int r1 = nodeRow(n1), r2 = nodeRow(n2);
        add(r1, r1, g);
        add(r2, r2, g);
        add(r1, r2, -g);
        add(r2, r1, -g);
    }

    /** Current i flowing from n1 through the element to n2. */
    public void current(int n1, int n2, double i) {
        addRhs(nodeRow(n1), -i);
        addRhs(nodeRow(n2), i);
    }

    /**
     * KCL entries for a branch current that flows from n1 through the element to n2.
     * The caller adds the branch equation itself.
     */
    public void branchIncidence(int n1, int n2, int branch) {
        int br = branchRow(branch);
        add(nodeRow(n1), br, 1);
        add(nodeRow(n2), br, -1);
    }

    /** Ideal voltage source: v(n1) − v(n2) = v; its branch current flows from n1 through the source to n2. */
    public void voltageSource(int n1, int n2, int branch, double v) {
        branchIncidence(n1, n2, branch);
        int br = branchRow(branch);
        add(br, nodeRow(n1), 1);
        add(br, nodeRow(n2), -1);
        b[br] += v;
    }
}
