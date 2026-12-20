package drpg.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RadialGradientPaint;
import java.util.List;

/** Title screen. */
public class MainMenuPanel extends JPanel {

    private final JButton newGame = Theme.button("New Game");
    private final JButton loadGame = Theme.button("Load Game");
    private final JButton importCharacter = Theme.button("Import Character");
    private final JButton highScores = Theme.button("High Scores");
    private final JButton history = Theme.button("History (SQL)");
    private final JButton lobby = Theme.button("Online Lobby");
    private final JButton quit = Theme.button("Quit");
    private final JLabel status = Theme.label(" ", Theme.MONO, Theme.DIM);

    public MainMenuPanel(GameFrame frame) {
        super(new GridBagLayout());
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));

        JLabel title = Theme.label("DUNGEON DELVER", Theme.TITLE, Theme.ACCENT);
        JLabel subtitle = Theme.label("a procedural dungeon RPG", Theme.HEADING, Theme.DIM);
        center(title);
        center(subtitle);
        column.add(title);
        column.add(subtitle);
        column.add(Box.createVerticalStrut(20));

        for (JButton b : List.of(newGame, loadGame, importCharacter, highScores, history, lobby, quit)) {
            center(b);
            b.setMaximumSize(new Dimension(260, 44));
            b.setPreferredSize(new Dimension(260, 44));
            column.add(b);
            column.add(Box.createVerticalStrut(10));
        }
        column.add(Box.createVerticalStrut(20));
        center(status);
        column.add(status);
        add(column);

        newGame.addActionListener(e -> frame.showCharacterCreation());
        loadGame.addActionListener(e -> frame.chooseSaveToLoad());
        importCharacter.addActionListener(e -> frame.importCharacter());
        highScores.addActionListener(e -> frame.showHighScores());
        history.addActionListener(e -> frame.showHistory());
        lobby.addActionListener(e -> frame.openLobby());
        quit.addActionListener(e -> frame.quit());
    }

    private static void center(javax.swing.JComponent c) {
        c.setAlignmentX(Component.CENTER_ALIGNMENT);
    }

    public void setReady(boolean ready, boolean databaseAvailable, String message) {
        newGame.setEnabled(ready);
        loadGame.setEnabled(ready && databaseAvailable);
        importCharacter.setEnabled(ready);
        highScores.setEnabled(ready); // the chronicle works without the database
        history.setEnabled(ready && databaseAvailable);
        status.setText(message);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        int w = getWidth();
        int h = getHeight();
        g.setPaint(new GradientPaint(0, 0, new Color(0x0A, 0x08, 0x10), 0, h, new Color(0x20, 0x16, 0x12)));
        g.fillRect(0, 0, w, h);
        float radius = Math.max(w, h) * 0.6f;
        g.setPaint(new RadialGradientPaint(w / 2f, h * 0.35f, radius, new float[]{0f, 1f},
                new Color[]{new Color(0xE0, 0xA8, 0x40, 50), new Color(0, 0, 0, 0)}));
        g.fillRect(0, 0, w, h);
        g.dispose();
    }
}
