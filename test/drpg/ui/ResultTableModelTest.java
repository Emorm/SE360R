package drpg.ui;

import drpg.db.HistoryDao;
import org.junit.jupiter.api.Test;

import javax.swing.event.TableModelEvent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The table model behind the history window: columns from the query, one editable column. */
class ResultTableModelTest {

    private static HistoryDao.Table runs() {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{1L, "Ege", ""});
        rows.add(new Object[]{2L, "Emir", "good run"});
        return new HistoryDao.Table(List.of("id", "name", "notes"), rows);
    }

    @Test
    void columnsAndValuesComeFromTheResult() {
        ResultTableModel model = new ResultTableModel();
        model.setTable(runs());
        assertEquals(2, model.getRowCount());
        assertEquals(3, model.getColumnCount());
        assertEquals("name", model.getColumnName(1));
        assertEquals(Number.class, model.getColumnClass(0));
        assertEquals("Emir", model.value(1, "name"));
        assertFalse(model.isCellEditable(0, 2), "read-only unless a column is named");
    }

    @Test
    void onlyTheEditableColumnChangesAndEditsFireAnEvent() {
        ResultTableModel model = new ResultTableModel("notes");
        model.setTable(runs());
        List<TableModelEvent> events = new ArrayList<>();
        model.addTableModelListener(events::add);

        assertTrue(model.isCellEditable(0, 2));
        assertFalse(model.isCellEditable(0, 1));

        model.setValueAt("Ege, you hero", 0, 1); // ignored: not editable
        assertEquals("Ege", model.getValueAt(0, 1));
        assertTrue(events.isEmpty());

        model.setValueAt("died on floor 3", 0, 2);
        assertEquals("died on floor 3", model.getValueAt(0, 2));
        assertEquals(1, events.size());
        TableModelEvent e = events.get(0);
        assertEquals(TableModelEvent.UPDATE, e.getType());
        assertEquals(0, e.getFirstRow());
        assertEquals(2, e.getColumn());
    }
}
