package software.mar3ksoftware.streamscribe;

/** Information about one scanned frame ({@link ScribeFraming#scanFrames}). */
public final class ScribeFrameInfo {
    /** Zero-based frame index. */
    public final int index;
    /** Byte offset of the frame header. */
    public final int offset;
    /** Declared payload length in bytes (as framed, i.e. compressed length
     *  when LZ4 framing is in use). */
    public final int payloadLength;
    /** Offset of the payload within the buffer. */
    public final int payloadOffset;
    /** Total frame size (header + payload). */
    public final int totalLength;
    /** False when the declared payload extends past the buffer end. */
    public final boolean complete;

    /** Creates a frame info record.
     *
     * @param index the zero-based frame index
     * @param offset the frame start offset in the input
     * @param payloadLength the frame payload length in bytes
     * @param payloadOffset the payload start offset in the input
     * @param totalLength the total frame length in bytes including header
     * @param complete whether the frame is complete (not truncated)
     */
    public ScribeFrameInfo(int index, int offset, int payloadLength, int payloadOffset, int totalLength, boolean complete) {
        this.index = index;
        this.offset = offset;
        this.payloadLength = payloadLength;
        this.payloadOffset = payloadOffset;
        this.totalLength = totalLength;
        this.complete = complete;
    }
}
