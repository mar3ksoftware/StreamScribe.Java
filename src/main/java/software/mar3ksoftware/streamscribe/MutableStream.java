package software.mar3ksoftware.streamscribe;

import java.util.Arrays;
import java.util.Map;

/** A cursor-based read/write stream over a growable buffer (mirrors the .NET
 *  {@code MutableStream}). A single cursor: writes overwrite at the cursor
 *  and extend at the end (zero-filling any gap); reads advance the cursor. */
public final class MutableStream {
    private byte[] buf;
    private int pos;

    /** An empty stream. */
    public MutableStream() {
        this.buf = new byte[0];
        this.pos = 0;
    }

    /** A stream over a copy of {@code bytes}, cursor at 0.
     *
     * @param bytes the initial contents
     * @return a new mutable stream over a copy of bytes
     */
    public static MutableStream fromBytes(byte[] bytes) {
        MutableStream s = new MutableStream();
        s.buf = bytes == null ? new byte[0] : bytes.clone();
        return s;
    }

    /** Current cursor position.
     *
     * @return the current cursor position
     */
    public int position() {
        return this.pos;
    }

    /** Moves the cursor (beyond-end positions are allowed and zero-filled on the next write).
     *
     * @param pos the absolute byte offset to move the cursor to
     */
    public void setPosition(int pos) {
        this.pos = pos;
    }

    /** Buffer length.
     *
     * @return the total length in bytes
     */
    public int length() {
        return this.buf.length;
    }

    /** Whether the buffer is empty.
     *
     * @return true if the stream is empty
     */
    public boolean isEmpty() {
        return this.buf.length == 0;
    }

    /** Bytes not yet consumed from the cursor.
     *
     * @return the number of bytes from the cursor to the end
     */
    public int remaining() {
        return Math.max(0, this.buf.length - this.pos);
    }

    /** The whole buffer (a copy).
     *
     * @return a copy of all bytes in the stream
     */
    public byte[] toBytes() {
        return this.buf.clone();
    }

    /** A copy of the unconsumed tail.
     *
     * @return a copy of the bytes from the cursor to the end
     */
    public byte[] slice() {
        int from = Math.min(this.pos, this.buf.length);
        return Arrays.copyOfRange(this.buf, from, this.buf.length);
    }

    /** An independent copy (buffer + cursor).
     *
     * @return an independent copy of this stream
     */
    public MutableStream cloneStream() {
        MutableStream copy = new MutableStream();
        copy.buf = this.buf.clone();
        copy.pos = this.pos;
        return copy;
    }

    /** Replaces every buffer byte with {@code value} (length unchanged;
 *
 * @param value the byte value to fill with
     *  the cursor parks at the end, like the other ports' fillWith). */
    public void fillWith(int value) {
        Arrays.fill(this.buf, (byte) value);
        this.pos = this.buf.length;
    }

    /** CRC-32 (IEEE) over the whole buffer.
     *
     * @return the CRC-32 (IEEE) checksum over all bytes in the stream
     */
    public long crc32() {
        return Crc32.crc32(this.buf);
    }

    /** CRC-32C (Castagnoli) over the whole buffer.
     *
     * @return the CRC-32C (Castagnoli) checksum over all bytes in the stream
     */
    public long crc32c() {
        return Crc32.crc32c(this.buf);
    }

    private void writeAtCursor(byte[] bytes) {
        if (this.pos > this.buf.length) {
            this.buf = Arrays.copyOf(this.buf, this.pos);
        }
        int end = this.pos + bytes.length;
        if (end <= this.buf.length) {
            System.arraycopy(bytes, 0, this.buf, this.pos, bytes.length);
        } else {
            int overwrite = this.buf.length - this.pos;
            if (overwrite > 0) {
                System.arraycopy(bytes, 0, this.buf, this.pos, overwrite);
            }
            int newLen = end;
            byte[] grown = Arrays.copyOf(this.buf, newLen);
            System.arraycopy(bytes, overwrite, grown, this.buf.length, bytes.length - overwrite);
            this.buf = grown;
        }
        this.pos = end;
    }

    /** Writes raw bytes at the cursor (overwrite/append semantics).
     *
     * @param bytes the bytes to append at the cursor
     */
    public void writeBytes(byte[] bytes) {
        writeAtCursor(bytes == null ? new byte[0] : bytes);
    }

    /** Writes a model row at the cursor (into a scratch writer first, then
     *  spliced at the cursor — so CRC-converter fields see only the model's
     *
     * @param model the model definition to write
     * @param row the model row to write
     * @param options codec options
     *  own preceding bytes, as in the other ports). */
    public void writeModel(ModelDef model, Map<String, Object> row, ScribeOptions options) {
        WireWriter scratch = new WireWriter();
        ScribeModel.writeObject(scratch, model, row, options);
        writeAtCursor(scratch.toBytes());
    }

    /** Writes a model row at the cursor with default caps.
     *
     * @param model the model definition to write
     * @param row the model row to write
     */
    public void writeModel(ModelDef model, Map<String, Object> row) {
        writeModel(model, row, ScribeOptions.defaults());
    }

    /** Reads a model row from the cursor.
     *
     * @param model the model definition to read
     * @param options codec options
     * @return the decoded model row
     */
    public Map<String, Object> readModel(ModelDef model, ScribeOptions options) {
        WireReader reader = new WireReader(this.buf, options.maxArrayLength);
        reader.setPosition(Math.min(this.pos, reader.length()));
        Map<String, Object> row = ScribeModel.readObject(reader, model, options);
        this.pos = reader.position();
        return row;
    }

    /** Reads {@code count} bytes at the cursor into a fresh array.
     *
     * @param count the number of bytes to read
     * @return the bytes read, in order
     */
    public byte[] readBytes(int count) {
        WireReader reader = new WireReader(this.buf);
        reader.setPosition(this.pos);
        byte[] out = reader.readBytes(count);
        this.pos = reader.position();
        return out;
    }

    /** Serializes {@code row} under {@code model} at the cursor.
     *
     * @param model the model definition to write
     * @param row the model row to write
     */
    public void writeObjectAtCursor(ModelDef model, Map<String, Object> row) {
        writeModel(model, row, ScribeOptions.defaults());
    }

}
