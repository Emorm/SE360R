package drpg.ui;

import drpg.combat.CombatAction;
import drpg.combat.CombatOutcome;
import drpg.game.Encounter;
import drpg.game.GameSession;
import drpg.model.Ability;
import drpg.model.Enemy;
import drpg.model.Player;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.util.List;

/** Turn-based combat screen. */
public class CombatPanel extends JPanel {

    private final GameFrame frame;
    private final Portrait portrait = new Portrait();
    private final JLabel enemyName = Theme.label(" ", Theme.HEADING, Theme.ACCENT);
    private final JLabel enemyInfo = Theme.label(" ", Theme.MONO, Theme.DIM);
    private final StatBar enemyHp = new StatBar("HP", Theme.HP);
    private final StatBar playerHp = new StatBar("HP", Theme.HP);
    private final StatBar playerMp = new StatBar("MP", Theme.MP);
    private final JLabel playerName = Theme.label(" ", Theme.MONO_BOLD, Theme.TEXT);
    private final MessageLog log = new MessageLog();
    private final JButton attack = Theme.button("1 Attack");
    private final JButton ability = Theme.button("2 Ability");
    private final JButton potion = Theme.button("3 Potion");
    private final JButton flee = Theme.button("4 Flee");
    private final JButton continueButton = Theme.button("Continue (Enter)");
    private GameSession session;
    private Enemy enemy;

