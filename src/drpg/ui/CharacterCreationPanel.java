package drpg.ui;

import drpg.model.CharacterClass;
import drpg.model.Player;
import drpg.model.StatType;
import drpg.model.Stats;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/** Character creation: name, class, point-buy stats and the dungeon seed. */
public class CharacterCreationPanel extends JPanel {

    public static final int BASE_STAT = 8;
    public static final int MAX_BOUGHT_STAT = 15;
    public static final int POINTS = 12;

    private final GameFrame frame;
    private final JTextField nameField = new JTextField(16);
    private final Map<CharacterClass, JRadioButton> classButtons = new EnumMap<>(CharacterClass.class);
    private final JTextArea classDescription = new JTextArea(3, 30);
    private final Map<StatType, JSpinner> spinners = new EnumMap<>(StatType.class);
    private final Map<StatType, Integer> lastValid = new EnumMap<>(StatType.class);
    private final JLabel pointsLabel = Theme.label(" ", Theme.MONO_BOLD, Theme.ACCENT);
    private final JTextArea preview = new JTextArea(8, 30);
    private final JTextField seedField = new JTextField(14);
    private final JLabel error = Theme.label(" ", Theme.MONO, Theme.HP);
    private final JButton start = Theme.button("Enter the Dungeon");

    public CharacterCreationPanel(GameFrame frame) {
        super(new BorderLayout());
        this.frame = frame;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(20, 40, 20, 40));

        JLabel title = Theme.label("Create your character", Theme.HEADING, Theme.ACCENT);
        add(title, BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 8, 8, 8);
        c.fill = GridBagConstraints.BOTH;
        c.anchor = GridBagConstraints.NORTHWEST;

        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0.5;
        center.add(buildIdentityPanel(), c);
        c.gridx = 1;
        center.add(buildStatsPanel(), c);
        c.gridx = 0;
        c.gridy = 1;
        c.gridwidth = 2;
        c.weighty = 1;
        center.add(buildPreviewPanel(), c);
        add(center, BorderLayout.CENTER);

        JButton back = Theme.button("Back");
        back.addActionListener(e -> frame.showMenu());
        start.addActionListener(e -> start());
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottom.setOpaque(false);
        bottom.add(error);
        bottom.add(back);
        bottom.add(start);
        add(bottom, BorderLayout.SOUTH);

