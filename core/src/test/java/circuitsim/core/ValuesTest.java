package circuitsim.core;

import circuitsim.core.parts.Parts;
import circuitsim.core.parts.PropertyDef;
import circuitsim.core.parts.Values;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ValuesTest {
    @Test
    void detectsWhetherAUnitWasTyped() {
        for (String v : new String[] {"10uf", "10uF", "5v", "5V", "1khz", "1kHz", "100ohm", "100ohms", "47 Ω", "1F"}) {
            assertTrue(Values.hasUnit(v), v);
        }
        for (String v : new String[] {"10f", "4.7k", "1m", "2meg", "5", "abc", "", null}) {
            assertFalse(Values.hasUnit(v), String.valueOf(v));
        }
    }

    @Test
    void parsesEngineeringSuffixes() {
        assertEquals(4700, Values.parse("4.7k"), 1e-9);
        assertEquals(10e-6, Values.parse("10u"), 1e-18);
        assertEquals(2e6, Values.parse("2M"), 1e-6);
        assertEquals(2e6, Values.parse("2meg"), 1e-6);
        assertEquals(1e-3, Values.parse("1m"), 1e-15);
        assertEquals(100e-9, Values.parse("100nF"), 1e-18);
        assertEquals(1000, Values.parse("1kHz"), 1e-9);
        assertEquals(-15, Values.parse("-15V"), 1e-12);
        assertEquals(1, Values.parse("1F"), 0);
        assertEquals(1.5e-3, Values.parse("1.5e-3"), 1e-15);
        assertEquals(47, Values.parse(" 47 Ω "), 1e-12);
        assertEquals(47, Values.parse("47\u2126"), 1e-12);
        assertEquals(100e-6, Values.parse("100\u03BCF"), 1e-18);
        assertEquals(100e-6, Values.parse("100uf"), 1e-18);
        assertEquals(5, Values.parse("5v"), 1e-12);
        assertEquals(0.01, Values.parse("10ma"), 1e-12);
        assertEquals(100, Values.parse("100ohm"), 1e-9);
    }

    @Test
    void rejectsInvalidInputWithMessage() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Values.parse("4.7x"));
        assertTrue(e.getMessage().contains("4.7k"));
        assertThrows(IllegalArgumentException.class, () -> Values.parse(""));
        assertThrows(IllegalArgumentException.class, () -> Values.parse("k"));
    }

    @Test
    void propertyRules() {
        PropertyDef r = Parts.get("resistor").property("resistance");
        assertNull(r.validate("4.7k"));
        assertNotNull(r.validate("0"));
        assertNotNull(r.validate("-1k"));
        assertNotNull(r.validate("abc"));
        assertNull(Parts.get("led").property("color").validate(" red "));
        assertNotNull(r.validate(null));
    }

    @Test
    void formatsReadably() {
        assertEquals("4.70 kΩ", Values.format(4700, "Ω"));
        assertEquals("-12.0 mA", Values.format(-0.012, "A"));
        assertEquals("100 µF", Values.format(100e-6, "F"));
        assertEquals("0 V", Values.format(0, "V"));
        assertEquals("0", Values.format(0, ""));
        assertEquals("—", Values.format(Double.NaN, "V"));
        assertEquals("∞", Values.format(Double.POSITIVE_INFINITY, "V"));
        assertEquals("-∞", Values.format(Double.NEGATIVE_INFINITY, "V"));
        assertEquals("1.00 kΩ", Values.format(999.6, "Ω"));
        assertEquals("1.00 V", Values.format(0.9996, "V"));
    }
}
