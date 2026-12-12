package drpg.io;

import java.io.IOException;

/**
 * Thrown when a character file cannot be used: it is not a character file, it was written by an
 * incompatible version, or its contents were edited into impossible values.
 *
 * <p>A checked exception (it extends {@link IOException}), so callers must catch or declare it.
 * It has the usual four constructors, two of them for exception chaining.</p>
 */
public class SaveFileException extends IOException {

    private static final long serialVersionUID = 1L;

    public SaveFileException() {
        super();
    }

    public SaveFileException(String message) {
        super(message);
    }

    public SaveFileException(String message, Throwable cause) {
        super(message, cause);
    }

    public SaveFileException(Throwable cause) {
        super(cause);
    }
}
