package circuitsim.engine.analog;

/** Time-dependent value of an independent source. */
public sealed interface Waveform {
    double value(double t);

    /** Value used at the end of an integration step [tStart, tEnd] (defaults to {@link #value(double)}). */
    default double valueAtStepEnd(double tStart, double tEnd) { return value(tEnd); }

    default double nextBreakpoint(double t) { return Double.POSITIVE_INFINITY; }

    record Dc(double level) implements Waveform {
        public Dc {
            if (!Double.isFinite(level)) throw new IllegalArgumentException("DC level must be finite");
        }

        public double value(double t) { return level; }
    }

    /** offset + amplitude·sin(2π·f·t). */
    record Sine(double amplitude, double frequency, double offset) implements Waveform {
        public Sine {
            if (!Double.isFinite(amplitude) || !Double.isFinite(offset)
                    || !Double.isFinite(frequency) || !(frequency >= 0)) {
                throw new IllegalArgumentException("Sine waveform parameters must be valid");
            }
        }

        public double value(double t) { return offset + amplitude * Math.sin(2 * Math.PI * frequency * t); }
    }
}
