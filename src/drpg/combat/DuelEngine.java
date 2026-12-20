package drpg.combat;

import java.util.ArrayList;
import java.util.List;

/**
 * Rules of an arena duel between two players. Runs on the server, which rolls all the dice, so
 * neither client can cheat. The rules are the ones of {@link CombatEngine}: d20 + attack bonus
 * against armor class, natural 20 doubles the damage dice, natural 1 always misses.
 *
 * <p>Fighters are numbered 0 and 1. Whoever wins the initiative roll (d20 + DEX modifier) starts;
 * after that the turns alternate. After {@link #MAX_TURNS} turns the fighter with the larger share of
 * their hit points left wins.</p>
 */
public class DuelEngine {

    public static final int MAX_TURNS = 40;
    public static final int DEFEND_BONUS = 4;
    /** Result while the duel is still going. */
    public static final int ONGOING = -2;
    /** Result of a draw. */
    public static final int DRAW = -1;

    private final Fighter[] fighters;
    private final int[] hp = new int[2];
    private final int[] mp = new int[2];
    private final boolean[] defending = new boolean[2];
    private final Dice dice;
    private int turn;
    private int turnsTaken;
    private int winner = ONGOING;
    private String endReason = "";

    public DuelEngine(Fighter a, Fighter b, Dice dice) {
        this.fighters = new Fighter[]{a, b};
        this.dice = dice;
        for (int i = 0; i < 2; i++) {
            hp[i] = fighters[i].maxHp();
            mp[i] = fighters[i].maxMp();
        }
    }

    /** Rolls initiative and returns the opening log lines. Call once before the first action. */
    public List<String> start() {
        int a = dice.d20() + fighters[0].dexModifier();
        int b = dice.d20() + fighters[1].dexModifier();
        turn = b > a ? 1 : 0;
        return List.of("Initiative: " + fighters[0].name() + " " + a + ", " + fighters[1].name() + " " + b + ".",
                fighters[turn].name() + " strikes first!");
    }

    /** Performs the action of the fighter whose turn it is. Returns the log lines of this turn. */
    public List<String> act(int actor, DuelAction action) {
        if (isOver()) {
            throw new IllegalStateException("The duel is over");
        }
        if (actor != turn) {
            throw new IllegalStateException("It is not " + fighters[actor].name() + "'s turn");
        }
        List<String> log = new ArrayList<>();
        int target = 1 - actor;
        defending[actor] = false; // the guard of the last turn ends now
        boolean usedTurn = switch (action) {
            case ATTACK -> weaponAttack(log, actor, target, 0, 0, 0, "attacks");
            case ABILITY -> ability(log, actor, target);
            case DEFEND -> defend(log, actor);
            case YIELD -> {
                finish(target, fighters[actor].name() + " yields");
                log.add(fighters[actor].name() + " yields. " + fighters[target].name() + " wins the duel!");
                yield true;
            }
        };
        if (!isOver() && hp[target] <= 0) {
            finish(actor, fighters[target].name() + " was knocked out");
            log.add(fighters[target].name() + " falls! " + fighters[actor].name() + " wins the duel!");
        }
        if (usedTurn && !isOver()) {
            nextTurn(log);
        }
        return log;
    }

    /** The active fighter ran out of time: they hesitate and only raise their guard. */
    public List<String> timeout() {
        List<String> log = new ArrayList<>();
        log.add(fighters[turn].name() + " hesitates...");
        log.addAll(act(turn, DuelAction.DEFEND));
        return log;
    }

    /** Ends the duel because a fighter left (for example a lost connection). */
    public void forfeit(int quitter, String reason) {
        if (!isOver()) {
            finish(1 - quitter, reason);
        }
    }

    private boolean weaponAttack(List<String> log, int actor, int target, int hitModifier, int extraDice,
                                 int extraSides, String verb) {
        Fighter f = fighters[actor];
        int roll = dice.d20();
        int bonus = f.attackBonus() + hitModifier;
        int armor = armorOf(target);
        if (!CombatEngine.isHit(roll, bonus, armor)) {
            log.add(f.name() + " " + verb + " but misses. (d20=" + roll + signed(bonus) + " vs AC " + armor + ")");
            return true;
        }
        int multiplier = roll >= 20 ? 2 : 1;
        int damage = dice.roll(multiplier, f.weaponSides()) + f.damageBonus();
        if (extraDice > 0) {
            damage += dice.roll(extraDice * multiplier, extraSides);
        }
        damage = Math.max(1, damage);
        hp[target] = Math.max(0, hp[target] - damage);
        log.add((roll >= 20 ? "CRITICAL! " : "") + f.name() + " " + verb + " with the " + f.weaponName()
                + " for " + damage + " damage.");
        return true;
    }

    private boolean ability(List<String> log, int actor, int target) {
        Fighter f = fighters[actor];
        int cost = f.ability().mpCost();
        if (mp[actor] < cost) {
            log.add(f.name() + " does not have enough MP for " + f.ability().displayName() + ".");
            return false;
        }
        mp[actor] -= cost;
        switch (f.ability()) {
            case POWER_ATTACK -> weaponAttack(log, actor, target, -2, 1, 8, "power attacks");
            case SNEAK_ATTACK -> weaponAttack(log, actor, target, 2, 2, 6, "sneak attacks");
            case FIREBALL -> {
                int damage = Math.max(1, dice.roll(3, 6) + f.intModifier());
                if (defending[target]) {
                    damage = Math.max(1, damage / 2); // a raised shield halves the blast
                }
                hp[target] = Math.max(0, hp[target] - damage);
                log.add(f.name() + " hurls a Fireball for " + damage + " damage!");
            }
        }
        return true;
    }

    private boolean defend(List<String> log, int actor) {
        defending[actor] = true;
        mp[actor] = Math.min(fighters[actor].maxMp(), mp[actor] + 1);
        log.add(fighters[actor].name() + " raises their guard (+" + DEFEND_BONUS + " AC).");
        return true;
    }

    private void nextTurn(List<String> log) {
        turnsTaken++;
        if (turnsTaken >= MAX_TURNS) {
            double a = hp[0] / (double) fighters[0].maxHp();
            double b = hp[1] / (double) fighters[1].maxHp();
            if (Math.abs(a - b) < 1e-9) {
                finish(DRAW, "time is up, both equally hurt");
                log.add("Time is up! The duel is a draw.");
            } else {
                int best = a > b ? 0 : 1;
                finish(best, "time is up, " + fighters[best].name() + " is less hurt");
                log.add("Time is up! " + fighters[best].name() + " wins on points.");
            }
            return;
        }
        turn = 1 - turn;
    }

    private void finish(int winnerIndex, String reason) {
        winner = winnerIndex;
        endReason = reason;
    }

    private int armorOf(int index) {
        return fighters[index].armorClass() + (defending[index] ? DEFEND_BONUS : 0);
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    // ---- state ----------------------------------------------------------------------------

    public boolean isOver() {
        return winner != ONGOING;
    }

    /** 0 or 1 for a winner, {@link #DRAW}, or {@link #ONGOING}. */
    public int winner() {
        return winner;
    }

    public String endReason() {
        return endReason;
    }

    public int turn() {
        return turn;
    }

    public int turnsTaken() {
        return turnsTaken;
    }

    public int hp(int index) {
        return hp[index];
    }

    public int mp(int index) {
        return mp[index];
    }

    public boolean isDefending(int index) {
        return defending[index];
    }

    public Fighter fighter(int index) {
        return fighters[index];
    }
}
