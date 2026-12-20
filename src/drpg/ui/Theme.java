package drpg.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.border.Border;
import javax.swing.border.TitledBorder;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Colors, fonts and small factory methods for the retro dungeon look. */
public final class Theme {

    public static final Color BACKGROUND = new Color(0x12, 0x10, 0x18);
    public static final Color PANEL = new Color(0x1E, 0x1B, 0x26);
    public static final Color PANEL_LIGHT = new Color(0x2C, 0x28, 0x38);
    public static final Color TEXT = new Color(0xE8, 0xE0, 0xC8);
    public static final Color DIM = new Color(0x90, 0x88, 0x78);
    public static final Color ACCENT = new Color(0xE0, 0xA8, 0x40);
    public static final Color HP = new Color(0xC0, 0x40, 0x40);
    public static final Color MP = new Color(0x40, 0x70, 0xD0);
    public static final Color XP = new Color(0x60, 0xB0, 0x50);
    /** Other adventurers in the same dungeon (online). */
    public static final Color PEER = new Color(0x50, 0xC8, 0xD8);

    public static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 14);
    public static final Font MONO_SMALL = new Font(Font.MONOSPACED, Font.PLAIN, 12);
    public static final Font MONO_BOLD = new Font(Font.MONOSPACED, Font.BOLD, 14);
    public static final Font HEADING = new Font(Font.SERIF, Font.BOLD, 22);
    public static final Font TITLE = new Font(Font.SERIF, Font.BOLD, 48);

    private Theme() {
    }

    public static JButton button(String text) {
        JButton b = new JButton(text);
        b.setFont(MONO_BOLD);
        b.setForeground(TEXT);
        b.setBackground(PANEL_LIGHT);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT.darker()),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)));
        b.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (b.isEnabled()) {
                    b.setBackground(PANEL_LIGHT.brighter());
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                b.setBackground(PANEL_LIGHT);
            }
        });
        return b;
    }

    public static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    public static Border titled(String title) {
        TitledBorder border = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(ACCENT.darker()), title);
        border.setTitleColor(ACCENT);
        border.setTitleFont(MONO_BOLD);
        return BorderFactory.createCompoundBorder(border, BorderFactory.createEmptyBorder(4, 6, 4, 6));
    }

    /** Applies the dark colors to a component (non-recursive). */
    public static <T extends JComponent> T dark(T c) {
        c.setBackground(PANEL);
        c.setForeground(TEXT);
        c.setFont(MONO);
        return c;
    }

    public static JScrollPane scroll(JComponent content) {
        JScrollPane pane = new JScrollPane(content);
        pane.setBorder(BorderFactory.createLineBorder(PANEL_LIGHT));
        pane.getViewport().setBackground(PANEL);
        return pane;
    }

    /** Parses "#RRGGBB", falling back to gray. */
    public static Color parse(String hex) {
        try {
            return Color.decode(hex);
        } catch (RuntimeException e) {
            return Color.GRAY;
        }
    }
}
