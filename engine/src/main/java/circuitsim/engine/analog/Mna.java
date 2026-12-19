package circuitsim.engine.analog;

import java.util.Arrays;

public final class Mna {
    final int nodes;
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

    public int nodeRow(int node) { return node - 1; }

    public int branchRow(int branch) { return nodes + branch; }

    public void add(int row, int col, double v) {
        if (row >= 0 && col >= 0) a[row][col] += v;
    }

    public void addRhs(int row, double v) {
        if (row >= 0) b[row] += v;
    }

    public void conductance(int n1, int n2, double g) {
        int r1 = nodeRow(n1), r2 = nodeRow(n2);
        add(r1, r1, g);
        add(r2, r2, g);
        add(r1, r2, -g);
        add(r2, r1, -g);
    }

    public void current(int n1, int n2, double i) {
        addRhs(nodeRow(n1), -i);
        addRhs(nodeRow(n2), i);
    }

    public void branchIncidence(int n1, int n2, int branch) {
        int br = branchRow(branch);
        add(nodeRow(n1), br, 1);
        add(nodeRow(n2), br, -1);
    }

    public void voltageSource(int n1, int n2, int branch, double v) {
        branchIncidence(n1, n2, branch);
        int br = branchRow(branch);
        add(br, nodeRow(n1), 1);
        add(br, nodeRow(n2), -1);
        b[br] += v;
    }
}
