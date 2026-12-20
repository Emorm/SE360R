package drpg.ui;

import drpg.dungeon.Direction;
import drpg.dungeon.Dungeon;
import drpg.game.GameSession;
import drpg.game.ViewSnapshot;
import drpg.net.Peers;
import drpg.net.Protocol;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;

/**
 * First-person view of the dungeon in the style of the early grid crawlers. The screen is split
 * into nested rectangles ("planes"), one per tile of distance. Walls are drawn from the farthest
 * tile to the nearest one, so closer walls simply paint over farther ones (painter's algorithm).
 */
public class DungeonView extends JComponent {

    private static final int MAX_DEPTH = 5;
    private static final double PERSPECTIVE = 0.85;
    private static final Color STONE = new Color(0x7A, 0x6C, 0x5A);
    private static final Color MORTAR = new Color(0x2A, 0x24, 0x1E);

    private GameSession session;
    private Peers peers;

    public DungeonView() {
        setPreferredSize(new Dimension(640, 440));
        setOpaque(true);
    }

    /** Other adventurers to draw (online play), or null. */
    public void setPeers(Peers peers) {
        this.peers = peers;
    }

    public void setSession(GameSession session) {
        this.session = session;
        repaint();
    }

    private static Rectangle plane(int w, int h, double depth) {
        double f = 1.0 / (1.0 + depth * PERSPECTIVE);
        int pw = (int) Math.round(w * f);
        int ph = (int) Math.round(h * f);
        return new Rectangle((w - pw) / 2, (h - ph) / 2, pw, ph);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();

        g.setPaint(new GradientPaint(0, 0, new Color(0x1C, 0x18, 0x24), 0, h / 2f, new Color(0x06, 0x05, 0x09)));
        g.fillRect(0, 0, w, h / 2);
        g.setPaint(new GradientPaint(0, h / 2f, new Color(0x08, 0x07, 0x0A), 0, h, new Color(0x40, 0x34, 0x2A)));
        g.fillRect(0, h / 2, w, h - h / 2);

        if (session == null) {
            g.dispose();
            return;
        }
        ViewSnapshot v = session.view();
        Dungeon d = v.dungeon();
        Direction fwd = v.facing();
        Direction left = fwd.left();
        Direction right = fwd.right();

        java.util.List<Protocol.Peer> here = peers == null ? java.util.List.of() : peers.onFloor(v.floor());

        Rectangle[] planes = new Rectangle[MAX_DEPTH + 2];
        for (int i = 0; i < planes.length; i++) {
            planes[i] = plane(w, h, i);
        }

        // how many tiles ahead are open, and is there a wall right after them?
        int visible = MAX_DEPTH;
        boolean wallAhead = false;
        for (int depth = 1; depth <= MAX_DEPTH; depth++) {
            if (!d.isWalkable(v.x() + fwd.dx * depth, v.y() + fwd.dy * depth)) {
                visible = depth;
                wallAhead = true;
                break;
            }
        }

        for (int depth = visible - 1; depth >= 0; depth--) {
            Rectangle near = planes[depth];
            Rectangle far = planes[depth + 1];
            int cx = v.x() + fwd.dx * depth;
            int cy = v.y() + fwd.dy * depth;

            if (depth == visible - 1) {
                if (wallAhead) {
                    drawFrontWall(g, far, depth + 1);
                } else {
                    g.setColor(Color.BLACK);
                    g.fill(far);
                }
            }

            // left side of this tile
            int lx = cx + left.dx;
            int ly = cy + left.dy;
            if (!d.isWalkable(lx, ly)) {
                drawSideWall(g, near, far, true, depth);
            } else {
                Rectangle face = new Rectangle(far.x - far.width, far.y, far.width, far.height);
                drawOpening(g, face, new Rectangle(near.x, 0, far.x - near.x, h),
                        !d.isWalkable(lx + fwd.dx, ly + fwd.dy), depth + 1);
            }

            // right side of this tile
            int rx = cx + right.dx;
            int ry = cy + right.dy;
            if (!d.isWalkable(rx, ry)) {
                drawSideWall(g, near, far, false, depth);
            } else {
                Rectangle face = new Rectangle(far.x + far.width, far.y, far.width, far.height);
                drawOpening(g, face, new Rectangle(far.x + far.width, 0, near.x + near.width - far.x - far.width, h),
                        !d.isWalkable(rx + fwd.dx, ry + fwd.dy), depth + 1);
            }

            if (d.isStairs(cx, cy)) {
                drawStairs(g, near, far);
            }
            if (depth > 0 && v.hasEnemyAt(cx, cy)) {
                drawEnemy(g, plane(w, h, depth + 0.5), depth);
            }
            if (depth > 0) {
                for (Protocol.Peer p : here) {
                    if (p.x() == cx && p.y() == cy) {
                        drawAdventurer(g, plane(w, h, depth + 0.5), depth, p);
                        break;
                    }
                }
            }
        }

        drawCompass(g, w, v);
        g.dispose();
    }

