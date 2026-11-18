package circuitsim.engine.analog;

/** Dense Gaussian elimination with partial pivoting. Good enough for a few hundred unknowns. */
final class LuSolver {
    /** Thrown when the matrix is singular; {@code column} is the unknown that could not be determined. */
    static final class SingularException extends Exception {
        final int column;

        SingularException(int column) {
            super(null, null, false, false);
            this.column = column;
        }
    }

    private LuSolver() {}

    /** Solves a·x = b. Both arrays are destroyed; the solution is returned in b. */
    static void solve(double[][] a, double[] b) throws SingularException {
        int n = b.length;
        double[] rowScale = new double[n];
        for (int r = 0; r < n; r++) {
            double max = 0;
            for (int c = 0; c < n; c++) {
                double v = Math.abs(a[r][c]);
                if (!Double.isFinite(v)) throw new SingularException(r);
                if (v > max) max = v;
            }
            if (!(max > 0)) throw new SingularException(r);
            rowScale[r] = max;
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            double bestScaled = Math.abs(a[col][col]) / rowScale[col];
            for (int r = col + 1; r < n; r++) {
                double s = Math.abs(a[r][col]) / rowScale[r];
                if (s > bestScaled) {
                    bestScaled = s;
                    pivot = r;
                }
            }
            if (!(bestScaled > 1e-15)) throw new SingularException(col);
            if (pivot != col) {
                double[] tr = a[pivot]; a[pivot] = a[col]; a[col] = tr;
                double tb = b[pivot]; b[pivot] = b[col]; b[col] = tb;
                double ts = rowScale[pivot]; rowScale[pivot] = rowScale[col]; rowScale[col] = ts;
            }
            double[] prow = a[col];
            if (!Double.isFinite(prow[col]) || prow[col] == 0) throw new SingularException(col);
            double inv = 1.0 / prow[col];
            for (int r = col + 1; r < n; r++) {
                double[] row = a[r];
                double f = row[col] * inv;
                if (f == 0) continue;
                row[col] = 0;
                for (int c = col + 1; c < n; c++) row[c] -= f * prow[c];
                b[r] -= f * b[col];
            }
        }
        for (int r = n - 1; r >= 0; r--) {
            double s = b[r];
            double[] row = a[r];
            for (int c = r + 1; c < n; c++) s -= row[c] * b[c];
            b[r] = s / row[r];
        }
    }
}
