package drpg.ui;

import drpg.model.Player;
import drpg.model.StatType;

import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.GridLayout;

/** Character sheet shown next to the dungeon view. */
public class StatsPanel extends JPanel {

    private final JLabel nameLabel = Theme.label(" ", Theme.HEADING, Theme.ACCENT);
    private final JLabel classLabel = Theme.label(" ", Theme.MONO, Theme.DIM);
    private final StatBar hpBar = new StatBar("HP", Theme.HP);
    private final StatBar mpBar = new StatBar("MP", Theme.MP);
    private final StatBar xpBar = new StatBar("XP", Theme.XP);
    private final JLabel[] statLabels = new JLabel[StatType.values().length];
    private final JLabel acLabel = line();
    private final JLabel weaponLabel = line();
    private final JLabel armorLabel = line();
    private final JLabel goldLabel = line();
    private final JLabel potionLabel = line();
    private final JLabel killsLabel = line();

    public StatsPanel() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.PANEL);
        setBorder(Theme.titled("Character"));

        add(left(nameLabel));
        add(left(classLabel));
        add(left(hpBar));
        add(left(mpBar));
        add(left(xpBar));

        JPanel statsGrid = new JPanel(new GridLayout(2, 2, 6, 2));
        statsGrid.setOpaque(false);
        for (StatType t : StatType.values()) {
            statLabels[t.ordinal()] = line();
            statsGrid.add(statLabels[t.ordinal()]);
        }
        add(left(statsGrid));
        add(left(acLabel));
        add(left(weaponLabel));
        add(left(armorLabel));
        add(left(potionLabel));
        add(left(goldLabel));
        add(left(killsLabel));
    }

    private static JLabel line() {
        return Theme.label(" ", Theme.MONO, Theme.TEXT);
    }

    private static <T extends java.awt.Component> T left(T c) {
        if (c instanceof javax.swing.JComponent jc) {
            jc.setAlignmentX(Component.LEFT_ALIGNMENT);
            jc.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, jc.getPreferredSize().height));
        }
        return c;
    }

    public void update(Player p) {
        if (p == null) {
            return;
        }
        nameLabel.setText(p.name());
        classLabel.setText("Level " + p.level() + " " + p.characterClass().displayName());
        hpBar.setValues(p.hp(), p.maxHp());
        mpBar.setValues(p.mp(), p.maxMp());
        int previous = 50 * (p.level() - 1) * p.level();
        xpBar.setValues(p.xp() - previous, p.xpForNextLevel() - previous);
        for (StatType t : StatType.values()) {
            int mod = p.stats().modifier(t);
            statLabels[t.ordinal()].setText(String.format("%s %2d (%s%d)", t.name(), p.stats().get(t),
                    mod >= 0 ? "+" : "", mod));
        }
        acLabel.setText("Armor Class " + p.armorClass() + "   Hit +" + Math.max(0, p.attackBonus()));
        weaponLabel.setText("Wpn: " + p.weapon().describe());
        armorLabel.setText("Arm: " + p.armor().describe());
        potionLabel.setText("Potions: " + p.potionCount() + "   Items: " + p.inventory().size());
        goldLabel.setText("Gold: " + p.gold());
        killsLabel.setText("Kills: " + p.kills() + "   Total XP: " + p.xp());
    }
}
