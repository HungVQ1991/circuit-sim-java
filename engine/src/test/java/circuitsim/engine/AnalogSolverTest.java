package circuitsim.engine;

import circuitsim.engine.analog.AnalogElement;
import circuitsim.engine.analog.AnalogSolver;
import circuitsim.engine.analog.Capacitor;
import circuitsim.engine.analog.Diode;
import circuitsim.engine.analog.Inductor;
import circuitsim.engine.analog.OpAmp;
import circuitsim.engine.analog.Resistor;
import circuitsim.engine.analog.Switch;
import circuitsim.engine.analog.VoltageSource;
import circuitsim.engine.analog.Waveform;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reference circuits compared with hand calculation (1% tolerance, as required). */
class AnalogSolverTest {
    private static String[] names(int n) {
        String[] s = new String[n];
        for (int i = 0; i < n; i++) s[i] = i == 0 ? "GND" : "N" + i;
        return s;
    }

    private static AnalogSolver solver(int nodes, AnalogElement... e) {
        return new AnalogSolver(List.of(e), names(nodes));
    }

    private static void assertWithin1Percent(double expected, double actual) {
        assertEquals(expected, actual, Math.abs(expected) * 0.01 + 1e-9, "expected " + expected + " got " + actual);
    }

    @Test
    void voltageDivider() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(10));
        var r1 = new Resistor("R1", 1, 2, 4700);
        var r2 = new Resistor("R2", 2, 0, 10_000);
        AnalogSolver s = solver(3, v, r1, r2);
        s.solveDc();
        assertWithin1Percent(10 * 10_000 / 14_700.0, s.voltage(2));
        assertWithin1Percent(10 / 14_700.0, s.current(r1));
        // The source delivers the current, so current into its + pin is negative.
        assertWithin1Percent(-10 / 14_700.0, s.current(v));
    }

    @Test
    void rcChargeMatchesExponential() throws Exception {
        double r = 1000, c = 1e-6, tau = r * c;
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(5));
        AnalogSolver s = solver(3, v, new Resistor("R1", 1, 2, r), new Capacitor("C1", 2, 0, c, 0));
        double dt = tau / 100;
        for (int k = 1; k <= 300; k++) {
            s.advance(dt);
            if (k % 50 == 0) assertWithin1Percent(5 * (1 - Math.exp(-k * dt / tau)), s.voltage(2));
        }
    }

    @Test
    void capacitorInitialVoltageDischarges() throws Exception {
        var c = new Capacitor("C1", 1, 0, 1e-6, 5);
        AnalogSolver s = solver(2, c, new Resistor("R1", 1, 0, 1000));
        for (int k = 0; k < 100; k++) s.advance(1e-5);
        assertWithin1Percent(5 * Math.exp(-1), s.voltage(1));
    }

    @Test
    void rlCurrentRise() throws Exception {
        double r = 100, l = 10e-3, tau = l / r;
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(1));
        var ind = new Inductor("L1", 2, 0, l, 0);
        AnalogSolver s = solver(3, v, new Resistor("R1", 1, 2, r), ind);
        for (int k = 0; k < 200; k++) s.advance(tau / 100);
        assertWithin1Percent(0.01 * (1 - Math.exp(-2)), s.current(ind));
    }

    @Test
    void seriesRlcStepResponse() throws Exception {
        double r = 10, l = 1e-3, c = 1e-6;
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(1));
        AnalogSolver s = solver(4, v, new Resistor("R1", 1, 2, r), new Inductor("L1", 2, 3, l, 0),
                new Capacitor("C1", 3, 0, c, 0));
        double alpha = r / (2 * l), w0 = 1 / Math.sqrt(l * c), wd = Math.sqrt(w0 * w0 - alpha * alpha);
        double dt = 1e-7;
        for (int k = 1; k <= 3000; k++) {
            s.advance(dt);
            if (k % 250 == 0) {
                double t = k * dt;
                double expected = 1 - Math.exp(-alpha * t) * (Math.cos(wd * t) + alpha / wd * Math.sin(wd * t));
                assertEquals(expected, s.voltage(3), 0.01, "at t=" + t);
            }
        }
    }

    @Test
    void inductorIsShortInDc() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(2));
        var ind = new Inductor("L1", 1, 2, 1e-3, 0);
        AnalogSolver s = solver(3, v, ind, new Resistor("R1", 2, 0, 100));
        s.solveDc();
        assertWithin1Percent(0.02, s.current(ind));
    }

    @Test
    void diodeForwardBiasSatisfiesKvl() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(5));
        var d = new Diode("D1", 1, 2, 1e-14, 1);
        AnalogSolver s = solver(3, v, d, new Resistor("R1", 2, 0, 1000));
        s.solveDc();
        double vOut = s.voltage(2);
        double vd = 5 - vOut;
        double expectedVd = 0.025852 * Math.log(vOut / 1000 / 1e-14 + 1);
        assertWithin1Percent(expectedVd, vd);
        assertTrue(vd > 0.6 && vd < 0.75);
    }

    @Test
    void halfWaveRectifierBlocksNegativeHalf() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Sine(5, 50, 0));
        AnalogSolver s = solver(3, v, new Diode("D1", 1, 2, 1e-14, 1), new Resistor("R1", 2, 0, 1000));
        double dt = 1e-5, peak = 0, minimum = 0;
        for (int k = 0; k < 2000; k++) {
            s.advance(dt);
            peak = Math.max(peak, s.voltage(2));
            minimum = Math.min(minimum, s.voltage(2));
        }
        double expectedPeak = 5 - 0.025852 * Math.log(peak / 1000 / 1e-14 + 1);
        assertWithin1Percent(expectedPeak, peak);
        assertTrue(minimum > -1e-3, "negative half must be blocked, got " + minimum);
    }

    @Test
    void nonInvertingAmplifier() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(0.5));
        var op = new OpAmp("U1", 1, 2, 3, 1e5, 15, -15);
        AnalogSolver s = solver(4, v, op, new Resistor("Rf", 3, 2, 10_000), new Resistor("Rg", 2, 0, 10_000));
        s.solveDc();
        assertWithin1Percent(1.0, s.voltage(3));
    }

    @Test
    void invertingAmplifierTransient() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Sine(1, 1000, 0));
        var op = new OpAmp("U1", 0, 2, 3, 1e5, 15, -15);
        AnalogSolver s = solver(4, v, op, new Resistor("Ri", 1, 2, 1000), new Resistor("Rf", 2, 3, 4700));
        for (int k = 1; k <= 100; k++) {
            s.advance(1e-5);
            double vin = Math.sin(2 * Math.PI * 1000 * k * 1e-5);
            assertEquals(-4.7 * vin, s.voltage(3), 0.047);
        }
    }

    @Test
    void opAmpSaturatesAtRails() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(1));
        var op = new OpAmp("U1", 1, 0, 2, 1e5, 5, 0);
        AnalogSolver s = solver(3, v, op, new Resistor("RL", 2, 0, 10_000));
        s.solveDc();
        assertWithin1Percent(5, s.voltage(2));
    }

    @Test
    void switchOpensAndCloses() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(5));
        var sw = new Switch("S1", 1, 2, false);
        AnalogSolver s = solver(3, v, sw, new Resistor("R1", 2, 0, 1000));
        s.solveDc();
        assertEquals(0, s.voltage(2), 1e-3);
        sw.setClosed(true);
        s.markDiscontinuity();
        s.advance(1e-6);
        assertWithin1Percent(5, s.voltage(2));
    }

    @Test
    void voltageSourceLoopIsReported() {
        AnalogSolver s = solver(2,
                new VoltageSource("V1", 1, 0, new Waveform.Dc(5)),
                new VoltageSource("V2", 1, 0, new Waveform.Dc(3)));
        SimulationException ex = assertThrows(SimulationException.class, s::solveDc);
        assertTrue(ex.getMessage().contains("cannot be solved"));
        assertTrue(ex.hint().contains("loop"));
    }

    @Test
    void opAmpRecoversFromSaturation() throws Exception {
        // Non-inverting amp (gain = 2) driven at 10 V (saturated at +15 V) and then 1 V (linear 2 V).
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(10));
        var op = new OpAmp("U1", 1, 2, 3, 1e5, 15, -15);
        AnalogSolver s = solver(4, v, op, new Resistor("Rf", 3, 2, 10_000), new Resistor("Rg", 2, 0, 10_000));
        s.solveDc();
        assertWithin1Percent(15.0, s.voltage(3));
        v.setWaveform(new Waveform.Dc(1));
        s.markDiscontinuity();
        s.advance(1e-5);
        assertWithin1Percent(2.0, s.voltage(3));
    }

    @Test
    void diodeReverseBiasCurrentAndOpenSwitchHighDynamicRange() throws Exception {
        var v = new VoltageSource("V1", 1, 0, new Waveform.Dc(-10));
        var d = new Diode("D1", 1, 2, 1e-14, 1);
        var r = new Resistor("R1", 2, 0, 1000);
        var sw = new Switch("S1", 2, 3, false);
        var r2 = new Resistor("R2", 3, 0, 1000);
        AnalogSolver s = solver(4, v, d, r, sw, r2);
        s.solveDc();
        // KCL: diode reverse current must match resistor current (no GMIN discrepancy).
        assertEquals(s.current(d), s.current(r) + s.current(sw), 1e-15);
        // Forward diode + open switch high dynamic range must not false-singularize LuSolver.
        var v2 = new VoltageSource("V2", 1, 0, new Waveform.Dc(5));
        AnalogSolver s2 = solver(4, v2, new Diode("D2", 1, 2, 1e-14, 1), new Resistor("R3", 2, 0, 10),
                new Switch("S2", 2, 3, false), new Resistor("R4", 3, 0, 1000));
        s2.solveDc();
        assertTrue(s2.voltage(2) > 3.5);
    }

    @Test
    void inductorReportsInitialCurrentAtReset() {
        var ind = new Inductor("L1", 1, 0, 1e-3, 0.25);
        AnalogSolver s = solver(2, ind, new Resistor("R1", 1, 0, 10));
        assertEquals(0.25, s.current(ind), 1e-12);
    }

    @Test
    void positiveFeedbackSchmittTriggerSwitchesCleanly() throws Exception {
        // Non-inverting Schmitt trigger: v+ = (vIn * 90k + vOut * 10k) / 100k, v- = 0, rails +-15 V.
        // Upper threshold +1.67 V, lower threshold -1.67 V.
        var vin = new VoltageSource("V1", 1, 0, new Waveform.Sine(3, 100, 0));
        var op = new OpAmp("U1", 2, 0, 3, 1e5, 15, -15);
        AnalogSolver s = solver(4, vin, op,
                new Resistor("R1", 1, 2, 10_000),
                new Resistor("Rf", 3, 2, 90_000),
                new Resistor("RL", 3, 0, 10_000));
        s.solveDc();
        double min = s.voltage(3), max = s.voltage(3);
        for (int k = 0; k < 200; k++) {
            s.advance(5e-5);
            min = Math.min(min, s.voltage(3));
            max = Math.max(max, s.voltage(3));
        }
        assertTrue(max > 14.5 && min < -14.5, "expected full Schmitt switching, got [" + min + ", " + max + "]");
    }

    @Test
    void failedLinearStepDoesNotAdvanceSolverTime() {
        // An ungrounded/singular element that only fails on transient? Test dt=0 rejection & singular branch time preservation.
        var s = solver(2,
                new VoltageSource("V1", 1, 0, new Waveform.Dc(5)),
                new VoltageSource("V2", 1, 0, new Waveform.Dc(3)));
        assertThrows(SimulationException.class, () -> s.advance(1e-3));
        assertEquals(0.0, s.time(), 0.0);
    }
}
