package drpg.ui;

import drpg.db.HistoryDao;
import drpg.history.HistoryRecorder;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.TableModelEvent;
import javax.swing.event.TableModelListener;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/**
 * The history browser: everything the game wrote into SQLite, for the curious.
 * <ul>
 *   <li><b>Runs</b>: every play session. Selecting one shows its every step and every character copy.
 *       Double-click the <i>notes</i> cell of a run to write about it; the note is saved to the database.</li>
 *   <li><b>Statistics</b>: ready-made SQL views (kills per enemy, deaths, duels, ...).</li>
 *   <li><b>SQL</b>: a read-only console for your own SELECT queries.</li>
 * </ul>
 * All queries run in SwingWorkers, so a big history never freezes the window.
 */
public class HistoryWindow extends JDialog {

    private static final Map<String, String> VIEWS = new LinkedHashMap<>();
    private static final String[] EXAMPLES = {
            "SELECT * FROM v_runs ORDER BY score DESC",
            "SELECT action, COUNT(*) AS times FROM game_history GROUP BY action ORDER BY times DESC",
            "SELECT floor, COUNT(*) AS steps FROM game_history WHERE action = 'MOVE' GROUP BY floor",
            "SELECT subject AS enemy, AVG(hp) AS avg_hp_left FROM game_history WHERE action = 'VICTORY' GROUP BY subject",
            "SELECT name, level, weapon, armor, inventory FROM v_snapshots ORDER BY history_id DESC LIMIT 20",
            "SELECT * FROM game_history ORDER BY id DESC LIMIT 100",
            "SELECT name, sql FROM sqlite_master WHERE type IN ('table', 'view')"
    };

    static {
        VIEWS.put("Kills by enemy", "SELECT * FROM v_kills_by_enemy");
        VIEWS.put("Deaths", "SELECT * FROM v_deaths");
        VIEWS.put("Arena duels", "SELECT * FROM v_duels");
        VIEWS.put("How often each action happened", "SELECT * FROM v_action_counts");
        VIEWS.put("Online events (outside a run)", null);
    }

    private final HistoryDao dao;
    private final HistoryRecorder recorder;

    private final ResultTableModel runsModel = new ResultTableModel("notes");
    private final ResultTableModel stepsModel = new ResultTableModel();
    private final ResultTableModel snapshotsModel = new ResultTableModel();
    private final ResultTableModel statsModel = new ResultTableModel();
    private final ResultTableModel sqlModel = new ResultTableModel();
    private final JTable runsTable = table(runsModel);
    private final JLabel status = Theme.label(" ", Theme.MONO_SMALL, Theme.DIM);
    private final JComboBox<String> viewBox = new JComboBox<>(VIEWS.keySet().toArray(new String[0]));
    private final JTextArea sqlInput = new JTextArea(EXAMPLES[0], 4, 60);
    private final JLabel sqlStatus = Theme.label(" ", Theme.MONO_SMALL, Theme.DIM);
    private volatile int historyRows; // written by the worker thread, read on the EDT

    public HistoryWindow(JFrame owner, HistoryDao dao, HistoryRecorder recorder) {
        super(owner, "History - everything that happened (SQLite)", false);
        this.dao = dao;
        this.recorder = recorder;

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Runs", buildRunsTab());
        tabs.addTab("Statistics", buildStatsTab());
        tabs.addTab("SQL", buildSqlTab());

        JButton refresh = Theme.button("Refresh");
        refresh.addActionListener(e -> refresh());
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Theme.PANEL);
        bottom.add(status, BorderLayout.CENTER);
        bottom.add(refresh, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        root.add(tabs, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);
        setPreferredSize(new Dimension(1100, 680));
        pack();
        setLocationRelativeTo(owner);
    }

    /** Shows the window and reloads everything. */
    public void open() {
        setVisible(true);
        toFront();
        refresh();
    }

    private static JTable table(ResultTableModel model) {
        JTable t = new JTable(model);
        t.setFont(Theme.MONO_SMALL);
        t.setRowHeight(20);
        t.setAutoCreateRowSorter(true); // click a header to sort
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        return t;
    }

    private static JScrollPane scroll(JTable t) {
        JScrollPane pane = new JScrollPane(t); // JTable has no scrolling of its own
        pane.getViewport().setBackground(Theme.BACKGROUND);
        return pane;
    }

