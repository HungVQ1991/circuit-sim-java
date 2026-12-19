package circuitsim.core;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.netlist.CircuitCompiler;
import circuitsim.core.netlist.CompiledCircuit;
import circuitsim.core.netlist.Snapshot;
import circuitsim.core.parts.Parts;
import circuitsim.engine.digital.Logic;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LiveBehaviourTest {
    private int row;

    private void connect(Circuit c, Component a, int pa, Component b, int pb) {
        Point p = Parts.get(a.type()).pinPosition(a, pa);
        Point q = Parts.get(b.type()).pinPosition(b, pb);
        int y = -10 * (++row);
        c.wires().add(Wire.route(List.of(p, new Point(p.x(), y), new Point(q.x(), y), q)));
    }

    private static CompiledCircuit compile(Circuit c) {
        var r = CircuitCompiler.compile(c);
        assertTrue(r.ok(), r.problems().toString());
        return r.compiled();
    }

    @Test
    void everyLedColourLightsNearItsForwardVoltage() throws Exception {
        for (var colour : Parts.LED_COLORS.entrySet()) {
            row = 0;
            Circuit c = new Circuit();
            Component v = Edits.place(c, "dc-voltage", 0, 0, 0);
            Component r = Edits.place(c, "resistor", 10, 0, 0).withProperty("resistance", "220");
            Component led = Edits.place(c, "led", 20, 0, 0).withProperty("color", colour.getKey());
            Component gnd = Edits.place(c, "ground", 40, 0, 0);
            c.replace(r);
            c.replace(led);
            connect(c, v, 0, r, 0);
            connect(c, r, 1, led, 0);
            connect(c, led, 1, gnd, 0);
            connect(c, v, 1, gnd, 0);
            CompiledCircuit cc = compile(c);
            cc.step();
            Snapshot s = cc.snapshot();
            double vd = s.voltage(cc.connectivity().netOf(led.id(), 0)) - s.voltage(cc.connectivity().netOf(led.id(), 1));
            double i = s.current(led.id());
            assertTrue(i > 5e-3, colour.getKey() + " LED current " + i);
            assertEquals(colour.getValue(), vd, 0.15, colour.getKey() + " LED voltage");
            assertEquals((5 - vd) / 220, i, 1e-4, colour.getKey() + " LED obeys Ohm's law in the resistor");
        }
    }

    @Test
    void togglingAnOpenSwitchKeepsReadingsConsistentUntilTheNextStep() throws Exception {
        Circuit c = new Circuit();
        Component v = Edits.place(c, "dc-voltage", 0, 0, 0);
        Component sw = Edits.place(c, "switch", 10, 0, 0);
        Component r = Edits.place(c, "resistor", 20, 0, 0);
        Component gnd = Edits.place(c, "ground", 40, 0, 0);
        connect(c, v, 0, sw, 0);
        connect(c, sw, 1, r, 0);
        connect(c, r, 1, gnd, 0);
        connect(c, v, 1, gnd, 0);
        CompiledCircuit cc = compile(c);
        cc.step();
        cc.toggle(sw.id());
        Snapshot toggled = cc.snapshot();
        assertEquals(true, toggled.switches().get(sw.id()));
        assertTrue(Math.abs(toggled.current(sw.id())) < 1e-6, "current before re-solve " + toggled.current(sw.id()));
        cc.step();
        assertEquals(5e-3, cc.snapshot().current(sw.id()), 1e-6);
    }

    @Test
    void togglingALogicSwitchDrivesItsWireImmediately() throws Exception {
        Circuit c = new Circuit();
        Component in = Edits.place(c, "logic-switch", 0, 0, 0);
        Component lamp = Edits.place(c, Parts.LAMP, 10, 0, 0);
        connect(c, in, 0, lamp, 0);
        CompiledCircuit cc = compile(c);
        cc.step();
        int net = cc.connectivity().netOf(in.id(), 0);
        assertEquals(Logic.LOW, cc.snapshot().logic(net));
        cc.toggle(in.id());
        Snapshot s = cc.snapshot();
        assertEquals(true, s.switches().get(in.id()));
        assertEquals(Logic.HIGH, s.logic(net));
    }
}
