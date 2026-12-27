package software.mar3ksoftware.streamscribe;

import java.util.Map;

/** A read-only stream over an owned copy of the bytes (mirrors .NET's
 *  {@code ImmutableStream}). */
public final class ImmutableStream {
    private final WireReader reader;

    /** A stream over a copy of {@code bytes}.
     *
     * @param bytes the underlying bytes to read from
     */
    public ImmutableStream(byte[] bytes) {
        this.reader = new WireReader(bytes);
    }

    /** The underlying reader (cursor shared).
     *
     * @return a new reader positioned at the current cursor
     */
    public WireReader reader() {
        return this.reader;
    }

    /** Current cursor position.
     *
     * @return the current cursor position
     */
    public int position() {
        return this.reader.position();
    }

    /** Buffer length.
     *
     * @return the total length in bytes
     */
    public int length() {
        return this.reader.length();
    }

    /** Whether the buffer is empty.
     *
     * @return true if the stream is empty
     */
    public boolean isEmpty() {
        return this.reader.isEmpty();
    }

    /** Unconsumed tail.
     *
     * @return a copy of the bytes from the cursor to the end
     */
    public byte[] slice() {
        return this.reader.remainingBytes();
    }

    /** Reads a model row from the cursor.
     *
     * @param model the model definition to read
     * @param options codec options
     * @return the decoded model row
     */
    public Map<String, Object> readModel(ModelDef model, ScribeOptions options) {
        return ScribeModel.readObject(this.reader, model, options);
    }

    /** Reads a model row from the cursor with default caps.
     *
     * @param model the model definition to read
     * @return the decoded model row
     */
    public Map<String, Object> readModel(ModelDef model) {
        return readModel(model, ScribeOptions.defaults());
    }
}
