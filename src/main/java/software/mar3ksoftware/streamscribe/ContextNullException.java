package software.mar3ksoftware.streamscribe;

/** A consume-once {@link StreamBuilder} slot was built twice (or never set). */
public class ContextNullException extends ScribeSerializationException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public ContextNullException(String message) {
        super(message);
    }
}
