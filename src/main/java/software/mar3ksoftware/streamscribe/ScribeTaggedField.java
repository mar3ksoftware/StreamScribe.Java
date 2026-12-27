package software.mar3ksoftware.streamscribe;

/** One preserved tagged field (unknown-field preservation API). */
public final class ScribeTaggedField {
    /** The field tag. */
    public final int tag;
    /** The raw field payload. */
    public final byte[] payload;

    /** Creates a tagged field.
     *
     * @param tag the field tag
     * @param payload the field payload bytes
     */
    public ScribeTaggedField(int tag, byte[] payload) {
        this.tag = tag;
        this.payload = payload == null ? new byte[0] : payload;
    }
}
