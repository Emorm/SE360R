package drpg.ui;

import javax.swing.BorderFactory;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.util.List;
import javax.swing.JPanel;

/** Scrolling message log. Must only be used on the EDT. */
public class MessageLog extends JPanel {

    private static final int MAX_LINES = 300;

    private final JTextArea area = new JTextArea();

    public MessageLog() {
        super(new BorderLayout());
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(Theme.BACKGROUND);
        area.setForeground(Theme.TEXT);
        area.setFont(Theme.MONO);
        area.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        area.setFocusable(false);
        JScrollPane scroll = Theme.scroll(area);
        add(scroll, BorderLayout.CENTER);
    }

    public void append(String line) {
        if (area.getDocument().getLength() > 0) {
            area.append("\n");
        }
        area.append(line);
        trim();
        area.setCaretPosition(area.getDocument().getLength());
    }

    public void appendAll(List<String> lines) {
        lines.forEach(this::append);
    }

    public void clear() {
        area.setText("");
    }

    private void trim() {
        int extra = area.getLineCount() - MAX_LINES;
        if (extra > 0) {
            try {
                area.getDocument().remove(0, area.getLineEndOffset(extra - 1));
            } catch (BadLocationException ignored) {
                // nothing to trim
            }
        }
    }
}
