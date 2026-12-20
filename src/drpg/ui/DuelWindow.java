package drpg.ui;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;
import drpg.model.Ability;
import drpg.net.Protocol;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

/**
 * The arena: a modal window that shows a running duel. The server decides everything; this window
 * only sends the chosen action and shows the state the server sends back. The dialog is its own
 * {@link ActionListener} for the four action buttons and tells them apart with {@code getSource()}.
 */
public class DuelWindow extends JDialog implements ActionListener {

    private final Protocol.DuelStart start;
    private final Consumer<DuelAction> send;
    private final StatBar myHp = new StatBar("HP", Theme.HP);
    private final StatBar myMp = new StatBar("MP", Theme.MP);
    private final StatBar theirHp = new StatBar("HP", Theme.HP);
    private final StatBar theirMp = new StatBar("MP", Theme.MP);
    private final JLabel turnLabel = Theme.label(" ", Theme.HEADING, Theme.ACCENT);
    private final MessageLog log = new MessageLog();
    private final JButton attack = Theme.button("1 Attack");
    private final JButton ability = Theme.button("2 Ability");
    private final JButton defend = Theme.button("3 Defend");
    private final JButton yield = Theme.button("Yield");
    private final JButton close = Theme.button("Leave the arena");
    private final Timer countdown;
    private int secondsLeft;
    private boolean myTurn;
    private boolean over;

    public DuelWindow(JFrame owner, Protocol.DuelStart start, Consumer<DuelAction> send) {
        super(owner, "Arena: " + start.you().name() + " vs " + start.opponent().name(), ModalityType.APPLICATION_MODAL);
        this.start = start;
        this.send = send;

        JPanel fighters = new JPanel(new GridLayout(1, 2, 10, 0));
        fighters.setOpaque(false);
        fighters.add(fighterPanel("You", start.you(), myHp, myMp));
        fighters.add(fighterPanel("Opponent", start.opponent(), theirHp, theirMp));

        JPanel logBox = new JPanel(new BorderLayout());
        logBox.setOpaque(false);
        logBox.setBorder(Theme.titled("Arena log (the server rolls the dice)"));
        logBox.add(log, BorderLayout.CENTER);

        Ability a = start.you().ability();
        ability.setText("2 " + a.displayName() + " (" + a.mpCost() + " MP)");
        ability.setToolTipText(a.description());
        defend.setToolTipText("+4 armor class until your next turn, +1 MP");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 4));
        buttons.setOpaque(false);
        for (JButton b : new JButton[]{attack, ability, defend, yield, close}) {
            b.setFocusable(false);
            b.addActionListener(this);
            buttons.add(b);
        }
        close.setEnabled(false);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        center.add(turnLabel, BorderLayout.NORTH);
        center.add(logBox, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(Theme.BACKGROUND);
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(fighters, BorderLayout.NORTH);
        root.add(center, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);

        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (over) {
                    dispose();
                } else if (JOptionPane.showConfirmDialog(DuelWindow.this, "Leaving now means yielding. Yield?",
                        "Arena", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                    send.accept(DuelAction.YIELD);
                }
            }
        });

        // javax.swing.Timer fires on the EDT, so it may update the label directly
        countdown = new Timer(1000, e -> {
            if (secondsLeft > 0) {
                secondsLeft--;
                showTurn();
            }
        });

        myHp.setValues(start.you().maxHp(), start.you().maxHp());
        myMp.setValues(start.you().maxMp(), start.you().maxMp());
        theirHp.setValues(start.opponent().maxHp(), start.opponent().maxHp());
        theirMp.setValues(start.opponent().maxMp(), start.opponent().maxMp());
        log.append("You face " + start.opponent().describe() + ".");
        log.append("Both fighters enter the arena at full health; your hero cannot die here.");
        setActions(false);
        bindKey("1", attack);
        bindKey("2", ability);
        bindKey("3", defend);
        setPreferredSize(new Dimension(820, 520));
        pack();
        setLocationRelativeTo(owner);
    }

    private void bindKey(String key, JButton button) {
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(javax.swing.KeyStroke.getKeyStroke(key), "duel-" + key);
        getRootPane().getActionMap().put("duel-" + key, new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (button.isEnabled()) {
                    button.doClick();
                }
            }
        });
    }

    private static JPanel fighterPanel(String title, Fighter f, StatBar hp, StatBar mp) {
        JPanel p = new JPanel(new GridLayout(4, 1, 2, 2));
        p.setBackground(Theme.PANEL);
        p.setBorder(Theme.titled(title));
        p.add(Theme.label(f.name(), Theme.MONO_BOLD, Theme.TEXT));
        p.add(Theme.label("Level " + f.level() + " " + f.characterClass().displayName() + ", " + f.weaponName()
                + ", AC " + f.armorClass(), Theme.MONO_SMALL, Theme.DIM));
        p.add(hp);
        p.add(mp);
        return p;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        Object source = e.getSource();
        if (source == close) {
            dispose();
            return;
        }
        if (over) {
            return;
        }
        if (source == yield) {
            if (JOptionPane.showConfirmDialog(this, "Really yield?", "Arena", JOptionPane.YES_NO_OPTION)
                    == JOptionPane.YES_OPTION) {
                send.accept(DuelAction.YIELD);
            }
            return;
        }
        if (!myTurn) {
            return;
        }
        if (source == attack) {
            act(DuelAction.ATTACK);
        } else if (source == ability) {
            act(DuelAction.ABILITY);
        } else if (source == defend) {
            act(DuelAction.DEFEND);
        }
    }

    private void act(DuelAction action) {
        setActions(false); // wait for the server's answer
        send.accept(action);
    }

    /** A new state from the server. Call on the EDT. */
    public void update(Protocol.DuelState state) {
        boolean meFirst = start.yourIndex() == 0;
        myHp.setValues(meFirst ? state.hpA() : state.hpB(), start.you().maxHp());
        myMp.setValues(meFirst ? state.mpA() : state.mpB(), start.you().maxMp());
        theirHp.setValues(meFirst ? state.hpB() : state.hpA(), start.opponent().maxHp());
        theirMp.setValues(meFirst ? state.mpB() : state.mpA(), start.opponent().maxMp());
        for (String line : state.log().split("\n")) {
            if (!line.isBlank()) {
                log.append(line);
            }
        }
        myTurn = state.turn() == start.yourIndex();
        secondsLeft = state.secondsLeft();
        setActions(myTurn);
        showTurn();
        countdown.restart();
    }

    /** The duel is over. Call on the EDT. */
    public void end(Protocol.DuelEnd end) {
        over = true;
        countdown.stop();
        setActions(false);
        yield.setEnabled(false);
        close.setEnabled(true);
        String headline = switch (end.result()) {
            case WON -> "VICTORY!";
            case LOST -> "DEFEAT";
            case DRAW -> "DRAW";
        };
        turnLabel.setText(headline + "  (" + end.reason() + ")");
        log.append("*** " + headline + " *** Reward: +" + end.xp() + " XP" + (end.gold() > 0 ? ", +" + end.gold()
                + " gold" : "") + ".");
    }

    private void showTurn() {
        if (!over) {
            turnLabel.setText((myTurn ? "Your turn" : start.opponent().name() + "'s turn") + "  -  " + secondsLeft + "s");
        }
    }

    private void setActions(boolean enabled) {
        attack.setEnabled(enabled);
        ability.setEnabled(enabled);
        defend.setEnabled(enabled);
    }

    public String duelId() {
        return start.duelId();
    }
}
