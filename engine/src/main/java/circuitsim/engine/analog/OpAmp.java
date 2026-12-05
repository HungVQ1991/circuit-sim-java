package circuitsim.engine.analog;

/**
 * Near-ideal op-amp: infinite input impedance, zero output impedance, very high gain and an output
 * that saturates smoothly at the supply rails. Pins: 0 = non-inverting (+), 1 = inverting (−), 2 = output.
 */
public class OpAmp extends AnalogElement {
    private final double gain;
    private final double mid;
    private final double half;
    private final double center;
    private final double band;
    private double vdLast;
    private int crossings;
    private int snaps;

    public OpAmp(String name, int plus, int minus, int out, double gain, double vMax, double vMin) {
        super(name, plus, minus, out);
        if (!(gain > 0) || !Double.isFinite(gain)) throw new IllegalArgumentException("Gain must be positive");
        if (!Double.isFinite(vMax) || !Double.isFinite(vMin) || !(vMax > vMin)) {
            throw new IllegalArgumentException("Positive rail must be above negative rail");
        }
        this.gain = gain;
        this.mid = (vMax + vMin) / 2;
        this.half = (vMax - vMin) / 2;
        this.center = mid / gain;
        this.band = half / gain;
    }

    @Override
    public int branchCount() { return 1; }

    @Override
    public boolean isNonlinear() { return true; }

    @Override
    public void reset() {
        vdLast = 0;
        crossings = 0;
        snaps = 0;
    }

    private double output(double vd) {
        return mid + half * Math.tanh((gain * vd - mid) / half);
    }

    private double slope(double vd) {
        double t = Math.tanh((gain * vd - mid) / half);
        return gain * (1 - t * t);
    }

    @Override
    public void stamp(Mna m, AnalogState s) {
        double vd = s.v(n[0]) - s.v(n[1]);
        if (s.iteration() == 0) {
            vdLast = vd;
            crossings = 0;
            snaps = 0;
        }
        // Only snap across the linear band after a real reversal (crossings >= 2) so positive-feedback switching is unblocked.
        if ((vdLast - center) * (vd - center) < 0 && Math.abs(vd - vdLast) > 4 * band) {
            crossings++;
            if (crossings >= 2 && snaps < 3) {
                vd = center;
                snaps++;
                s.markLimited();
            } else if (crossings > 6) {
                double maxStep = Math.max(4 * band, 0.25 * Math.abs(vdLast - center));
                vd = vdLast + Math.copySign(maxStep, vd - vdLast);
                s.markLimited();
            }
        }
        vdLast = vd;
        double g = slope(vd);
        // Output branch: v(out) − g·(v+ − v−) = f(vd) − g·vd ; branch current flows out of the output pin into ground.
        m.branchIncidence(n[2], 0, branch);
        int br = m.branchRow(branch);
        m.add(br, m.nodeRow(n[2]), 1);
        m.add(br, m.nodeRow(n[0]), -g);
        m.add(br, m.nodeRow(n[1]), g);
        m.addRhs(br, output(vd) - g * vd);
    }

    /** Current flowing into the output pin (negative while the op-amp sources current). */
    @Override
    public double current(AnalogState s) {
        return s.branch(branch);
    }
}
