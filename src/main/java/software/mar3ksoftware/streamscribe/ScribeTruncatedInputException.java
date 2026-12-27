package software.mar3ksoftware.streamscribe;

/** The input ended before a complete value could be read. */
public class ScribeTruncatedInputException extends ScribeSerializationException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public ScribeTruncatedInputException(String message) {
        super(message);
    }
}
