package circuitsim.engine.analog;

/** Capacitor with backward-Euler companion model; open circuit in DC. */
public class Capacitor extends AnalogElement {
    private double capacitance;
    private final double initialVoltage;
    private double vHist;
    private double iHist;
    private double geq;
    private double ieq;

    public Capacitor(String name, int a, int b, double capacitance, double initialVoltage) {
        super(name, a, b);
        setCapacitance(capacitance);
        if (!Double.isFinite(initialVoltage)) throw new IllegalArgumentException("Initial voltage must be finite");
        this.initialVoltage = initialVoltage;
        reset();
    }

    public final void setCapacitance(double c) {
        if (!(c > 0) || !Double.isFinite(c)) throw new IllegalArgumentException("Capacitance must be positive");
        this.capacitance = c;
    }

    @Override
    public void reset() {
        vHist = initialVoltage;
        iHist = 0;
        geq = 0;
        ieq = 0;
    }

    @Override
    public void stamp(Mna m, AnalogState s) {
        if (s.isDc()) {
            geq = 0;
            ieq = 0;
            return;
        }
        geq = capacitance / s.dt();
        ieq = geq * vHist;
        m.conductance(n[0], n[1], geq);
        m.current(n[0], n[1], -ieq);
    }

    @Override
    public void accept(AnalogState s) {
        double v = s.v(n[0]) - s.v(n[1]);
        iHist = s.isDc() ? 0 : geq * v - ieq;
        vHist = v;
    }

    @Override
    public double current(AnalogState s) {
        return iHist;
    }
}
