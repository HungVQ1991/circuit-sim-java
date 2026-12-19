package circuitsim.engine.analog;

public final class Switch extends AnalogElement {
    static final double R_ON = 1e-3;
    static final double R_OFF = 1e9;
    private boolean initiallyClosed;
    private boolean closed;
    private boolean solvedClosed;

    public Switch(String name, int a, int b, boolean closed) {
        super(name, a, b);
        this.initiallyClosed = closed;
        this.closed = closed;
        this.solvedClosed = closed;
    }

    public boolean isClosed() { return closed; }

    public void setClosed(boolean closed) { this.closed = closed; }

    public void setInitiallyClosed(boolean closed) {
        this.initiallyClosed = closed;
        this.closed = closed;
    }

    @Override
    public void reset() {
        closed = initiallyClosed;
        solvedClosed = closed;
    }

    @Override
    public void stamp(Mna m, AnalogState s) {
        m.conductance(n[0], n[1], 1 / (closed ? R_ON : R_OFF));
    }

    @Override
    public void accept(AnalogState s) { solvedClosed = closed; }

    @Override
    public double current(AnalogState s) {
        return (s.v(n[0]) - s.v(n[1])) / (solvedClosed ? R_ON : R_OFF);
    }
}
