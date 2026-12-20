package drpg.ui;

import drpg.game.GameSession;
import drpg.game.MoveResult;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.util.List;
import java.util.function.Supplier;

/** The exploration screen: first-person view, minimap, character sheet, message log and controls. */
public class GamePanel extends JPanel {

    private final GameFrame frame;
    private final DungeonView view = new DungeonView();
    private final MiniMap miniMap = new MiniMap();
    private final StatsPanel stats = new StatsPanel();
    private final MessageLog log = new MessageLog();
    private final JButton descendButton = Theme.button("Descend (F)");
    private GameSession session;

    public GamePanel(GameFrame frame) {
        super(new BorderLayout(6, 6));
        this.frame = frame;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        view.setBorder(BorderFactory.createLineBorder(Theme.ACCENT.darker(), 2));
        add(view, BorderLayout.CENTER);

        JPanel side = new JPanel(new BorderLayout(0, 6));
        side.setOpaque(false);
        JPanel mapBox = new JPanel(new BorderLayout());
        mapBox.setBackground(Theme.PANEL);
        mapBox.setBorder(Theme.titled("Map"));
        mapBox.add(miniMap, BorderLayout.CENTER);
        side.add(mapBox, BorderLayout.NORTH);
        side.add(stats, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(290, 0));
        add(side, BorderLayout.EAST);

        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.setOpaque(false);
        log.setPreferredSize(new Dimension(400, 150));
        bottom.add(log, BorderLayout.CENTER);
        bottom.add(buildControls(), BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        bindKeys();
    }

    private JPanel buildControls() {
        JPanel movement = new JPanel(new GridLayout(2, 3, 4, 4));
        movement.setOpaque(false);
        movement.add(button("↶ Turn", this::turnLeft));
        movement.add(button("↑ Fwd", () -> move(session::moveForward)));
        movement.add(button("Turn ↷", this::turnRight));
        movement.add(button("← Side", () -> move(session::strafeLeft)));
        movement.add(button("↓ Back", () -> move(session::moveBackward)));
        movement.add(button("Side →", () -> move(session::strafeRight)));

        JPanel actions = new JPanel(new GridLayout(2, 4, 4, 4));
        actions.setOpaque(false);
        descendButton.setFocusable(false);
        descendButton.addActionListener(e -> descend());
        actions.add(descendButton);
        actions.add(button("Items (I)", this::openInventory));
        actions.add(button("Save", frame::saveGame));
        actions.add(button("Export", frame::exportCharacter));
        actions.add(button("Lobby", frame::openLobby));
        actions.add(button("Scores", frame::showHighScores));
        actions.add(button("History", frame::showHistory));
        actions.add(button("Menu", frame::saveAndExitToMenu));

        JPanel controls = new JPanel(new GridLayout(2, 1, 0, 8));
        controls.setOpaque(false);
        controls.add(movement);
        controls.add(actions);
        controls.setPreferredSize(new Dimension(470, 150));
        return controls;
    }

    private JButton button(String text, Runnable action) {
        JButton b = Theme.button(text);
        b.setFocusable(false);
        b.setBorder(BorderFactory.createLineBorder(Theme.ACCENT.darker()));
        b.addActionListener(e -> action.run());
        return b;
    }

    private void bindKeys() {
        bind("W", () -> move(session::moveForward));
        bind("UP", () -> move(session::moveForward));
        bind("S", () -> move(session::moveBackward));
        bind("DOWN", () -> move(session::moveBackward));
        bind("A", this::turnLeft);
        bind("LEFT", this::turnLeft);
        bind("D", this::turnRight);
        bind("RIGHT", this::turnRight);
        bind("Q", () -> move(session::strafeLeft));
        bind("E", () -> move(session::strafeRight));
        bind("F", this::descend);
        bind("I", this::openInventory);
    }

    private void bind(String key, Runnable action) {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key);
        getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isShowing() && session != null) {
                    action.run();
                }
            }
        });
    }

    /** Lets the map and the 3D view show other adventurers (online play). */
    public void setPeers(drpg.net.Peers peers) {
        view.setPeers(peers);
        miniMap.setPeers(peers);
    }

    public void setSession(GameSession session) {
        this.session = session;
        view.setSession(session);
        miniMap.setSession(session);
        log.clear();
        refresh();
    }

    /** Repaints the view and updates the character sheet. Call on the EDT. */
    public void refresh() {
        if (session == null) {
            return;
        }
        view.repaint();
        miniMap.repaint();
        stats.update(session.player());
        descendButton.setEnabled(session.onStairs());
        frame.reportPosition(); // online: tell the others in the same dungeon (only sent when it changed)
    }

    public void log(String message) {
        log.append(message);
    }

    public void log(List<String> messages) {
        log.appendAll(messages);
    }

    private void move(Supplier<MoveResult> step) {
        if (session == null) {
            return;
        }
        MoveResult result = step.get();
        log(result.messages());
        refresh();
        if (result.encounter() != null) {
            frame.startCombat(result.encounter());
        }
    }

    private void turnLeft() {
        session.turnLeft();
        refresh();
    }

    private void turnRight() {
        session.turnRight();
        refresh();
    }

    private void descend() {
        if (session != null && session.descend()) {
            log("You descend the stairs to floor " + session.floor() + ". The air grows colder...");
            refresh();
        } else {
            log("There are no stairs here.");
        }
    }

    private void openInventory() {
        if (session == null || session.inCombat()) {
            return;
        }
        new InventoryDialog(frame, session, this::log).setVisible(true);
        refresh();
    }
}
