package drpg.combat;

import drpg.model.Ability;
import drpg.model.Enemy;
import drpg.model.Item;
import drpg.model.Player;
import drpg.model.StatType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Turn-based combat between the player and one enemy. The player acts first; if the enemy
 * survives and the player did not escape, the enemy answers. Hits use a d20 roll plus
 * attack bonus against armor class: a natural 20 always hits (and doubles the damage dice),
 * a natural 1 always misses.
 */
public class CombatEngine {

    public static final int FLEE_DIFFICULTY = 10;

    private final Player player;
    private final Enemy enemy;
    private final Dice dice;
    private CombatOutcome outcome = CombatOutcome.ONGOING;

    public CombatEngine(Player player, Enemy enemy, Dice dice) {
        this.player = player;
        this.enemy = enemy;
        this.dice = dice;
    }

    public static boolean isHit(int naturalRoll, int attackBonus, int targetArmorClass) {
        if (naturalRoll >= 20) {
            return true;
        }
        if (naturalRoll <= 1) {
            return false;
        }
        return naturalRoll + attackBonus >= targetArmorClass;
    }

    /** Performs one player action (and the enemy's reply). Returns the combat log lines. */
    public List<String> perform(CombatAction action) {
        if (outcome != CombatOutcome.ONGOING) {
            throw new IllegalStateException("Combat is already over: " + outcome);
        }
        List<String> log = new ArrayList<>();
        boolean usedTurn = switch (action) {
            case ATTACK -> weaponAttack(log, 0, 0, 0, "attack");
            case ABILITY -> useAbility(log);
            case POTION -> drinkPotion(log);
            case FLEE -> tryToFlee(log);
        };
        if (!enemy.isAlive()) {
            outcome = CombatOutcome.VICTORY;
            log.add("The " + enemy.name() + " is defeated!");
        } else if (outcome == CombatOutcome.ONGOING && usedTurn) {
            enemyTurn(log);
        }
        return log;
    }

    private boolean weaponAttack(List<String> log, int hitModifier, int extraDice, int extraSides, String verb) {
        int roll = dice.d20();
        int bonus = player.attackBonus() + hitModifier;
        if (!isHit(roll, bonus, enemy.armorClass())) {
            log.add("You " + verb + " the " + enemy.name() + " but miss. (d20=" + roll
                    + signed(bonus) + " vs AC " + enemy.armorClass() + ")");
            return true;
        }
        boolean critical = roll >= 20;
        int multiplier = critical ? 2 : 1;
        int damage = dice.roll(multiplier, player.weapon().power()) + player.damageBonus();
        if (extraDice > 0) {
            damage += dice.roll(extraDice * multiplier, extraSides);
        }
        damage = Math.max(1, damage);
        enemy.takeDamage(damage);
        log.add((critical ? "CRITICAL HIT! " : "") + "You " + verb + " the " + enemy.name()
                + " with your " + player.weapon().name() + " for " + damage + " damage.");
        return true;
    }

    private boolean useAbility(List<String> log) {
        Ability ability = player.characterClass().ability();
        if (!player.spendMp(ability.mpCost())) {
            log.add("Not enough MP for " + ability.displayName() + " (needs " + ability.mpCost() + ").");
            return false;
        }
        switch (ability) {
            case POWER_ATTACK -> weaponAttack(log, -2, 1, 8, "power attack");
            case SNEAK_ATTACK -> weaponAttack(log, 2, 2, 6, "sneak attack");
            case FIREBALL -> {
                int damage = Math.max(1, dice.roll(3, 6) + player.stats().modifier(StatType.INT));
                enemy.takeDamage(damage);
                log.add("A Fireball engulfs the " + enemy.name() + " for " + damage + " damage!");
            }
        }
        return true;
    }

    private boolean drinkPotion(List<String> log) {
        Optional<Item> potion = player.firstPotion();
        if (potion.isEmpty()) {
            log.add("You have no potions.");
            return false;
        }
        player.removeItem(potion.get());
        int healed = player.heal(potion.get().power() + dice.roll(2, 4));
        log.add("You drink a " + potion.get().name() + " and recover " + healed + " HP.");
        return true;
    }

    private boolean tryToFlee(List<String> log) {
        int roll = dice.d20() + player.stats().modifier(StatType.DEX);
        if (roll >= FLEE_DIFFICULTY) {
            outcome = CombatOutcome.FLED;
            log.add("You escape from the " + enemy.name() + "!");
        } else {
            log.add("You try to flee, but the " + enemy.name() + " blocks your way!");
        }
        return true;
    }

    private void enemyTurn(List<String> log) {
        int roll = dice.d20();
        if (!isHit(roll, enemy.attackBonus(), player.armorClass())) {
            log.add("The " + enemy.name() + " attacks and misses.");
            return;
        }
        int damage = dice.roll(enemy.damage());
        if (roll >= 20) {
            damage += dice.roll(enemy.damage());
        }
        damage = Math.max(1, damage);
        player.takeDamage(damage);
        log.add((roll >= 20 ? "CRITICAL! " : "") + "The " + enemy.name() + " hits you for " + damage + " damage.");
        if (!player.isAlive()) {
            outcome = CombatOutcome.DEFEAT;
            log.add("You have been slain by the " + enemy.name() + "...");
        }
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    public CombatOutcome outcome() {
        return outcome;
    }

    public Player player() {
        return player;
    }

    public Enemy enemy() {
        return enemy;
    }
}