        reset();
    }

    private JPanel buildIdentityPanel() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.titled("Name & Class"));

        styleField(nameField);
        nameField.getDocument().addDocumentListener(new NameWatcher());
        p.add(row(Theme.label("Name ", Theme.MONO, Theme.TEXT), nameField));

        ButtonGroup group = new ButtonGroup();
        JPanel classes = new JPanel(new FlowLayout(FlowLayout.LEFT));
        classes.setOpaque(false);
        for (CharacterClass cls : CharacterClass.values()) {
            JRadioButton b = new JRadioButton(cls.displayName());
            b.setOpaque(false);
            b.setForeground(Theme.TEXT);
            b.setFont(Theme.MONO_BOLD);
            b.setFocusPainted(false);
            b.addActionListener(e -> updatePreview());
            group.add(b);
            classButtons.put(cls, b);
            classes.add(b);
        }
        classes.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(classes);

        styleArea(classDescription);
        classDescription.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(classDescription);

        styleField(seedField);
        JButton randomSeed = Theme.button("Random");
        randomSeed.addActionListener(e -> seedField.setText(String.valueOf(new Random().nextInt(1_000_000))));
        p.add(Box.createVerticalStrut(8));
        JButton expedition = Theme.button("Expedition");
        expedition.setToolTipText("Today's shared dungeon: everyone online with this seed sees each other");
        expedition.addActionListener(e -> {
            Long seed = frame.expeditionSeed();
            if (seed == null) {
                error.setText("Connect in the Online Lobby first to join today's expedition.");
            } else {
                seedField.setText(String.valueOf(seed));
                error.setText(" ");
            }
        });
        p.add(row(Theme.label("Dungeon seed ", Theme.MONO, Theme.TEXT), seedField, randomSeed, expedition));
        return p;
    }

    private JPanel buildStatsPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.titled("Attributes (point buy)"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        int y = 0;
        for (StatType t : StatType.values()) {
            JSpinner spinner = new JSpinner(new SpinnerNumberModel(BASE_STAT, BASE_STAT, MAX_BOUGHT_STAT, 1));
            spinner.setFont(Theme.MONO_BOLD);
            spinner.setPreferredSize(new Dimension(70, 28));
            spinner.addChangeListener(e -> onStatChanged(t));
            spinners.put(t, spinner);
            c.gridx = 0;
            c.gridy = y;
            p.add(Theme.label(t.fullName(), Theme.MONO, Theme.TEXT), c);
            c.gridx = 1;
            p.add(spinner, c);
            y++;
        }
        c.gridx = 0;
        c.gridy = y;
        c.gridwidth = 2;
        p.add(pointsLabel, c);
        c.gridy = y + 1;
        p.add(Theme.label("Every stat starts at " + BASE_STAT + " (max " + MAX_BOUGHT_STAT
                + " before class bonus).", Theme.MONO_SMALL, Theme.DIM), c);
        return p;
    }

    private JPanel buildPreviewPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.titled("Preview"));
        styleArea(preview);
        p.add(preview, BorderLayout.CENTER);
        return p;
    }

    private static JPanel row(Component... components) {
        JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT));
        r.setOpaque(false);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (Component c : components) {
            r.add(c);
        }
        return r;
    }

    private static void styleField(JTextField f) {
        f.setFont(Theme.MONO);
        f.setBackground(Theme.BACKGROUND);
        f.setForeground(Theme.TEXT);
        f.setCaretColor(Theme.TEXT);
    }

    private static void styleArea(JTextArea a) {
        a.setEditable(false);
        a.setFocusable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBackground(Theme.PANEL);
        a.setForeground(Theme.TEXT);
        a.setFont(Theme.MONO);
    }

    /** Resets the form for a new character. */
    public void reset() {
        nameField.setText("");
        classButtons.get(CharacterClass.FIGHTER).setSelected(true);
        for (StatType t : StatType.values()) {
            lastValid.put(t, BASE_STAT);
            spinners.get(t).setValue(BASE_STAT);
        }
        seedField.setText(String.valueOf(new Random().nextInt(1_000_000)));
        error.setText(" ");
        updatePreview();
    }

    private int pointsSpent() {
        int spent = 0;
        for (StatType t : StatType.values()) {
            spent += (Integer) spinners.get(t).getValue() - BASE_STAT;
        }
        return spent;
    }

    private void onStatChanged(StatType t) {
        if (pointsSpent() > POINTS) {
            spinners.get(t).setValue(lastValid.get(t)); // not enough points: undo
            return;
        }
        lastValid.put(t, (Integer) spinners.get(t).getValue());
        updatePreview();
    }

    private CharacterClass selectedClass() {
        for (Map.Entry<CharacterClass, JRadioButton> e : classButtons.entrySet()) {
            if (e.getValue().isSelected()) {
                return e.getKey();
            }
        }
        return CharacterClass.FIGHTER;
    }

    private Stats chosenStats() {
        return new Stats(value(StatType.STR), value(StatType.INT), value(StatType.DEX), value(StatType.CON));
    }

    private int value(StatType t) {
        return (Integer) spinners.get(t).getValue();
    }

    private void updatePreview() {
        if (spinners.size() < StatType.values().length) {
            return; // still building the panel
        }
        CharacterClass cls = selectedClass();
        classDescription.setText(cls.description() + "\nAbility: " + cls.ability().displayName() + " ("
                + cls.ability().mpCost() + " MP) - " + cls.ability().description());
        int left = POINTS - pointsSpent();
        pointsLabel.setText("Points left: " + left);

        Player p = Player.create("preview", cls, chosenStats());
        StringBuilder sb = new StringBuilder();
        sb.append("Final attributes (with ").append(cls.displayName()).append(" bonus):\n");
        for (StatType t : StatType.values()) {
            int bonus = cls.bonus(t);
            sb.append(String.format("  %-13s %2d%s%n", t.fullName(), p.stats().get(t),
                    bonus > 0 ? "  (+" + bonus + ")" : ""));
        }
        sb.append(String.format("%nHit points %d   Magic points %d   Armor class %d (before armor)%n",
                p.maxHp(), p.maxMp(), p.armorClass()));
        sb.append("Attacks use ").append(cls.attackStat().fullName())
                .append(". Levels up raise ").append(cls.primaryStat().fullName()).append('.');
        preview.setText(sb.toString());
    }

    /** Returns a problem with the typed name, or null if it can be used. */
    private String nameProblem() {
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            return "Please enter a name.";
        }
        if (name.length() > Player.MAX_NAME_LENGTH) {
            return "Name is too long (" + name.length() + "/" + Player.MAX_NAME_LENGTH + ").";
        }
        if (name.contains("|")) {
            return "The character '|' is not allowed in names.";
        }
        return null;
    }

    /**
     * Checks the name while it is typed: the start button is only enabled for a usable name.
     * A member inner class, so it can use the panel's private fields directly.
     */
    private class NameWatcher implements DocumentListener {
        @Override
        public void insertUpdate(DocumentEvent e) {
            check();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            check();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            check(); // attribute changes; not sent by plain text fields, but required by the interface
        }

        private void check() {
            String problem = nameProblem();
            start.setEnabled(problem == null);
            // an empty field right after reset() is not an error yet, so only show real problems
            error.setText(problem == null || nameField.getText().isEmpty() ? " " : problem);
        }
    }

    private void start() {
        String problem = nameProblem();
        if (problem != null) {
            error.setText(problem);
            return;
        }
        String name = nameField.getText().trim();
        String seedText = seedField.getText().trim();
        long seed;
        try {
            seed = Long.parseLong(seedText);
        } catch (NumberFormatException e) {
            seed = seedText.hashCode(); // words work as seeds too
        }
        error.setText(" ");
        frame.startNewGame(Player.create(name, selectedClass(), chosenStats()), seed);
    }
}
