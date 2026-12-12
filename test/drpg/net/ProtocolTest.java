package drpg.net;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolTest {

    @Test
    void encodesSimpleMessage() {
        assertEquals("CHAT|hello world", Protocol.encode(Protocol.CHAT, "hello world"));
        assertEquals("GET_SCORES", Protocol.encode(Protocol.GET_SCORES));
    }

    @Test
    void decodesSimpleMessage() {
        Protocol.Message m = Protocol.decode("CHAT|Alice|hi there");
        assertEquals("CHAT", m.type());
        assertEquals(List.of("Alice", "hi there"), m.fields());
    }

    @Test
    void specialCharactersSurviveARoundTrip() {
        String nasty = "a|b\\c\nd\re \\p |";
        String line = Protocol.encode(Protocol.CHAT, nasty, "");
        assertFalse(line.contains("\n"), "encoded message must be one line");
        Protocol.Message m = Protocol.decode(line);
        assertEquals(List.of(nasty, ""), m.fields());
    }

    @Test
    void scoresRoundTrip() {
        List<Protocol.ScoreEntry> scores = List.of(
                new Protocol.ScoreEntry("Alice", 1500, 6, "Mage"),
                new Protocol.ScoreEntry("B|ob", 900, 4, "Thief"));
        Protocol.Message m = Protocol.decode(Protocol.encodeScores(scores));
        assertEquals(Protocol.SCORES, m.type());
        assertEquals(scores, Protocol.decodeScores(m));
    }

    @Test
    void emptyScoreList() {
        Protocol.Message m = Protocol.decode(Protocol.encodeScores(List.of()));
        assertTrue(Protocol.decodeScores(m).isEmpty());
    }

    @Test
    void singleScoreRoundTrip() {
        Protocol.ScoreEntry e = new Protocol.ScoreEntry("Zed", 77, 2, "Fighter");
        assertEquals(e, Protocol.decodeScore(Protocol.decode(Protocol.encodeScore(e))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "chat|lowercase type", "CHAT|bad escape \\x", "CHAT|dangling\\", "1BAD|x"})
    void rejectsMalformedLines(String line) {
        assertThrows(IllegalArgumentException.class, () -> Protocol.decode(line));
    }

    @Test
    void rejectsBadScores() {
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodeScores(Protocol.decode("SCORES|Alice|notANumber|1|Mage")));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decodeScores(Protocol.decode("SCORES|Alice|10")));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.decode("CHAT").field(0));
    }

    @Test
    void rejectsBadTypeWhenEncoding() {
        assertThrows(IllegalArgumentException.class, () -> Protocol.encode("bad type"));
    }
}
