package drpg.ui;

import drpg.net.NetClient;
import drpg.net.Protocol;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/**
 * Online lobby: connect to the leaderboard server, chat with other players and see the shared
 * leaderboard. Network callbacks arrive on the EDT (see {@link NetClient}).
 */
public class LobbyWindow extends JDialog implements NetClient.Listener {

    private final NetClient client;
    private final Supplier<String> defaultName;
    private final JTextField hostField = field("localhost", 10);
    private final JTextField portField = field(String.valueOf(Protocol.DEFAULT_PORT), 5);
    private final JTextField nameField = field("", 10);
    private final JButton connectButton = Theme.button("Connect");
    private final JLabel status = Theme.label("Offline", Theme.MONO, Theme.DIM);
    private final MessageLog chat = new MessageLog();
    private final DefaultListModel<String> scores = new DefaultListModel<>();
    private final JTextField input = field("", 30);
    private final JButton sendButton = Theme.button("Send");

    public LobbyWindow(JFrame owner, NetClient client, Supplier<String> defaultName) {
        super(owner, "Online Lobby", false);
        this.client = client;
        this.defaultName = defaultName;
        client.addListener(this);

        JPanel root = new JPanel(new BorderLayout(6, 6));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.setOpaque(false);
        top.add(Theme.label("Server", Theme.MONO, Theme.TEXT));
        top.add(hostField);
        top.add(Theme.label("Port", Theme.MONO, Theme.TEXT));
        top.add(portField);
        top.add(Theme.label("Name", Theme.MONO, Theme.TEXT));
        top.add(nameField);
        top.add(connectButton);
        top.add(status);
        root.add(top, BorderLayout.NORTH);

        JPanel chatPanel = new JPanel(new BorderLayout());
        chatPanel.setOpaque(false);
        chatPanel.setBorder(Theme.titled("Chat"));
        chatPanel.add(chat, BorderLayout.CENTER);
        JPanel scorePanel = new JPanel(new BorderLayout());
        scorePanel.setOpaque(false);
        scorePanel.setBorder(Theme.titled("Online Leaderboard"));
        JList<String> scoreList = Theme.dark(new JList<>(scores));
        scorePanel.add(Theme.scroll(scoreList), BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, chatPanel, scorePanel);
        split.setResizeWeight(0.6);
        split.setBorder(null);
        split.setOpaque(false);
        root.add(split, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.setOpaque(false);
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(sendButton, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);

        connectButton.addActionListener(e -> toggleConnection());
        sendButton.addActionListener(e -> sendChat());
        input.addActionListener(e -> sendChat());

        setContentPane(root);
        setPreferredSize(new Dimension(820, 460));
        pack();
        setLocationRelativeTo(owner);
        updateControls();
    }

    private static JTextField field(String text, int columns) {
        JTextField f = new JTextField(text, columns);
        f.setFont(Theme.MONO);
        f.setBackground(Theme.BACKGROUND);
        f.setForeground(Theme.TEXT);
        f.setCaretColor(Theme.TEXT);
        return f;
    }

    /** Shows the window and fills in the current character name if the field is empty. */
    public void open() {
        if (nameField.getText().isBlank()) {
            nameField.setText(defaultName.get());
        }
        setVisible(true);
        toFront();
    }

    private void toggleConnection() {
        if (client.isConnected()) {
            client.disconnect();
            return;
        }
        String host = hostField.getText().trim();
        String name = nameField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            status.setText("Bad port");
            return;
        }
        if (name.isEmpty()) {
            status.setText("Enter a name");
            return;
        }
        connectButton.setEnabled(false);
        status.setText("Connecting...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                client.connect(host, port, name);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    status.setText("Online as " + name);
                } catch (InterruptedException | ExecutionException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    status.setText("Offline");
                    chat.append("Could not connect to " + host + ":" + port + " (" + cause.getMessage() + ")."
                            + " Is the server running? Start it with server.bat.");
                }
                updateControls();
            }
        }.execute();
    }

    private void sendChat() {
        String text = input.getText();
        if (!text.isBlank() && client.isConnected()) {
            client.sendChat(text);
            input.setText("");
        }
    }

    private void updateControls() {
        boolean online = client.isConnected();
        connectButton.setEnabled(true);
        connectButton.setText(online ? "Disconnect" : "Connect");
        hostField.setEnabled(!online);
        portField.setEnabled(!online);
        nameField.setEnabled(!online);
        input.setEnabled(online);
        sendButton.setEnabled(online);
    }

    // ---- NetClient.Listener (called on the EDT) ----------------------------------

    @Override
    public void onScores(List<Protocol.ScoreEntry> entries) {
        scores.clear();
        int rank = 1;
        for (Protocol.ScoreEntry e : entries) {
            scores.addElement(String.format("%2d. %-16s %6d  F%-2d %s", rank++, e.name(), e.score(), e.floor(),
                    e.characterClass()));
        }
        if (entries.isEmpty()) {
            scores.addElement("(no scores yet)");
        }
    }

    @Override
    public void onChat(String from, String text) {
        chat.append(from + ": " + text);
    }

    @Override
    public void onInfo(String text) {
        chat.append("* " + text);
    }

    @Override
    public void onDisconnected() {
        status.setText("Offline");
        chat.append("* Disconnected from server.");
        updateControls();
    }
}
