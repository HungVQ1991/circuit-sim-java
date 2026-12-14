package circuitsim.core;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.netlist.CircuitCompiler;
import circuitsim.core.netlist.Problem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompilerTest {
    private static void wire(Circuit c, int... xy) {
        java.util.ArrayList<Point> pts = new java.util.ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) pts.add(new Point(xy[i], xy[i + 1]));
        c.wires().add(Wire.route(pts));
    }

    private static boolean has(List<Problem> problems, boolean error, String text, String id) {
        return problems.stream().anyMatch(p -> p.isError() == error && p.message().contains(text)
                && (id == null || p.componentIds().contains(id)));
    }

    @Test
    void missingGroundIsAnError() {
        Circuit c = new Circuit();
        Edits.place(c, "dc-voltage", 0, 0, 1);
        Edits.place(c, "resistor", 0, 0, 1); // same pins, in parallel
        var r = CircuitCompiler.compile(c);
        assertFalse(r.ok());
        assertTrue(has(r.problems(), true, "no ground", null));
    }

    @Test
    void shortedSourceIsHighlighted() {
        Circuit c = new Circuit();
        Edits.place(c, "dc-voltage", 0, 0, 0);
        Edits.place(c, "ground", 4, 0, 0);
        wire(c, 0, 0, 0, 2, 4, 2, 4, 0);
        var r = CircuitCompiler.compile(c);
        assertFalse(r.ok());
        assertTrue(has(r.problems(), true, "shorted", "V1"));
    }

    @Test
    void parallelVoltageSourcesAreAnError() {
        Circuit c = new Circuit();
        Edits.place(c, "dc-voltage", 0, 0, 1);
        Edits.place(c, "dc-voltage", 4, 0, 1);
        Edits.place(c, "ground", 0, 4, 0);
        wire(c, 0, 0, 4, 0);
        wire(c, 0, 4, 4, 4);
        var r = CircuitCompiler.compile(c);
        assertTrue(has(r.problems(), true, "loop", "V2"));
    }

    @Test
    void floatingNodeAndLoosePinAreFlagged() {
        Circuit c = new Circuit();
        Edits.place(c, "dc-voltage", 0, 0, 1);  // + (0,0), - (0,4)
        Edits.place(c, "ground", 0, 4, 0);
        Edits.place(c, "capacitor", 0, 0, 0);   // (0,0)-(4,0)
        Edits.place(c, "capacitor", 4, 0, 0);   // (4,0)-(8,0) -> node (4,0) only between capacitors
        Edits.place(c, "resistor", 8, 0, 0);    // (8,0)-(12,0); (12,0) loose
        var r = CircuitCompiler.compile(c);
        assertTrue(r.ok(), r.problems().toString());
        assertTrue(has(r.problems(), false, "floating", "C1"));
        assertTrue(has(r.problems(), false, "not connected", "R1"));
    }

    @Test
    void analogWiredToLogicIsAnError() {
        Circuit c = new Circuit();
        Edits.place(c, "logic-switch", 0, 0, 0); // out (2,0)
        Edits.place(c, "resistor", 2, 0, 0);
        Edits.place(c, "ground", 6, 0, 0);
        var r = CircuitCompiler.compile(c);
        assertTrue(has(r.problems(), true, "analog pin is wired directly to a logic pin", null));
        assertFalse(r.ok());
    }

    @Test
    void invalidPropertyIsReported() {
        Circuit c = new Circuit();
        var r1 = Edits.place(c, "resistor", 0, 0, 0);
        c.replace(r1.withProperty("resistance", "abc"));
        var r = CircuitCompiler.compile(c);
        assertFalse(r.ok());
        assertTrue(has(r.problems(), true, "R1", "R1"));
    }

    @Test
    void emptyCircuitAndStrayGroundAreRejected() {
        var empty = CircuitCompiler.compile(new Circuit());
        assertFalse(empty.ok());
        assertTrue(has(empty.problems(), true, "empty", null));

        Circuit stray = new Circuit();
        Edits.place(stray, "dc-voltage", 0, 0, 1);
        Edits.place(stray, "resistor", 0, 0, 1);
        Edits.place(stray, "ground", 10, 10, 0); // disconnected ground
        var r = CircuitCompiler.compile(stray);
        assertFalse(r.ok());
        assertTrue(has(r.problems(), true, "no ground", null));
    }

    @Test
    void opAmpOutputShortToGroundAndCrossPropertyErrorsAreCaught() {
        Circuit c = new Circuit();
        var op = Edits.place(c, "opamp", 4, 4, 0);
        Edits.place(c, "ground", 8, 4, 0); // opamp out is at (8,4)
        c.replace(op.withProperty("vPos", "0").withProperty("vNeg", "5"));
        var problems = CircuitCompiler.check(c);
        assertTrue(has(problems, true, "Positive rail", "U1"));

        c.replace(op.withProperty("vPos", "5").withProperty("vNeg", "0"));
        var r = CircuitCompiler.compile(c);
        assertFalse(r.ok());
        assertTrue(has(r.problems(), true, "shorted to ground", "U1"));
    }

    @Test
    void danglingWireStillFlagsLoosePin() {
        Circuit c = new Circuit();
        Edits.place(c, "dc-voltage", 0, 0, 1); // + (0,0), - (0,4)
        Edits.place(c, "ground", 0, 4, 0);
        Edits.place(c, "resistor", 0, 0, 0); // (0,0)-(4,0)
        wire(c, 4, 0, 6, 0); // dangling wire
        var r = CircuitCompiler.compile(c);
        assertTrue(r.ok());
        assertTrue(has(r.problems(), false, "not connected", "R1"));
    }
}
