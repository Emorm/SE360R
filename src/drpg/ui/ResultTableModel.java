package drpg.ui;

import drpg.db.HistoryDao;

import javax.swing.table.AbstractTableModel;
import java.util.List;

/**
 * Table model for any SQL query result (the "M" of Swing's MVC). The JTable only asks it for the
 * row count, the column count and single values; the columns come from the query's metadata, so
 * one model class can show every table and view of the history.
 * <p>
 * One column can be made editable (like the price in the course's BookStore example): an edit goes
 * through {@link #setValueAt}, which stores it and fires a TableModelEvent. A TableModelListener then
 * writes the change to the database.
 */
public class ResultTableModel extends AbstractTableModel {

    private HistoryDao.Table table;
    private final String editableColumn;

    public ResultTableModel() {
        this(null);
    }

    /** A model whose column with this name (if the result has one) can be edited by the user. */
    public ResultTableModel(String editableColumn) {
        this.table = new HistoryDao.Table(List.of(), List.of());
        this.editableColumn = editableColumn;
    }

    /** Replaces the data and tells the JTable to rebuild its columns and rows. */
    public void setTable(HistoryDao.Table newTable) {
        this.table = newTable;
        fireTableStructureChanged();
    }

    public HistoryDao.Table table() {
        return table;
    }

    @Override
    public int getRowCount() {
        return table.rows().size();
    }

    @Override
    public int getColumnCount() {
        return table.columns().size();
    }

    @Override
    public Object getValueAt(int row, int column) {
        return table.rows().get(row)[column];
    }

    @Override
    public String getColumnName(int column) {
        return table.columns().get(column);
    }

    /** Numbers are sorted as numbers when the user clicks a column header. */
    @Override
    public Class<?> getColumnClass(int column) {
        for (Object[] row : table.rows()) {
            if (row[column] != null) {
                return row[column] instanceof Number ? Number.class : String.class;
            }
        }
        return Object.class;
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return editableColumn != null && editableColumn.equals(getColumnName(column));
    }

    /** Called by the JTable when the user finishes editing a cell. */
    @Override
    public void setValueAt(Object value, int row, int column) {
        if (!isCellEditable(row, column)) {
            return;
        }
        table.rows().get(row)[column] = value == null ? "" : value.toString();
        fireTableCellUpdated(row, column); // -> TableModelListener.tableChanged
    }

    /** The value of a column (by name) in the given model row, or null. */
    public Object value(int row, String column) {
        int index = table.columns().indexOf(column);
        return index < 0 || row < 0 || row >= getRowCount() ? null : getValueAt(row, index);
    }
}
