package software.mar3ksoftware.streamscribe;

/** A cursor move or {@link InteractivePointer} step would leave the valid range. */
public class PointerOverflowException extends ScribeSerializationException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public PointerOverflowException(String message) {
        super(message);
    }
}
