package drpg.io;

import drpg.model.SaveGame;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.io.StreamCorruptedException;
import java.time.LocalDateTime;

/**
 * Exports a character to a file and imports it again, so it can be backed up or moved to another
 * computer. The file is a Java object stream holding one {@link CharacterArchive}.
 */
public final class CharacterFile {

    public static final String EXTENSION = "dchar";

    /**
     * Only our own classes and the few JDK classes a save uses may be read back. Without such a
     * filter, reading an untrusted object stream can create objects of any class on the class path.
     */
    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=10;maxrefs=1000;maxbytes=1000000;maxarray=10000;"
                    + "drpg.io.CharacterArchive;drpg.model.SaveGame;drpg.model.CharacterClass;"
                    + "java.lang.Enum;java.lang.Number;java.lang.Integer;java.lang.String;"
                    + "java.lang.Object;" // element type of the Object[] inside a serialized List.of(..)
                    + "java.util.ImmutableCollections$*;java.util.CollSer;!*");

    private CharacterFile() {
    }

    /** Adds the file extension if the user did not type one. */
    public static File withExtension(File file) {
        return file.getName().toLowerCase().endsWith("." + EXTENSION)
                ? file
                : new File(file.getParentFile(), file.getName() + "." + EXTENSION);
    }

    /** Writes the save to the file. Streams are chained: object -> buffered -> file. */
    public static void write(SaveGame save, File file) throws IOException {
        CharacterArchive archive = new CharacterArchive(save, LocalDateTime.now().withNano(0).toString());
        // each stream is its own resource: if a constructor throws, the streams before it are still closed
        try (OutputStream fileOut = new BufferedOutputStream(new FileOutputStream(file));
             ObjectOutputStream out = new ObjectOutputStream(fileOut)) {
            out.writeObject(archive);
        }
    }

    /**
     * Reads a character file. Every problem is reported as a {@link SaveFileException} with a message
     * that can be shown to the player; the original exception is kept as its cause.
     */
    public static CharacterArchive read(File file) throws SaveFileException {
        // new ObjectInputStream(..) already reads the stream header and throws for a foreign file, so
        // the file stream must be a separate resource or it would stay open (and locked on Windows)
        try (InputStream fileIn = new BufferedInputStream(new FileInputStream(file));
             ObjectInputStream in = new ObjectInputStream(fileIn)) {
            in.setObjectInputFilter(FILTER);
            Object object = in.readObject();
            if (!(object instanceof CharacterArchive archive)) {
                throw new SaveFileException("This file does not contain a character.");
            }
            archive.setSourceFile(file.getPath());
            return archive;
        } catch (SaveFileException e) {
            throw e; // already has a good message (must be caught before IOException, its super class)
        } catch (FileNotFoundException e) {
            throw new SaveFileException("File not found: " + file.getName(), e);
        } catch (StreamCorruptedException | InvalidClassException | ClassNotFoundException e) {
            throw new SaveFileException(file.getName() + " is not a valid character file.", e);
        } catch (IllegalArgumentException e) {
            // thrown by the SaveGame record constructor for missing values
            throw new SaveFileException(file.getName() + " contains an invalid character: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new SaveFileException("Could not read " + file.getName() + ": " + e.getMessage(), e);
        }
    }
}
