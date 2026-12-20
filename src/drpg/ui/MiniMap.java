package drpg.ui;

import drpg.dungeon.Dungeon;
import drpg.dungeon.DungeonGenerator;
import drpg.dungeon.Tile;
import drpg.game.GameSession;
import drpg.game.ViewSnapshot;
import drpg.net.Peers;
import drpg.net.Protocol;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.RenderingHints;

/** Top-down map of the tiles the player has already seen. */
public class MiniMap extends JComponent {

    private GameSession session;
    private Peers peers;

    public MiniMap() {
        setPreferredSize(new Dimension(DungeonGenerator.WIDTH * 8, DungeonGenerator.HEIGHT * 8));
    }

    /** Other adventurers to draw (online play), or null. */
    public void setPeers(Peers peers) {
        this.peers = peers;
    }

    public void setSession(GameSession session) {
        this.session = session;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Theme.BACKGROUND);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (session == null) {
            g.dispose();
            return;
        }
        ViewSnapshot v = session.view();
        Dungeon d = v.dungeon();
        int cell = Math.max(2, Math.min(getWidth() / d.width(), getHeight() / d.height()));
        int ox = (getWidth() - cell * d.width()) / 2;
        int oy = (getHeight() - cell * d.height()) / 2;

        for (int y = 0; y < d.height(); y++) {
            for (int x = 0; x < d.width(); x++) {
                if (!v.isExplored(x, y)) {
                    continue;
                }
                Tile t = d.get(x, y);
                g.setColor(switch (t) {
                    case WALL -> new Color(0x4A, 0x40, 0x36);
                    case FLOOR -> new Color(0x24, 0x20, 0x2A);
                    case STAIRS_DOWN -> Theme.ACCENT;
                });
                g.fillRect(ox + x * cell, oy + y * cell, cell, cell);
            }
        }

        g.setColor(Theme.HP);
        for (Point p : v.enemies()) {
            if (v.isExplored(p.x, p.y)) {
                g.fillOval(ox + p.x * cell + 1, oy + p.y * cell + 1, cell - 2, cell - 2);
            }
        }

        // other adventurers in the same dungeon: always shown, they carry their own torches
        if (peers != null) {
            g.setColor(Theme.PEER);
            for (Protocol.Peer p : peers.onFloor(v.floor())) {
                g.fillRect(ox + p.x() * cell, oy + p.y() * cell, cell, cell);
            }
        }

        // player arrow
        int px = ox + v.x() * cell + cell / 2;
        int py = oy + v.y() * cell + cell / 2;
        int r = Math.max(3, cell / 2 + 1);
        int fx = v.facing().dx;
        int fy = v.facing().dy;
        Polygon arrow = new Polygon(
                new int[]{px + fx * r, px - fx * r / 2 - fy * r * 3 / 4, px - fx * r / 2 + fy * r * 3 / 4},
                new int[]{py + fy * r, py - fy * r / 2 + fx * r * 3 / 4, py - fy * r / 2 - fx * r * 3 / 4}, 3);
        g.setColor(Theme.XP.brighter());
        g.fill(arrow);
        g.dispose();
    }
}
