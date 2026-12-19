package circuitsim.app;

import circuitsim.core.edit.Edits;
import circuitsim.core.model.Circuit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DocumentTest {
    @Test
    void loadResetsSelectionAndBumpsRevision() {
        Document doc = new Document();
        List<Document.Change> changes = new ArrayList<>();
        doc.addListener((c, id) -> changes.add(c));

        doc.edit(c -> Edits.place(c, "resistor", 0, 0, 0));
        doc.select(Set.of("R1"), Set.of());
        assertEquals("R1", doc.singleSelectedPart().id());
        long rev = doc.revision();

        changes.clear();
        doc.load(new Circuit());
        assertTrue(doc.circuit().components().isEmpty());
        assertFalse(doc.hasSelection());
        assertNull(doc.singleSelectedPart());
        assertEquals(List.of(Document.Change.STRUCTURE), changes);
        assertTrue(doc.revision() > rev);
    }

    @Test
    void deleteDropsStaleSelection() {
        Document doc = new Document();
        doc.edit(c -> Edits.place(c, "resistor", 0, 0, 0));
        doc.select(Set.of("R1"), Set.of());
        assertEquals("R1", doc.singleSelectedPart().id());

        doc.edit(c -> Edits.delete(c, Set.of("R1"), Set.of()));
        assertFalse(doc.hasSelection());
        assertNull(doc.singleSelectedPart());
    }
}
