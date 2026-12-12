package drpg.game;

import drpg.model.CharacterClass;
import drpg.model.Item;
import drpg.model.ItemType;
import drpg.model.Player;

import java.util.List;
import java.util.Optional;

/** Gives a new character the starting equipment of their class, looked up in the item catalog. */
public final class StartingKit {

    private StartingKit() {
    }

    public static void equip(Player player, List<Item> catalog) {
        CharacterClass cls = player.characterClass();
        String weapon = switch (cls) {
            case FIGHTER -> "Short Sword";
            case MAGE -> "Staff";
            case THIEF -> "Dagger";
        };
        String armor = cls == CharacterClass.MAGE ? "Mage Robe" : "Leather Armor";
        int potions = cls == CharacterClass.MAGE ? 3 : 2;

        find(catalog, weapon).ifPresent(player::equip);
        find(catalog, armor).ifPresent(player::equip);
        Optional<Item> potion = catalog.stream()
                .filter(i -> i.type() == ItemType.POTION)
                .min((a, b) -> Integer.compare(a.power(), b.power()));
        for (int i = 0; i < potions && potion.isPresent(); i++) {
            player.addItem(potion.get());
        }
        player.restore();
    }

    private static Optional<Item> find(List<Item> catalog, String name) {
        return catalog.stream().filter(i -> i.name().equals(name)).findFirst();
    }
}
