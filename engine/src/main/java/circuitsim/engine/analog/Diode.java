package circuitsim.engine.analog;

/** Shockley diode (anode = pin 0, cathode = pin 1) solved with Newton-Raphson and junction voltage limiting. */
public class Diode extends AnalogElement {
    private static final double THERMAL_VOLTAGE = 0.025852;
    private static final double MAX_EXP_ARG = 40.0;
    private final double saturationCurrent;
    private final double nVt;
    private final double vCrit;
    private double vdLast;

    /**
     * @param saturationCurrent Is in amperes (1e-14 for a silicon diode)
     * @param emission          emission coefficient n (1 for an ideal junction)
     */
    public Diode(String name, int anode, int cathode, double saturationCurrent, double emission) {
        super(name, anode, cathode);
        if (!(saturationCurrent > 0) || !Double.isFinite(saturationCurrent)) {
            throw new IllegalArgumentException("Saturation current must be positive");
        }
        if (!(emission > 0) || !Double.isFinite(emission)) {
            throw new IllegalArgumentException("Emission coefficient must be positive");
        }
        this.saturationCurrent = saturationCurrent;
        this.nVt = emission * THERMAL_VOLTAGE;
        this.vCrit = nVt * Math.log(nVt / (Math.sqrt(2) * saturationCurrent));
    }

    @Override
    public boolean isNonlinear() { return true; }

    @Override
    public void reset() { vdLast = 0; }

    @Override
    public void stamp(Mna m, AnalogState s) {
        double vNew = s.v(n[0]) - s.v(n[1]);
        if (s.iteration() == 0) vdLast = vNew;
        double vd = limit(vNew, vdLast, s);
        vdLast = vd;
        double e = Math.exp(Math.min(vd / nVt, MAX_EXP_ARG));
        double id = diodeCurrent(vd);
        double gd = saturationCurrent * e / nVt + AnalogSolver.GMIN;
        m.conductance(n[0], n[1], gd);
        m.current(n[0], n[1], id - gd * vd);
    }

    /** SPICE-style pn-junction limiting keeps the exponential from overflowing between iterations. */
    private double limit(double vNew, double vOld, AnalogState s) {
        if (vNew > Math.max(vCrit, nVt) && Math.abs(vNew - vOld) > 2 * nVt) {
            double limited;
            if (vOld > 0) {
                double arg = 1 + (vNew - vOld) / nVt;
                limited = arg > 0 ? vOld + nVt * Math.log(arg) : vCrit;
            } else {
                limited = nVt * Math.log(vNew / nVt);
            }
            s.markLimited();
            return limited;
        }
        return vNew;
    }

    @Override
    public double current(AnalogState s) {
        return diodeCurrent(s.v(n[0]) - s.v(n[1]));
    }

    private double diodeCurrent(double vd) {
        double arg = vd / nVt;
        if (arg <= MAX_EXP_ARG) {
            return saturationCurrent * (Math.exp(arg) - 1) + AnalogSolver.GMIN * vd;
        }
        double e = Math.exp(MAX_EXP_ARG);
        return saturationCurrent * (e * (1 + arg - MAX_EXP_ARG) - 1) + AnalogSolver.GMIN * vd;
    }
}
