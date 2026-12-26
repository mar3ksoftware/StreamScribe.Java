package software.mar3ksoftware.streamscribe;

/** A consume-once {@link StreamBuilder} slot was built twice (or never set). */
public class ContextNullException extends ScribeException {
    /** Creates an exception with the given message. */
    public ContextNullException(String message) {
        super(message);
    }
}
