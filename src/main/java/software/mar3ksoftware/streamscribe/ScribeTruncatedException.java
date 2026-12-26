package software.mar3ksoftware.streamscribe;

/** The input ended before a complete value could be read. */
public class ScribeTruncatedException extends ScribeException {
    /** Creates an exception with the given message. */
    public ScribeTruncatedException(String message) {
        super(message);
    }
}
