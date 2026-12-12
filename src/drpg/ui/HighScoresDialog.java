package drpg.ui;

import drpg.model.HighScore;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Hall of Fame" window with two tabs: the local high score table (sortable) and the chronicle of
 * every finished run. The dialog is its own {@link ActionListener}: one {@code actionPerformed}
 * method serves several components and tells them apart with {@code getSource()}.
 */
public class HighScoresDialog extends JDialog implements ActionListener {

    private static final String[] COLUMNS = {"#", "Name", "Class", "Level", "Floor", "Score", "Date"};

    /** Sort options for the combo box, in menu order. A null comparator means the natural order. */
    private static final Map<String, Comparator<HighScore>> SORT_ORDERS = new LinkedHashMap<>();

    static {
        SORT_ORDERS.put("Score", null);
        SORT_ORDERS.put("Deepest floor", new HighScore.ByFloor());
        SORT_ORDERS.put("Level", new HighScore.ByLevel());
        SORT_ORDERS.put("Name", new HighScore.ByName());
        SORT_ORDERS.put("Newest", new HighScore.ByDate());
    }

    private final List<HighScore> scores;
    private final DefaultTableModel model = new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JComboBox<String> sortBox = new JComboBox<>(SORT_ORDERS.keySet().toArray(new String[0]));
    private final JButton closeButton = Theme.button("Close");

    public HighScoresDialog(Window owner, List<HighScore> scores, List<String> chronicle) {
        super(owner, "Hall of Fame", ModalityType.APPLICATION_MODAL);
        this.scores = new ArrayList<>(scores);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("High Scores", buildScoresTab());
        tabs.addTab("Chronicle", buildChronicleTab(chronicle));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setBackground(Theme.PANEL);
        buttons.add(closeButton);

        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        root.add(tabs, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);

        sortBox.addActionListener(this);
        closeButton.addActionListener(this);

        fillTable();
        setPreferredSize(new Dimension(720, 440));
        pack();
        setLocationRelativeTo(owner);
    }

    /** Opens the dialog and blocks until it is closed. */
    public static void show(Window owner, List<HighScore> scores, List<String> chronicle) {
        new HighScoresDialog(owner, scores, chronicle).setVisible(true);
    }

    private JPanel buildScoresTab() {
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.setBackground(Theme.PANEL);
        top.add(Theme.label("Sort by ", Theme.MONO, Theme.TEXT));
        sortBox.setFont(Theme.MONO);
        top.add(sortBox);

        JTable table = new JTable(model);
        table.setFont(Theme.MONO);
        table.setRowHeight(22);
        table.getTableHeader().setReorderingAllowed(false);

        JPanel tab = new JPanel(new BorderLayout());
        tab.setBackground(Theme.PANEL);
        tab.add(top, BorderLayout.NORTH);
        if (scores.isEmpty()) {
            JLabel empty = Theme.label("No high scores yet. Go and die gloriously!", Theme.MONO, Theme.DIM);
            empty.setHorizontalAlignment(JLabel.CENTER);
            tab.add(empty, BorderLayout.CENTER);
            sortBox.setEnabled(false);
        } else {
            tab.add(Theme.scroll(table), BorderLayout.CENTER);
        }
        return tab;
    }

    private JPanel buildChronicleTab(List<String> chronicle) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.MONO_SMALL);
        area.setBackground(Theme.BACKGROUND);
        area.setForeground(Theme.TEXT);
        area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        if (chronicle.isEmpty()) {
            area.setText("The chronicle is empty. No hero has fallen yet.");
        } else {
            area.setText(String.join("\n\n", chronicle));
            area.setCaretPosition(0);
        }
        JPanel tab = new JPanel(new BorderLayout());
        tab.add(Theme.scroll(area), BorderLayout.CENTER);
        return tab;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        if (e.getSource() == sortBox) {
            fillTable();
        } else if (e.getSource() == closeButton) {
            dispose();
        }
    }

    /** Sorts the scores with the chosen order and refills the table. */
    private void fillTable() {
        Comparator<HighScore> order = SORT_ORDERS.get((String) sortBox.getSelectedItem());
        if (order == null) {
            Collections.sort(scores); // natural order: HighScore implements Comparable
        } else {
            Collections.sort(scores, order);
        }
        model.setRowCount(0);
        int rank = 1;
        for (HighScore s : scores) {
            model.addRow(new Object[]{rank++, s.name(), s.characterClass(), s.level(), s.floor(), s.score(),
                    s.achievedAt().replace('T', ' ')});
        }
    }
}
