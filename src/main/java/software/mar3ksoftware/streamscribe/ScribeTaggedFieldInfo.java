package software.mar3ksoftware.streamscribe;

/** Information about one scanned tagged field ({@link ScribeFraming#scanTaggedFields}). */
public final class ScribeTaggedFieldInfo {
    /** The field tag (0 for a trailing partial header). */
    public final int tag;
    /** Byte offset of the field header. */
    public final int offset;
    /** Declared payload length. */
    public final int payloadLength;
    /** Offset of the payload. */
    public final int payloadOffset;
    /** False when truncated or out of order. */
    public final boolean complete;

    /** Creates a tagged field info record.
     *
     * @param tag the field tag
     * @param offset the field start offset in the input
     * @param payloadLength the payload length in bytes
     * @param payloadOffset the payload start offset in the input
     * @param complete whether the field is complete (not truncated)
     */
    public ScribeTaggedFieldInfo(int tag, int offset, int payloadLength, int payloadOffset, boolean complete) {
        this.tag = tag;
        this.offset = offset;
        this.payloadLength = payloadLength;
        this.payloadOffset = payloadOffset;
        this.complete = complete;
    }
}