    public CombatPanel(GameFrame frame) {
        super(new BorderLayout(8, 8));
        this.frame = frame;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel enemyPanel = new JPanel(new BorderLayout(4, 4));
        enemyPanel.setBackground(Theme.PANEL);
        enemyPanel.setBorder(Theme.titled("Enemy"));
        JPanel enemyHeader = new JPanel(new GridLayout(3, 1));
        enemyHeader.setOpaque(false);
        enemyHeader.add(enemyName);
        enemyHeader.add(enemyInfo);
        enemyHeader.add(enemyHp);
        enemyPanel.add(enemyHeader, BorderLayout.NORTH);
        enemyPanel.add(portrait, BorderLayout.CENTER);
        add(enemyPanel, BorderLayout.CENTER);

        JPanel right = new JPanel(new BorderLayout(4, 8));
        right.setOpaque(false);
        right.setPreferredSize(new Dimension(420, 0));
        JPanel playerPanel = new JPanel(new GridLayout(3, 1, 2, 2));
        playerPanel.setBackground(Theme.PANEL);
        playerPanel.setBorder(Theme.titled("You"));
        playerPanel.add(playerName);
        playerPanel.add(playerHp);
        playerPanel.add(playerMp);
        right.add(playerPanel, BorderLayout.NORTH);
        JPanel logBox = new JPanel(new BorderLayout());
        logBox.setOpaque(false);
        logBox.setBorder(Theme.titled("Combat log"));
        logBox.add(log, BorderLayout.CENTER);
        right.add(logBox, BorderLayout.CENTER);
        add(right, BorderLayout.EAST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
        buttons.setOpaque(false);
        for (JButton b : List.of(attack, ability, potion, flee, continueButton)) {
            b.setFocusable(false);
            buttons.add(b);
        }
        add(buttons, BorderLayout.SOUTH);

        attack.addActionListener(e -> act(CombatAction.ATTACK));
        ability.addActionListener(e -> act(CombatAction.ABILITY));
        potion.addActionListener(e -> act(CombatAction.POTION));
        flee.addActionListener(e -> act(CombatAction.FLEE));
        continueButton.addActionListener(e -> finish());

        bind("1", () -> act(CombatAction.ATTACK));
        bind("2", () -> act(CombatAction.ABILITY));
        bind("3", () -> act(CombatAction.POTION));
        bind("4", () -> act(CombatAction.FLEE));
        bind("ENTER", this::finish);
        bind("SPACE", this::finish);
    }

    private void bind(String key, Runnable action) {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), "combat-" + key);
        getActionMap().put("combat-" + key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isShowing() && session != null) {
                    action.run();
                }
            }
        });
    }

    /** Starts showing a new fight. */
    public void begin(GameSession session, Encounter encounter) {
        this.session = session;
        this.enemy = encounter.enemy();
        log.clear();
        log.append(encounter.isRandom()
                ? "A " + enemy.name() + " jumps out of the darkness!"
                : "The roaming " + enemy.name() + " catches up with you!");
        Ability a = session.player().characterClass().ability();
        ability.setText("2 " + a.displayName() + " (" + a.mpCost() + " MP)");
        ability.setToolTipText(a.description());
        portrait.setEnemy(enemy);
        setActionsEnabled(true);
        update();
    }

    private void act(CombatAction action) {
        if (session == null || session.combatOutcome() != CombatOutcome.ONGOING) {
            return;
        }
        int hpBefore = enemy.hp();
        List<String> messages = session.combatAction(action);
        log.appendAll(messages);
        if (enemy.hp() < hpBefore) {
            portrait.flash();
        }
        update();
        CombatOutcome outcome = session.combatOutcome();
        if (outcome != CombatOutcome.ONGOING) {
            setActionsEnabled(false);
            continueButton.setText(outcome == CombatOutcome.DEFEAT ? "Accept your fate (Enter)" : "Continue (Enter)");
        }
    }

    private void finish() {
        if (session != null && session.combatOutcome() != null && session.combatOutcome() != CombatOutcome.ONGOING) {
            GameSession s = session;
            session = null;
            frame.combatFinished(s);
        }
    }

    private void setActionsEnabled(boolean enabled) {
        attack.setEnabled(enabled);
        ability.setEnabled(enabled);
        potion.setEnabled(enabled);
        flee.setEnabled(enabled);
        continueButton.setVisible(!enabled);
    }

    private void update() {
        Player p = session.player();
        enemyName.setText(enemy.name());
        enemyInfo.setText("AC " + enemy.armorClass() + "   Attack +" + enemy.attackBonus() + "   Damage " + enemy.damage());
        enemyHp.setValues(enemy.hp(), enemy.maxHp());
        playerName.setText(p.name() + " - Lv " + p.level() + " " + p.characterClass().displayName()
                + "   AC " + p.armorClass() + "   Potions " + p.potionCount());
        playerHp.setValues(p.hp(), p.maxHp());
        playerMp.setValues(p.mp(), p.maxMp());
        potion.setEnabled(potion.isEnabled() && p.potionCount() > 0);
        portrait.repaint();
    }

    /** Draws a simple monster made from shapes, colored by the enemy definition. */
    private static class Portrait extends JComponent {
        private Enemy enemy;
        private float flash;
        private final Timer timer = new Timer(30, e -> {
            flash = Math.max(0, flash - 0.08f);
            repaint();
            if (flash <= 0) {
                ((Timer) e.getSource()).stop();
            }
        });

        Portrait() {
            setPreferredSize(new Dimension(400, 300));
        }

        void setEnemy(Enemy enemy) {
            this.enemy = enemy;
            flash = 0;
            repaint();
        }

        void flash() {
            flash = 1f;
            timer.restart();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g.setPaint(new GradientPaint(0, 0, new Color(0x10, 0x0C, 0x14), 0, h, new Color(0x30, 0x24, 0x1C)));
            g.fillRect(0, 0, w, h);
            if (enemy == null) {
                g.dispose();
                return;
            }
            Color base = Theme.parse(enemy.template().color());
            if (!enemy.isAlive()) {
                base = base.darker().darker();
            }
            int size = (int) (Math.min(w, h) * 0.7);
            int cx = w / 2;
            int cy = h / 2 + size / 10;
            int shape = Math.abs(enemy.name().hashCode()) % 3;

            g.setColor(new Color(0, 0, 0, 90));
            g.fillOval(cx - size / 2, cy + size / 2 - size / 12, size, size / 6);

            g.setColor(base);
            switch (shape) {
                case 0 -> { // round beast
                    g.fillOval(cx - size / 2, cy - size / 3, size, size * 5 / 6);
                    g.fillOval(cx - size / 2, cy - size / 2, size / 3, size / 3);
                    g.fillOval(cx + size / 6, cy - size / 2, size / 3, size / 3);
                }
                case 1 -> { // humanoid
                    g.fillRoundRect(cx - size / 4, cy - size / 6, size / 2, size * 2 / 3, size / 5, size / 5);
                    g.fillOval(cx - size / 6, cy - size / 2, size / 3, size / 3);
                    g.fillRoundRect(cx - size / 2 + size / 10, cy - size / 8, size / 6, size / 2, size / 10, size / 10);
                    g.fillRoundRect(cx + size / 4, cy - size / 8, size / 6, size / 2, size / 10, size / 10);
                }
                default -> { // crawler
                    g.fillOval(cx - size / 3, cy - size / 5, size * 2 / 3, size / 2);
                    g.setStroke(new java.awt.BasicStroke(Math.max(3, size / 30f)));
                    for (int i = -2; i <= 2; i++) {
                        g.drawLine(cx, cy, cx - size / 2, cy + i * size / 10 + size / 8);
                        g.drawLine(cx, cy, cx + size / 2, cy + i * size / 10 + size / 8);
                    }
                }
            }
            int eyeY = shape == 1 ? cy - size / 3 - size / 24 : cy - size / 8;
            int eye = Math.max(6, size / 14);
            g.setColor(enemy.isAlive() ? new Color(255, 230, 80) : Color.DARK_GRAY);
            g.fillOval(cx - eye * 2, eyeY, eye, eye);
            g.fillOval(cx + eye, eyeY, eye, eye);
            g.setColor(Color.BLACK);
            g.fillOval(cx - eye * 2 + eye / 3, eyeY + eye / 4, eye / 3, eye / 2);
            g.fillOval(cx + eye + eye / 3, eyeY + eye / 4, eye / 3, eye / 2);

            if (flash > 0) {
                g.setColor(new Color(1f, 1f, 1f, Math.min(1f, flash) * 0.6f));
                g.fillRect(0, 0, w, h);
            }
            if (!enemy.isAlive()) {
                g.setFont(Theme.TITLE);
                g.setColor(Theme.ACCENT);
                String text = "DEFEATED";
                g.drawString(text, (w - g.getFontMetrics().stringWidth(text)) / 2, h / 2);
            }
            g.dispose();
        }
    }
}
