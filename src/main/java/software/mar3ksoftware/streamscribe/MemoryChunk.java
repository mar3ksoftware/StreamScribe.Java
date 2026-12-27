package software.mar3ksoftware.streamscribe;

/** One chunk of a partitioned buffer: an owned copy of the chunk bytes plus
 *  its absolute position in the source. (The Rust port hands out zero-copy
 *  views; Java copies, documented here.) */
public final class MemoryChunk {
    /** The chunk bytes (owned copy). */
    public final byte[] data;
    /** Absolute position of the first byte in the source. */
    public final int position;

    /** Creates a chunk.
     *
     * @param data the backing bytes
     * @param position the initial cursor position
     */
    public MemoryChunk(byte[] data, int position) {
        this.data = data == null ? new byte[0] : data;
        this.position = position;
    }

    /** Bytes not yet consumed (the whole chunk; chunks are immutable views here).
     *
     * @return the number of bytes from the cursor to the end
     */
    public int remaining() {
        return this.data.length;
    }
}
