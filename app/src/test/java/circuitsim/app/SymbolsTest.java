package circuitsim.app;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import circuitsim.core.model.Component;
import circuitsim.core.parts.Parts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class SymbolsTest {
    private static String caption(String type, String value) {
        Component c = Edits.place(new Circuit(), type, 0, 0, 0);
        c = c.withProperty(Parts.get(type).mainValue(), value);
        return Symbols.caption(c, Symbols.NONE);
    }

    @Test
    void captionAddsTheUnitOnlyWhenNoneWasTyped() {
        assertEquals("C1 10uf", caption("capacitor", "10uf"));
        assertEquals("V1 5v", caption("dc-voltage", "5v"));
        assertEquals("V1 1khz", caption("ac-voltage", "1khz"));
        assertEquals("R1 100ohms", caption("resistor", "100ohms"));
        assertEquals("R1 4.7kΩ", caption("resistor", "4.7k"));
        assertEquals("C1 10fF", caption("capacitor", "10f"));
    }
}
