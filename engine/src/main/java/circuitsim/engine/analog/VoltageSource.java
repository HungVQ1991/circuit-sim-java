package circuitsim.engine.analog;

/** Ideal voltage source: v(pin0) − v(pin1) = waveform(t). Also used as an ammeter with 0 V. */
public class VoltageSource extends AnalogElement {
    private Waveform waveform;

    public VoltageSource(String name, int plus, int minus, Waveform waveform) {
        super(name, plus, minus);
        this.waveform = waveform;
    }

    public void setWaveform(Waveform waveform) { this.waveform = waveform; }

    @Override
    public int branchCount() { return 1; }

    @Override
    public void stamp(Mna m, AnalogState s) {
        double v = s.isDc() ? waveform.value(s.time()) : waveform.valueAtStepEnd(s.stepStart(), s.time());
        m.voltageSource(n[0], n[1], branch, v * s.sourceScale());
    }

    /** Current flowing into the + pin through the source (negative while the source delivers power). */
    @Override
    public double current(AnalogState s) {
        return s.branch(branch);
    }

    @Override
    public double nextBreakpoint(double t) { return waveform.nextBreakpoint(t); }
}
