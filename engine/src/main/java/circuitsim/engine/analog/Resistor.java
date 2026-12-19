package circuitsim.engine.analog;

public final class Resistor extends AnalogElement {
    private double resistance;

    public Resistor(String name, int a, int b, double resistance) {
        super(name, a, b);
        setResistance(resistance);
    }

    public final void setResistance(double resistance) {
        if (!(resistance > 0) || !Double.isFinite(resistance)) {
            throw new IllegalArgumentException("Resistance must be positive");
        }
        this.resistance = resistance;
    }

    @Override
    public void stamp(Mna m, AnalogState s) {
        m.conductance(n[0], n[1], 1 / resistance);
    }

    @Override
    public double current(AnalogState s) {
        return (s.v(n[0]) - s.v(n[1])) / resistance;
    }
}
