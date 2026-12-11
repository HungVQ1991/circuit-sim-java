package circuitsim.engine;

import circuitsim.engine.digital.Clock;
import circuitsim.engine.digital.DigitalSimulator;
import circuitsim.engine.digital.FlipFlop;
import circuitsim.engine.digital.Gate;
import circuitsim.engine.digital.Logic;
import circuitsim.engine.digital.LogicInput;
import org.junit.jupiter.api.Test;

import static circuitsim.engine.digital.Logic.HIGH;
import static circuitsim.engine.digital.Logic.LOW;
import static circuitsim.engine.digital.Logic.X;
import static circuitsim.engine.digital.Logic.Z;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DigitalSimulatorTest {
    private static final double DELAY = 1e-9;

    @Test
    void gateTruthTables() {
        Logic[][] inputs = {{LOW, LOW}, {LOW, HIGH}, {HIGH, LOW}, {HIGH, HIGH}};
        String and = "0001", or = "0111", xor = "0110";
        for (int i = 0; i < 4; i++) {
            Logic a = inputs[i][0], b = inputs[i][1];
            assertEquals(and.charAt(i), Gate.compute(Gate.Type.AND, a, b).symbol());
            assertEquals(or.charAt(i), Gate.compute(Gate.Type.OR, a, b).symbol());
            assertEquals(xor.charAt(i), Gate.compute(Gate.Type.XOR, a, b).symbol());
        }
        assertEquals(HIGH, Gate.compute(Gate.Type.NOT, LOW));
    }

    @Test
    void unknownsPropagateUnlessControlled() {
        assertEquals(LOW, Gate.compute(Gate.Type.AND, LOW, X));
        assertEquals(X, Gate.compute(Gate.Type.AND, HIGH, X));
        assertEquals(HIGH, Gate.compute(Gate.Type.OR, HIGH, Z));
        assertEquals(X, Gate.compute(Gate.Type.XOR, HIGH, Z));
        assertEquals(X, Gate.compute(Gate.Type.NOT, Z));
    }

    @Test
    void floatingInputGivesUnknownOutput() throws Exception {
        // net 0: driven by switch; net 1: floating; net 2: AND output
        DigitalSimulator sim = new DigitalSimulator(3);
        sim.add(new LogicInput("S1", 0, true));
        sim.add(new Gate("G1", Gate.Type.AND, new int[] {0, 1}, 2, DELAY));
        sim.reset();
        sim.runUntil(1e-6);
        assertEquals(Z, sim.value(1));
        assertEquals(X, sim.value(2));
    }

    @Test
    void fullAdderTruthTable() throws Exception {
        // nets: 0 A, 1 B, 2 Cin, 3 A^B, 4 SUM, 5 A&B, 6 (A^B)&Cin, 7 COUT
        DigitalSimulator sim = new DigitalSimulator(8);
        LogicInput a = new LogicInput("A", 0, false), b = new LogicInput("B", 1, false), c = new LogicInput("C", 2, false);
        sim.add(a);
        sim.add(b);
        sim.add(c);
        sim.add(new Gate("X1", Gate.Type.XOR, new int[] {0, 1}, 3, DELAY));
        sim.add(new Gate("X2", Gate.Type.XOR, new int[] {3, 2}, 4, DELAY));
        sim.add(new Gate("A1", Gate.Type.AND, new int[] {0, 1}, 5, DELAY));
        sim.add(new Gate("A2", Gate.Type.AND, new int[] {3, 2}, 6, DELAY));
        sim.add(new Gate("O1", Gate.Type.OR, new int[] {5, 6}, 7, DELAY));
        sim.reset();
        double t = 0;
        for (int v = 0; v < 8; v++) {
            a.set(sim, (v & 1) != 0);
            b.set(sim, (v & 2) != 0);
            c.set(sim, (v & 4) != 0);
            t += 1e-6;
            sim.runUntil(t);
            int sum = Integer.bitCount(v);
            assertEquals(Logic.of((sum & 1) == 1), sim.value(4), "sum for " + v);
            assertEquals(Logic.of(sum >= 2), sim.value(7), "carry for " + v);
        }
    }

    @Test
    void dFlipFlopCapturesOnRisingEdge() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(4);
        LogicInput d = new LogicInput("D", 0, true);
        LogicInput clk = new LogicInput("CLK", 1, false);
        sim.add(d);
        sim.add(clk);
        sim.add(new FlipFlop("FF", FlipFlop.Type.D, new int[] {0, 1}, 2, 3, DELAY));
        sim.reset();
        sim.runUntil(1e-6);
        assertEquals(LOW, sim.value(2));
        clk.set(sim, true);
        sim.runUntil(2e-6);
        assertEquals(HIGH, sim.value(2));
        assertEquals(LOW, sim.value(3));
        d.set(sim, false);
        sim.runUntil(3e-6);
        assertEquals(HIGH, sim.value(2), "no edge, Q holds");
    }

    @Test
    void jkFlipFlopToggles() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(5);
        sim.add(new LogicInput("J", 0, true));
        sim.add(new LogicInput("K", 2, true));
        sim.add(new Clock("CLK", 1, 1000));
        sim.add(new FlipFlop("FF", FlipFlop.Type.JK, new int[] {0, 1, 2}, 3, 4, DELAY));
        sim.reset();
        sim.runUntil(0.6e-3);
        assertEquals(HIGH, sim.value(3));
        sim.runUntil(1.6e-3);
        assertEquals(LOW, sim.value(3));
    }

    @Test
    void conflictingDriversGiveUnknown() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(1);
        sim.add(new LogicInput("A", 0, true));
        sim.add(new LogicInput("B", 0, false));
        sim.reset();
        sim.runUntil(0);
        assertEquals(X, sim.value(0));
    }

    @Test
    void ringOscillatorWithDelayRuns() throws Exception {
        // An AND+NOT feedback loop oscillates once enabled, because each gate delay is greater than 0.
        DigitalSimulator ring = new DigitalSimulator(3);
        LogicInput enable = new LogicInput("EN", 1, false);
        ring.add(enable);
        ring.add(new Gate("A1", Gate.Type.AND, new int[] {0, 1}, 2, DELAY));
        ring.add(new Gate("N1", Gate.Type.NOT, new int[] {2}, 0, DELAY));
        ring.reset();
        ring.runUntil(1e-8);
        enable.set(ring, true);
        ring.runUntil(1e-7);
        assertEquals(true, ring.value(0).isKnown());
    }

    @Test
    void zeroDelayLoopIsDetected() {
        DigitalSimulator sim = new DigitalSimulator(3);
        LogicInput enable = new LogicInput("EN", 1, false);
        sim.add(enable);
        sim.add(new Gate("A1", Gate.Type.AND, new int[] {0, 1}, 2, 0));
        sim.add(new Gate("N1", Gate.Type.NOT, new int[] {2}, 0, 0));
        sim.reset();
        SimulationException ex = assertThrows(SimulationException.class, () -> {
            sim.runUntil(0);
            enable.set(sim, true);
            sim.runUntil(1e-6);
        });
        assertTrue("A1".equals(ex.culprit()) || "N1".equals(ex.culprit()));
    }

    @Test
    void unconnectedFlipFlopOutputDoesNotCrashAndIsDefinedAtZero() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(3);
        sim.add(new LogicInput("D", 0, true));
        sim.add(new LogicInput("CLK", 1, false));
        sim.add(new FlipFlop("FF", FlipFlop.Type.D, new int[] {0, 1}, 2, -1, DELAY));
        sim.reset();
        sim.runUntil(0);
        assertEquals(LOW, sim.value(2));
    }

    @Test
    void reducingGateDelayCancelsStaleEvent() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(2);
        LogicInput in = new LogicInput("IN", 0, false);
        Gate g = new Gate("G1", Gate.Type.BUFFER, new int[] {0}, 1, 100e-9);
        sim.add(in);
        sim.add(g);
        sim.reset();
        sim.runUntil(10e-9);
        in.set(sim, true); // schedules HIGH at t = 110 ns
        sim.runUntil(20e-9);
        g.setDelay(5e-9);
        in.set(sim, false); // cancels 110 ns HIGH, schedules LOW at t = 25 ns
        sim.runUntil(150e-9);
        assertEquals(LOW, sim.value(1));
        in.set(sim, true);
        sim.runUntil(170e-9);
        assertEquals(HIGH, sim.value(1));
    }

    @Test
    void startupDoesNotEmitSpuriousXGlitchOnDelayedGates() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(3);
        sim.add(new LogicInput("IN", 0, true));
        sim.add(new Gate("B1", Gate.Type.BUFFER, new int[] {0}, 1, 10e-9));
        sim.add(new Gate("A1", Gate.Type.AND, new int[] {0, 1}, 2, 10e-9));
        sim.reset();
        sim.runUntil(15e-9);
        assertEquals(HIGH, sim.value(1));
        sim.runUntil(25e-9);
        assertEquals(HIGH, sim.value(2));
    }

    @Test
    void liveClockFrequencyChangeReschedulesImmediately() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(1);
        Clock clk = new Clock("CLK", 0, 0.01); // 50 s half-period
        sim.add(clk);
        sim.reset();
        sim.runUntil(1e-3);
        clk.setFrequency(1000, sim); // 0.5 ms half-period
        sim.runUntil(1.6e-3);
        assertEquals(HIGH, sim.value(0));
    }

    @Test
    void nextEventTimeDiscardsCancelledClockWakes() throws Exception {
        DigitalSimulator sim = new DigitalSimulator(1);
        Clock clk = new Clock("CLK", 0, 1000); // wake at 0.5 ms
        sim.add(clk);
        sim.reset();
        sim.runUntil(1e-6);
        assertEquals(0.5e-3, sim.nextEventTime(), 1e-12);
        clk.setFrequency(1, sim); // new wake at 1e-6 + 0.5 s; old 0.5 ms wake must be ignored
        assertEquals(1e-6 + 0.5, sim.nextEventTime(), 1e-9);
    }
}
