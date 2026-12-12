package drpg.ui;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** A horizontal bar such as "HP 12/20". */
public class StatBar extends JComponent {

    private final String label;
    private final Color color;
    private int value;
    private int max = 1;

    public StatBar(String label, Color color) {
        this.label = label;
        this.color = color;
        setPreferredSize(new Dimension(200, 20));
        setMinimumSize(new Dimension(80, 18));
    }

    public void setValues(int value, int max) {
        this.value = value;
        this.max = Math.max(1, max);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();
        g.setColor(Theme.BACKGROUND);
        g.fillRect(0, 0, w, h);
        int filled = (int) Math.round((w - 2) * Math.max(0, Math.min(1.0, value / (double) max)));
        g.setColor(color.darker());
        g.fillRect(1, 1, filled, h - 2);
        g.setColor(color);
        g.fillRect(1, 1, filled, (h - 2) / 2);
        g.setColor(Theme.PANEL_LIGHT);
        g.drawRect(0, 0, w - 1, h - 1);
        g.setFont(Theme.MONO_SMALL);
        FontMetrics fm = g.getFontMetrics();
        String text = label + " " + value + "/" + max;
        g.setColor(Color.WHITE);
        g.drawString(text, (w - fm.stringWidth(text)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
        g.dispose();
    }
}