    private static double light(int depth) {
        return Math.max(0.12, 1.0 - depth * 0.17);
    }

    private static Color shade(Color c, double f) {
        return new Color((int) (c.getRed() * f), (int) (c.getGreen() * f), (int) (c.getBlue() * f));
    }

    private static void drawFrontWall(Graphics2D g, Rectangle r, int depth) {
        double f = light(depth);
        g.setColor(shade(STONE, f));
        g.fill(r);
        // brick pattern
        g.setColor(shade(MORTAR, Math.max(0.4, f)));
        g.setStroke(new BasicStroke(Math.max(1f, 3f / (depth + 1))));
        int rows = 6;
        for (int i = 1; i < rows; i++) {
            int y = r.y + r.height * i / rows;
            g.drawLine(r.x, y, r.x + r.width, y);
        }
        for (int i = 0; i < rows; i++) {
            int y1 = r.y + r.height * i / rows;
            int y2 = r.y + r.height * (i + 1) / rows;
            int offset = (i % 2 == 0) ? 0 : r.width / 8;
            for (int x = r.x + offset + r.width / 4; x < r.x + r.width; x += r.width / 4) {
                g.drawLine(x, y1, x, y2);
            }
        }
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(2f));
        g.draw(r);
    }

    private static void drawSideWall(Graphics2D g, Rectangle near, Rectangle far, boolean leftSide, int depth) {
        int nx = leftSide ? near.x : near.x + near.width;
        int fx = leftSide ? far.x : far.x + far.width;
        Polygon p = new Polygon(
                new int[]{nx, fx, fx, nx},
                new int[]{near.y, far.y, far.y + far.height, near.y + near.height}, 4);
        double f = light(depth) * 0.75;
        g.setPaint(new GradientPaint(nx, 0, shade(STONE, f), fx, 0, shade(STONE, light(depth + 1) * 0.75)));
        g.fill(p);
        g.setColor(shade(MORTAR, 0.8));
        g.setStroke(new BasicStroke(1f));
        for (int i = 1; i < 6; i++) {
            int y1 = near.y + near.height * i / 6;
            int y2 = far.y + far.height * i / 6;
            g.drawLine(nx, y1, fx, y2);
        }
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(2f));
        g.draw(p);
    }

    /** A side passage: show the wall facing us further down it, or darkness if it goes on. */
    private static void drawOpening(Graphics2D g, Rectangle face, Rectangle clip, boolean wall, int depth) {
        if (clip.width <= 0) {
            return;
        }
        Shape oldClip = g.getClip();
        g.clip(clip);
        if (wall) {
            drawFrontWall(g, face, depth);
        } else {
            g.setColor(Color.BLACK);
            g.fill(face);
        }
        g.setClip(oldClip);
    }

    private static void drawStairs(Graphics2D g, Rectangle near, Rectangle far) {
        int nb = near.y + near.height;
        int fb = far.y + far.height;
        int top = fb + (nb - fb) / 4;
        int bottom = nb - (nb - fb) / 4;
        Polygon hole = new Polygon(
                new int[]{far.x + far.width / 4, far.x + far.width * 3 / 4, near.x + near.width * 3 / 4, near.x + near.width / 4},
                new int[]{top, top, bottom, bottom}, 4);
        g.setColor(new Color(0x0A, 0x08, 0x06));
        g.fill(hole);
        g.setColor(Theme.ACCENT.darker());
        g.setStroke(new BasicStroke(2f));
        g.draw(hole);
        for (int i = 1; i < 4; i++) {
            int y = top + (bottom - top) * i / 4;
            double t = i / 4.0;
            int x1 = (int) (far.x + far.width / 4.0 + (near.x + near.width / 4.0 - far.x - far.width / 4.0) * t);
            int x2 = (int) (far.x + far.width * 0.75 + (near.x + near.width * 0.75 - far.x - far.width * 0.75) * t);
            g.drawLine(x1, y, x2, y);
        }
    }

    private static void drawEnemy(Graphics2D g, Rectangle mid, int depth) {
        double f = light(depth) + 0.15;
        int bw = (int) (mid.width * 0.28);
        int bh = (int) (mid.height * 0.55);
        int bx = mid.x + (mid.width - bw) / 2;
        int by = mid.y + mid.height - bh - mid.height / 20;
        g.setColor(shade(new Color(0x50, 0x30, 0x40), Math.min(1, f)));
        g.fillOval(bx, by, bw, bh);
        g.fillOval(bx + bw / 4, by - bh / 4, bw / 2, bh / 2);
        int eye = Math.max(2, bw / 10);
        g.setColor(new Color(255, 60, 40));
        g.fillOval(bx + bw / 2 - eye * 2, by - bh / 10, eye, eye);
        g.fillOval(bx + bw / 2 + eye, by - bh / 10, eye, eye);
    }

    /** Another player: a cloaked figure with a lantern and a name tag. */
    private static void drawAdventurer(Graphics2D g, Rectangle mid, int depth, Protocol.Peer p) {
        double f = Math.min(1, light(depth) + 0.25);
        int bw = (int) (mid.width * 0.22);
        int bh = (int) (mid.height * 0.62);
        int bx = mid.x + (mid.width - bw) / 2;
        int by = mid.y + mid.height - bh - mid.height / 20;
        g.setColor(shade(new Color(0x30, 0x60, 0x70), f));
        g.fill(new Polygon(new int[]{bx, bx + bw, bx + bw / 2}, new int[]{by + bh, by + bh, by + bh / 6}, 3));
        g.fillOval(bx + bw / 4, by, bw / 2, bw / 2);
        int lamp = Math.max(3, bw / 5);
        g.setColor(new Color(255, 220, 120));
        g.fillOval(bx + bw - lamp / 2, by + bh / 2, lamp, lamp);
        String label = p.name() + " (Lv " + p.level() + ")";
        g.setFont(Theme.MONO_SMALL);
        int tw = g.getFontMetrics().stringWidth(label);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(bx + bw / 2 - tw / 2 - 4, by - 20, tw + 8, 16);
        g.setColor(Theme.PEER);
        g.drawString(label, bx + bw / 2 - tw / 2, by - 8);
    }

    private static void drawCompass(Graphics2D g, int w, ViewSnapshot v) {
        String text = "Floor " + v.floor() + "   Facing " + v.facing().name();
        g.setFont(Theme.MONO_BOLD);
        int tw = g.getFontMetrics().stringWidth(text);
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRoundRect((w - tw) / 2 - 10, 6, tw + 20, 24, 10, 10);
        g.setColor(Theme.ACCENT);
        g.drawString(text, (w - tw) / 2, 23);
    }
}