    private JPanel buildRunsTab() {
        // ListSelectionEvent: the user picked a run -> load its history
        runsTable.getSelectionModel().addListSelectionListener((ListSelectionEvent e) -> {
            if (!e.getValueIsAdjusting()) {
                loadSelectedRun();
            }
        });
        // TableModelEvent: the user edited a run's notes -> save them
        runsModel.addTableModelListener(new NotesSaver());

        JTabbedPane detail = new JTabbedPane();
        detail.addTab("Every step", scroll(table(stepsModel)));
        detail.addTab("Character over time", scroll(table(snapshotsModel)));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scroll(runsTable), detail);
        split.setResizeWeight(0.35);
        JPanel tab = new JPanel(new BorderLayout());
        tab.add(split, BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildStatsTab() {
        viewBox.setFont(Theme.MONO);
        viewBox.addActionListener(e -> loadStats());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.setBackground(Theme.PANEL);
        top.add(Theme.label("Show ", Theme.MONO, Theme.TEXT));
        top.add(viewBox);
        JPanel tab = new JPanel(new BorderLayout());
        tab.add(top, BorderLayout.NORTH);
        tab.add(scroll(table(statsModel)), BorderLayout.CENTER);
        return tab;
    }

    private JPanel buildSqlTab() {
        sqlInput.setFont(Theme.MONO);
        sqlInput.setLineWrap(true);
        JComboBox<String> examples = new JComboBox<>(EXAMPLES);
        examples.setFont(Theme.MONO_SMALL);
        examples.addActionListener(e -> sqlInput.setText((String) examples.getSelectedItem()));
        JButton run = Theme.button("Run query");
        run.addActionListener(e -> runSql());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.setBackground(Theme.PANEL);
        buttons.add(Theme.label("Examples ", Theme.MONO_SMALL, Theme.TEXT));
        buttons.add(examples);
        buttons.add(run);
        buttons.add(sqlStatus);

        JPanel top = new JPanel(new BorderLayout());
        top.add(new JScrollPane(sqlInput), BorderLayout.CENTER);
        top.add(buttons, BorderLayout.SOUTH);
        JPanel tab = new JPanel(new BorderLayout());
        tab.add(top, BorderLayout.NORTH);
        tab.add(scroll(table(sqlModel)), BorderLayout.CENTER);
        return tab;
    }

    // ---- loading (always in a SwingWorker) ----------------------------------------------

    private void refresh() {
        load(() -> {
            if (recorder != null) {
                recorder.flush(3000); // show the newest events too
            }
            historyRows = dao.count();
            return dao.runs();
        }, table -> {
            runsModel.setTable(table);
            int total = historyRows;
            String error = recorder != null ? recorder.lastError() : null;
            status.setText(table.rows().size() + " runs, " + total + " history rows in "
                    + "drpg.db" + (error != null ? "   (last write error: " + error + ")" : ""));
            if (table.rows().isEmpty()) {
                stepsModel.setTable(new HistoryDao.Table(java.util.List.of(), java.util.List.of()));
                snapshotsModel.setTable(stepsModel.table());
            } else {
                runsTable.setRowSelectionInterval(0, 0);
            }
            loadStats();
        });
    }

    private void loadSelectedRun() {
        int viewRow = runsTable.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        Object id = runsModel.value(runsTable.convertRowIndexToModel(viewRow), "id");
        if (!(id instanceof Number number)) {
            return;
        }
        long runId = number.longValue();
        load(() -> dao.historyOfRun(runId), stepsModel::setTable);
        load(() -> dao.snapshotsOfRun(runId), snapshotsModel::setTable);
    }

    private void loadStats() {
        String sql = VIEWS.get((String) viewBox.getSelectedItem());
        load(() -> sql == null ? dao.outsideEvents() : dao.query(sql), statsModel::setTable);
    }

    private void runSql() {
        String sql = sqlInput.getText();
        sqlStatus.setText("Running...");
        new SwingWorker<HistoryDao.Table, Void>() {
            @Override
            protected HistoryDao.Table doInBackground() throws SQLException {
                return dao.readOnlyQuery(sql);
            }

            @Override
            protected void done() {
                try {
                    HistoryDao.Table t = get();
                    sqlModel.setTable(t);
                    sqlStatus.setText(t.rows().size() + " row(s)"
                            + (t.rows().size() >= HistoryDao.MAX_ROWS ? " (limit reached)" : ""));
                } catch (ExecutionException e) {
                    sqlStatus.setText("Error: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /** Writes an edited note to the {@code runs} table (the "update the database" step of MVC). */
    private class NotesSaver implements TableModelListener {
        @Override
        public void tableChanged(TableModelEvent e) {
            int column = e.getColumn();
            int row = e.getFirstRow();
            if (e.getType() != TableModelEvent.UPDATE || column == TableModelEvent.ALL_COLUMNS
                    || row < 0 || row != e.getLastRow() || !runsModel.isCellEditable(row, column)) {
                return; // a reload, not an edit
            }
            Object id = runsModel.value(row, "id");
            String notes = String.valueOf(runsModel.getValueAt(row, column));
            if (!(id instanceof Number runId)) {
                return;
            }
            new SwingWorker<Void, Void>() {
                @Override
                protected Void doInBackground() throws SQLException {
                    dao.setRunNotes(runId.longValue(), notes);
                    return null;
                }

                @Override
                protected void done() {
                    try {
                        get();
                        status.setText("Saved the note for run #" + runId + ".");
                    } catch (ExecutionException ex) {
                        status.setText("Could not save the note: " + ex.getCause().getMessage());
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
            }.execute();
        }
    }

    /** Runs a query on a worker thread and hands the result to {@code show} on the EDT. */
    private void load(Callable<HistoryDao.Table> query, java.util.function.Consumer<HistoryDao.Table> show) {
        new SwingWorker<HistoryDao.Table, Void>() {
            @Override
            protected HistoryDao.Table doInBackground() throws Exception {
                return query.call();
            }

            @Override
            protected void done() {
                try {
                    show.accept(get());
                } catch (ExecutionException e) {
                    status.setText("Could not read the history: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }
}
