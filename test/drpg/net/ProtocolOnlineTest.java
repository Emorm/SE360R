package drpg.net;

import drpg.combat.DuelAction;
import drpg.combat.Fighter;
import drpg.dungeon.Direction;
import drpg.model.CharacterClass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Encoding and decoding of the shared dungeon and arena messages. */
class ProtocolOnlineTest {

    private static final Fighter EGE = new Fighter("E|ge", CharacterClass.THIEF, 4, 31, 8, 15, 5, 3, 4, "Dagger", 1, 3);

    @Test
    void positionsAndPeersRoundTrip() {
        Protocol.Position p = new Protocol.Position(20261220L, 3, 12, 7, Direction.WEST, CharacterClass.MAGE, 5);
        assertEquals(p, Protocol.decodePosition(Protocol.decode(Protocol.encodePosition(p))));

        Protocol.Peer peer = Protocol.decodePeer(Protocol.decode(Protocol.encodePeer("Emir", p)));
        assertEquals(new Protocol.Peer("Emir", 3, 12, 7, Direction.WEST, CharacterClass.MAGE, 5), peer);
    }

    @Test
    void fightersSurviveChallengeAndDuelStart() {
        Protocol.Message challenge = Protocol.decode(Protocol.encodeChallenge("Emir", EGE));
        assertEquals("Emir", challenge.field(0));
        assertEquals(EGE, Protocol.decodeFighter(challenge, 1));

        Protocol.Message answer = Protocol.decode(Protocol.encodeAnswer("Emir", true, EGE));
        assertEquals(Protocol.ACCEPT, answer.field(1));
        assertEquals(EGE, Protocol.decodeFighter(answer, 2));

        Fighter other = new Fighter("Emir", CharacterClass.FIGHTER, 2, 25, 4, 14, 3, 2, 8, "Sword", 0, 0);
        Protocol.DuelStart start = Protocol.decodeDuelStart(
                Protocol.decode(Protocol.encodeDuelStart("D1", 1, EGE, other)));
        assertEquals(other, start.you());
        assertEquals(EGE, start.opponent());
    }

    @Test
    void duelStateAndEndRoundTrip() {
        Protocol.DuelState state = new Protocol.DuelState("D1", 10, 2, 0, 4, 1, 30, "line one\nline | two");
        assertEquals(state, Protocol.decodeDuelState(Protocol.decode(Protocol.encodeDuelState(state))));

        Protocol.DuelEnd end = new Protocol.DuelEnd("D1", Protocol.DuelResult.WON, "Emir", "knocked out", 40, 20);
        assertEquals(end, Protocol.decodeDuelEnd(Protocol.decode(Protocol.encodeDuelEnd(end))));

        assertEquals(DuelAction.DEFEND,
                Protocol.decodeDuelAction(Protocol.decode(Protocol.encodeDuelAct("D1", DuelAction.DEFEND))));
    }

    @Test
    void playersRoundTrip() {
        List<Protocol.PlayerInfo> players = List.of(new Protocol.PlayerInfo("Ege", "in the lobby", 2, 1),
                new Protocol.PlayerInfo("Emir", "Lv 3 Mage, floor 2", 0, 0));
        assertEquals(players, Protocol.decodePlayers(Protocol.decode(Protocol.encodePlayers(players))));
    }

    @Test
    void badValuesAreProtocolErrors() {
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodePosition(Protocol.decode("POS|1|1|1|1|UP|MAGE|1")));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodePosition(Protocol.decode("POS|x|1|1|1|NORTH|MAGE|1")));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodeDuelAction(Protocol.decode("DUEL_ACT|D1|CHEAT")));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodeFighter(
                        Protocol.decode("CHALLENGE|Emir|Ege|WIZARD|1|1|1|1|1|1|1|Dagger|0|0"), 1));
    }
}
