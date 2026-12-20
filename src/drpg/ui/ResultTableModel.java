package drpg.ui;

import drpg.db.HistoryDao;

import javax.swing.table.AbstractTableModel;
import java.util.List;

/**
 * Table model for any SQL query result (the "M" of Swing's MVC). The JTable only asks it for the
 * row count, the column count and single values; the columns come from the query's metadata, so
 * one model class can show every table and view of the history.
 */
public class ResultTableModel extends AbstractTableModel {

    private HistoryDao.Table table;

    public ResultTableModel() {
        this(new HistoryDao.Table(List.of(), List.of()));
    }

    public ResultTableModel(HistoryDao.Table table) {
        this.table = table;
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

    /** The value of a column (by name) in the given model row, or null. */
    public Object value(int row, String column) {
        int index = table.columns().indexOf(column);
        return index < 0 || row < 0 || row >= getRowCount() ? null : getValueAt(row, index);
    }
}
