package drpg.model;

/** A live enemy in combat, created from a template and scaled to the dungeon floor. */
public class Enemy {

    private final EnemyTemplate template;
    private final int maxHp;
    private final int floorBonus;
    private final int floor;
    private int hp;

    public Enemy(EnemyTemplate template, int floor) {
        this.template = template;
        this.floor = Math.max(1, floor);
        int extraFloors = this.floor - 1;
        this.maxHp = (int) Math.round(template.hp() * (1.0 + 0.2 * extraFloors));
        this.floorBonus = extraFloors / 2;
        this.hp = maxHp;
    }

    public EnemyTemplate template() {
        return template;
    }

    public String name() {
        return template.name();
    }

    public int hp() {
        return hp;
    }

    public int maxHp() {
        return maxHp;
    }

    public int armorClass() {
        return template.armorClass() + floorBonus;
    }

    public int attackBonus() {
        return template.attackBonus() + floorBonus;
    }

    public String damage() {
        return template.damage();
    }

    public int xpReward() {
        return (int) Math.round(template.xp() * (1.0 + 0.25 * (floor - 1)));
    }

    public int goldReward() {
        return template.gold() + template.gold() * (floor - 1) / 3;
    }

    public void takeDamage(int amount) {
        hp = Math.max(0, hp - Math.max(0, amount));
    }

    public boolean isAlive() {
        return hp > 0;
    }
}
