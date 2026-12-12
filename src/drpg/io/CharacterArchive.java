package drpg.io;

import drpg.model.Player;
import drpg.model.SaveGame;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;

/**
 * The object written into a character file: a save game plus a little information about the export.
 *
 * <p>Serialization details:</p>
 * <ul>
 *   <li>{@code serialVersionUID} is fixed, so recompiling the game does not break old files.</li>
 *   <li>{@code sourceFile} is {@code transient}: where a file was read from means nothing inside the
 *       file, so it is not written and is {@code null} right after reading.</li>
 *   <li>The private {@code writeObject}/{@code readObject} hooks add a header (magic text and format
 *       version) in front of the default field data and check everything after reading, so a damaged
 *       or hand-edited file is rejected with a {@link SaveFileException} instead of breaking the game.</li>
 * </ul>
 */
public final class CharacterArchive implements Serializable {

    private static final long serialVersionUID = 1L;

    static final String MAGIC = "DUNGEON-DELVER-CHARACTER";
    static final int FORMAT_VERSION = 1;

    static final int MIN_STAT = 3;
    static final int MAX_STAT = 40;
    static final int MAX_LEVEL = 99;

    private final SaveGame save;
    private final String exportedAt;
    private transient String sourceFile;

    public CharacterArchive(SaveGame save, String exportedAt) {
        this.save = save;
        this.exportedAt = exportedAt;
    }

    public SaveGame save() {
        return save;
    }

    public String exportedAt() {
        return exportedAt;
    }

    /** The file this archive was read from, or null if it was not read from a file. */
    public String sourceFile() {
        return sourceFile;
    }

    void setSourceFile(String sourceFile) {
        this.sourceFile = sourceFile;
    }

    // ---- custom serialization ---------------------------------------------------------
    // These two methods must be private: the object streams find and call them by reflection.

    private void writeObject(ObjectOutputStream out) throws IOException {
        out.writeUTF(MAGIC);
        out.writeInt(FORMAT_VERSION);
        out.defaultWriteObject(); // save and exportedAt; sourceFile is transient
    }

    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        String magic = in.readUTF();
        if (!MAGIC.equals(magic)) {
            throw new SaveFileException("This is not a Dungeon Delver character file.");
        }
        int version = in.readInt();
        if (version != FORMAT_VERSION) {
            throw new SaveFileException("Unsupported character file version " + version
                    + " (this game reads version " + FORMAT_VERSION + ").");
        }
        in.defaultReadObject();
        validate();
    }

    /** Rejects values the game could never produce. */
    void validate() throws SaveFileException {
        if (save == null) {
            throw new SaveFileException("The character file contains no character.");
        }
        String name = save.name();
        if (name.length() > Player.MAX_NAME_LENGTH || name.contains("|")) {
            throw new SaveFileException("Invalid character name: " + name);
        }
        int[] stats = {save.strength(), save.intelligence(), save.dexterity(), save.constitution()};
        for (int stat : stats) {
            if (stat < MIN_STAT || stat > MAX_STAT) {
                throw new SaveFileException("Impossible attribute value " + stat + " for " + name + ".");
            }
        }
        if (save.level() < 1 || save.level() > MAX_LEVEL) {
            throw new SaveFileException("Impossible level " + save.level() + " for " + name + ".");
        }
        if (save.floor() < 1 || save.xp() < 0 || save.gold() < 0 || save.kills() < 0 || save.steps() < 0) {
            throw new SaveFileException("The character file for " + name + " contains negative values.");
        }
    }
}
