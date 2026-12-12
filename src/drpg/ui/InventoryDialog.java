package drpg.ui;

import drpg.game.GameSession;
import drpg.model.Item;
import drpg.model.ItemType;
import drpg.model.Player;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.function.Consumer;

/** Modal dialog to drink potions and swap equipment outside of combat. */
public class InventoryDialog extends JDialog {

    private final GameSession session;
    private final Consumer<String> log;
    private final DefaultListModel<Item> model = new DefaultListModel<>();
    private final JList<Item> list = new JList<>(model);
    private final JLabel weaponLabel = Theme.label(" ", Theme.MONO, Theme.TEXT);
    private final JLabel armorLabel = Theme.label(" ", Theme.MONO, Theme.TEXT);
    private final JButton useButton = Theme.button("Use / Equip");

    public InventoryDialog(Window owner, GameSession session, Consumer<String> log) {
        super(owner, "Inventory", ModalityType.APPLICATION_MODAL);
        this.session = session;
        this.log = log;

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel equipped = new JPanel(new GridLayout(2, 1));
        equipped.setOpaque(false);
        equipped.setBorder(Theme.titled("Equipped"));
        equipped.add(weaponLabel);
        equipped.add(armorLabel);
        root.add(equipped, BorderLayout.NORTH);

        Theme.dark(list);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setSelectionBackground(Theme.ACCENT.darker());
        list.addListSelectionListener(e -> updateButton());
        root.add(Theme.scroll(list), BorderLayout.CENTER);

        JButton close = Theme.button("Close");
        useButton.addActionListener(e -> useSelected());
        close.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setOpaque(false);
        buttons.add(useButton);
        buttons.add(close);
        root.add(buttons, BorderLayout.SOUTH);

        setContentPane(root);
        setPreferredSize(new Dimension(460, 400));
        pack();
        setLocationRelativeTo(owner);
        refresh();
    }

    private void useSelected() {
        Item item = list.getSelectedValue();
        if (item != null) {
            log.accept(session.useItem(item));
            refresh();
        }
    }

    private void refresh() {
        Player p = session.player();
        weaponLabel.setText("Weapon: " + p.weapon().describe());
        armorLabel.setText("Armor:  " + p.armor().describe());
        model.clear();
        p.inventory().forEach(model::addElement);
        updateButton();
    }

    private void updateButton() {
        Item item = list.getSelectedValue();
        useButton.setEnabled(item != null);
        useButton.setText(item != null && item.type() == ItemType.POTION ? "Drink" : "Equip");
    }
}
