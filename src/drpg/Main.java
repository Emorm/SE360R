package drpg;

import drpg.ui.GameFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Entry point of the game client. All Swing work starts on the Event Dispatch Thread. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
                // the default look and feel is fine as a fallback
            }
            GameFrame frame = new GameFrame();
            frame.setVisible(true);
        });
    }
}
