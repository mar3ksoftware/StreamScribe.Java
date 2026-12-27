package software.mar3ksoftware.streamscribe;

/**
 * Base type for all StreamScribe failures (the Java analogue of the other
 * ports' typed error classes). Unchecked, mirroring .NET exception behavior:
 * malformed data throws rather than producing partial values.
 */
public class ScribeSerializationException extends RuntimeException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public ScribeSerializationException(String message) {
        super(message);
    }
}
