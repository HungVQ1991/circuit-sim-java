package circuitsim.core;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.model.Point;
import circuitsim.core.model.Wire;
import circuitsim.core.netlist.Connectivity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EditingTest {
    private static Circuit twoResistors() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 10, 0, 0);
        c.wires().add(Wire.route(List.of(new Point(4, 0), new Point(10, 0))));
        return c;
    }

    private static boolean connected(Circuit c, String a, int pa, String b, int pb) {
        Connectivity con = Connectivity.of(c);
        return con.netOf(a, pa) == con.netOf(b, pb);
    }

    @Test
    void wireConnectsPins() {
        Circuit c = twoResistors();
        assertTrue(connected(c, "R1", 1, "R2", 0));
        assertFalse(connected(c, "R1", 0, "R2", 1));
    }

    @Test
    void movingAPartKeepsItsConnections() {
        Circuit c = twoResistors();
        Edits.move(c, Set.of("R2"), Set.of(), 3, 5);
        assertTrue(connected(c, "R1", 1, "R2", 0));
        for (Wire w : c.wires()) {
            for (int i = 0; i + 1 < w.points().size(); i++) {
                Point a = w.points().get(i), b = w.points().get(i + 1);
                assertTrue(a.x() == b.x() || a.y() == b.y(), "segments stay at right angles");
            }
        }
    }

    @Test
    void movingAPartAwayFromTouchingPinAddsAWire() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 4, 0, 0);
        assertTrue(connected(c, "R1", 1, "R2", 0));
        Edits.move(c, Set.of("R2"), Set.of(), 2, 0);
        assertTrue(connected(c, "R1", 1, "R2", 0));
    }

    @Test
    void rotatingKeepsConnections() {
        Circuit c = twoResistors();
        Edits.rotate(c, Set.of("R2"));
        assertEquals(1, c.find("R2").orElseThrow().rotation());
        assertTrue(connected(c, "R1", 1, "R2", 0));
    }

    @Test
    void crossingWiresDoNotConnect() {
        Circuit c = new Circuit();
        c.wires().add(Wire.route(List.of(new Point(0, 5), new Point(10, 5))));
        c.wires().add(Wire.route(List.of(new Point(5, 0), new Point(5, 10))));
        Connectivity con = Connectivity.of(c);
        assertEquals(2, con.netCount());
        c.wires().add(Wire.route(List.of(new Point(2, 5), new Point(2, 9))));
        con = Connectivity.of(c);
        assertEquals(2, con.netCount());
        assertEquals(List.of(new Point(2, 5)), con.junctions());
    }

    @Test
    void deleteRemovesSelection() {
        Circuit c = twoResistors();
        Edits.delete(c, Set.of("R1"), Set.copyOf(c.wires()));
        assertEquals(1, c.components().size());
        assertTrue(c.wires().isEmpty());
    }

    @Test
    void routeAddsElbowAndDropsCollinearPoints() {
        Wire w = Wire.route(List.of(new Point(0, 0), new Point(2, 0), new Point(5, 0), new Point(5, 3), new Point(8, 6)));
        assertEquals(List.of(new Point(0, 0), new Point(5, 0), new Point(5, 3), new Point(8, 3), new Point(8, 6)), w.points());
    }

    @Test
    void componentEditsAreCopies() {
        Component r = new Component("R1", "resistor", 0, 0, 0, java.util.Map.of());
        Component changed = r.withProperty("resistance", "2k");
        assertEquals("2k", changed.property("resistance"));
        assertEquals(null, r.property("resistance"));
    }

    @Test
    void movingPinOffPassingWireDoesNotShortIt() {
        Circuit c = new Circuit();
        c.wires().add(Wire.route(List.of(new Point(0, 0), new Point(10, 0))));
        Edits.place(c, "resistor", 4, 0, 1);
        assertFalse(Connectivity.of(c).netOf("R1", 0) == Connectivity.of(c).netOfWire(0));
        Edits.move(c, Set.of("R1"), Set.of(), 2, 0);
        assertFalse(Connectivity.of(c).netOf("R1", 0) == Connectivity.of(c).netOfWire(0));
    }

    @Test
    void movingPartKeepsTJunctionConnected() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 10, 0, 0);
        Edits.place(c, "resistor", 7, 4, 0);
        c.wires().add(Wire.route(List.of(new Point(4, 0), new Point(10, 0))));
        c.wires().add(Wire.route(List.of(new Point(7, 0), new Point(7, 4))));
        Edits.move(c, Set.of("R1"), Set.of(), 0, 2);
        assertTrue(connected(c, "R1", 1, "R2", 0));
        assertTrue(connected(c, "R1", 1, "R3", 0));
    }

    @Test
    void coRotatingTouchingPartsKeepsThemConnected() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 4, 0, 0);
        Edits.rotate(c, Set.of("R1", "R2"));
        assertTrue(connected(c, "R1", 1, "R2", 0));
    }

    @Test
    void movingWireOverUnrelatedPinDoesNotShortIt() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 10, 0, 0);
        Edits.place(c, "resistor", 7, 0, 1);
        c.wires().add(Wire.route(List.of(new Point(4, 0), new Point(10, 0))));
        assertFalse(connected(c, "R1", 1, "R3", 0));
        Edits.move(c, Set.of("R1"), Set.of(), 0, 2);
        assertFalse(connected(c, "R1", 1, "R3", 0));
    }

    @Test
    void movingBentWireEndsKeepsCornerPinAndBranchConnected() {
        Circuit c = new Circuit();
        Edits.place(c, "resistor", 0, 0, 0);
        Edits.place(c, "resistor", 7, 4, 0);
        Edits.place(c, "resistor", 7, -4, 1);
        c.wires().add(Wire.route(List.of(new Point(4, 0), new Point(7, 0), new Point(7, 4))));
        Edits.move(c, Set.of("R1", "R2"), Set.of(), 0, 2);
        assertTrue(connected(c, "R1", 1, "R2", 0));
        assertTrue(connected(c, "R1", 1, "R3", 1));
    }
}
