package drpg.io;

import drpg.model.CharacterClass;
import drpg.model.SaveGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterFileTest {

    @TempDir
    Path dir;

    private static SaveGame save(String name, int strength, int level) {
        return new SaveGame(name, CharacterClass.MAGE, strength, 16, 12, 10, level, 420, 17, 9, 99, 7,
                1, 21, List.of(8, 8, 3), 987654321L, 4, 5, 6, "WEST", 250, "2026-12-12T10:00");
    }

    @Test
    void writeThenReadGivesTheSameSave() throws IOException {
        File file = dir.resolve("hero.dchar").toFile();
        SaveGame original = save("Merlin", 10, 3);

        CharacterFile.write(original, file);
        CharacterArchive archive = CharacterFile.read(file);

        assertEquals(original, archive.save());
        assertNotNull(archive.exportedAt());
        assertEquals(file.getPath(), archive.sourceFile());
    }

    @Test
    void transientSourceFileIsNotWrittenIntoTheFile() throws IOException {
        File file = dir.resolve("hero.dchar").toFile();
        CharacterFile.write(save("Merlin", 10, 3), file);
        String content = new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.ISO_8859_1);

        assertTrue(content.contains(CharacterArchive.MAGIC), "custom header is written");
        assertTrue(!content.contains(dir.toString()), "the transient source path is not stored");
    }

    @Test
    void missingFileIsASaveFileException() {
        File file = dir.resolve("nope.dchar").toFile();
        SaveFileException e = assertThrows(SaveFileException.class, () -> CharacterFile.read(file));
        assertTrue(e.getMessage().contains("not found"));
        assertNotNull(e.getCause(), "the original exception is chained");
    }

    @Test
    void textFileIsRejected() throws IOException {
        File file = dir.resolve("notes.dchar").toFile();
        Files.writeString(file.toPath(), "Just some notes, not a character.");
        assertThrows(SaveFileException.class, () -> CharacterFile.read(file));
    }

    @Test
    void otherSerializedObjectsAreRejected() throws IOException {
        File file = dir.resolve("list.dchar").toFile();
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(file))) {
            out.writeObject(new ArrayList<>(List.of("a", "b")));
        }
        assertThrows(SaveFileException.class, () -> CharacterFile.read(file));
    }

    @Test
    void impossibleValuesAreRejected() throws IOException {
        File strong = dir.resolve("strong.dchar").toFile();
        CharacterFile.write(save("Hacker", 99, 3), strong);
        SaveFileException e = assertThrows(SaveFileException.class, () -> CharacterFile.read(strong));
        assertTrue(e.getMessage().contains("99"));

        File leveled = dir.resolve("leveled.dchar").toFile();
        CharacterFile.write(save("Hacker", 10, 500), leveled);
        assertThrows(SaveFileException.class, () -> CharacterFile.read(leveled));
    }

    @Test
    void extensionIsAddedOnlyWhenMissing() {
        assertEquals("hero.dchar", CharacterFile.withExtension(new File("hero")).getName());
        assertEquals("hero.DCHAR", CharacterFile.withExtension(new File("hero.DCHAR")).getName());
    }
}
