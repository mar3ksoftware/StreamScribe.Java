package software.mar3ksoftware.streamscribe;

/** The input bytes violate the wire format (bad prefix, out-of-range value,
 *  CRC mismatch, length-cap breach, malformed schema definition, ...). */
public class ScribeFormatException extends ScribeSerializationException {
    /** Creates an exception with the given message.
     *
     * @param message the exception message
     */
    public ScribeFormatException(String message) {
        super(message);
    }
}
