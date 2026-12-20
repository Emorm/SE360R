package drpg.game;

import drpg.combat.CombatAction;
import drpg.db.DefaultData;
import drpg.history.EventType;
import drpg.history.GameEvent;
import drpg.model.CharacterClass;
import drpg.model.Player;
import drpg.model.Stats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every action of a session produces a history event with the right position and stats. */
class GameSessionHistoryTest {

    private final List<GameEvent> events = new ArrayList<>();
    private GameSession session;

    @BeforeEach
    void setUp() {
        Player p = Player.create("Ege", CharacterClass.FIGHTER, new Stats(14, 10, 12, 12));
        StartingKit.equip(p, DefaultData.ITEMS);
        session = new GameSession(p, 42L, DefaultData.ENEMIES, DefaultData.ITEMS, new Random(3));
        session.setEncounterChance(0);
        session.setRoamerBase(0);
        session.enterFloor(1);
        session.setHistory(events::add);
    }

    private List<EventType> types() {
        return events.stream().map(GameEvent::type).toList();
    }

    @Test
    void stepsAndTurnsAreRecordedWithTheNewPosition() {
        MoveResult result = session.moveForward();
        session.turnLeft();
        session.turnRight();
        assertEquals(MoveResult.Status.MOVED, result.status());
        assertEquals(List.of(EventType.MOVE, EventType.TURN_LEFT, EventType.TURN_RIGHT), types());
        GameEvent step = events.get(0);
        assertEquals(session.x(), step.x());
        assertEquals(session.y(), step.y());
        assertEquals(1, step.floor());
        assertEquals("Ege", step.character());
        assertEquals(session.player().maxHp(), step.maxHp());
    }

    @Test
    void wallsAreRecordedAsBlocked() {
        for (int i = 0; i < 4; i++) {
            session.turnLeft();
            if (!session.dungeon().isWalkable(session.x() + session.facing().dx, session.y() + session.facing().dy)) {
                break;
            }
        }
        events.clear();
        if (session.moveForward().status() == MoveResult.Status.BLOCKED) {
            assertEquals(List.of(EventType.BLOCKED), types());
        }
    }

    @Test
    void aFightIsRecordedRoundByRound() {
        session.setEncounterChance(1);
        Encounter encounter = null;
        for (int i = 0; i < 20 && encounter == null; i++) {
            MoveResult r = session.moveForward();
            if (r.status() == MoveResult.Status.BLOCKED) {
                session.turnRight();
            }
            encounter = r.encounter();
        }
        assertNotNull(encounter);
        session.combatAction(CombatAction.ATTACK);
        assertTrue(types().contains(EventType.ENCOUNTER));
        GameEvent round = events.get(events.size() - 1);
        assertEquals(EventType.ATTACK, round.type());
        assertEquals(encounter.enemy().name(), round.subject());
        assertFalse(round.detail().isBlank(), "the combat log is in the detail");
    }

    @Test
    void manualEventsCarryASnapshot() {
        session.recordEvent(EventType.SAVED, "", "Saved", true);
        GameEvent saved = events.get(0);
        assertNotNull(saved.snapshot());
        assertEquals(session.player().inventory().size(), saved.snapshot().inventoryItemIds().size());
    }

    @Test
    void duelRewardsAreAppliedAndRecorded() {
        int goldBefore = session.player().gold();
        session.applyDuelResult("Emir", true, 1000, 30);
        assertEquals(goldBefore + 30, session.player().gold());
        assertTrue(session.player().level() > 1);
        assertTrue(types().contains(EventType.DUEL_ENDED));
        assertTrue(types().contains(EventType.LEVEL_UP));
        assertTrue(events.stream().filter(e -> e.type() == EventType.LEVEL_UP).allMatch(e -> e.snapshot() != null));
    }
}
