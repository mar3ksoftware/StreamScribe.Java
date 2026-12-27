package software.mar3ksoftware.streamscribe;

/** The remote peer's layout fingerprint differs from the local definition —
 *  the two ends speak different protocol versions. */
public class ScribeHandshakeException extends ScribeSerializationException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public ScribeHandshakeException(String message) {
        super(message);
    }
}
