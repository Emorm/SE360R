package drpg.combat;

import drpg.model.Ability;
import drpg.model.CharacterClass;
import drpg.model.Player;
import drpg.model.StatType;

/**
 * The combat numbers of a character, as sent to the server for an arena duel. A duel is fought by
 * this copy at full health, so the real character can never die in the arena.
 */
public record Fighter(String name, CharacterClass characterClass, int level, int maxHp, int maxMp,
                      int armorClass, int attackBonus, int damageBonus, int weaponSides, String weaponName,
                      int intModifier, int dexModifier) {

    public Fighter {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A fighter needs a name");
        }
        if (characterClass == null) {
            throw new IllegalArgumentException("A fighter needs a class");
        }
        weaponName = weaponName == null || weaponName.isBlank() ? "Fists" : weaponName;
    }

    public static Fighter of(Player p) {
        return new Fighter(p.name(), p.characterClass(), p.level(), p.maxHp(), p.maxMp(), p.armorClass(),
                p.attackBonus(), p.damageBonus(), p.weapon().power(), p.weapon().name(),
                p.stats().modifier(StatType.INT), p.stats().modifier(StatType.DEX));
    }

    public Ability ability() {
        return characterClass.ability();
    }

    /**
     * The same fighter with every number forced into a range the game can really produce. The server
     * uses this on everything a client sends, so a modified client cannot enter with 9999 HP.
     */
    public Fighter sanitized() {
        String cleanName = name.length() > Player.MAX_NAME_LENGTH ? name.substring(0, Player.MAX_NAME_LENGTH) : name;
        return new Fighter(cleanName, characterClass, clamp(level, 1, 99), clamp(maxHp, 1, 600),
                clamp(maxMp, 0, 300), clamp(armorClass, 5, 35), clamp(attackBonus, -5, 30),
                clamp(damageBonus, -5, 20), clamp(weaponSides, 1, 12), weaponName,
                clamp(intModifier, -5, 20), clamp(dexModifier, -5, 20));
    }

    /** "Ege, level 4 Thief (Dagger)" */
    public String describe() {
        return name + ", level " + level + " " + characterClass.displayName() + " (" + weaponName + ")";
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
