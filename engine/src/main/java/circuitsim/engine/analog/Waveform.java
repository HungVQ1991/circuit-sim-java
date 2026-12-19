package circuitsim.engine.analog;

public sealed interface Waveform {
    double value(double t);

    record Dc(double level) implements Waveform {
        public Dc {
            if (!Double.isFinite(level)) throw new IllegalArgumentException("DC level must be finite");
        }

        public double value(double t) { return level; }
    }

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
