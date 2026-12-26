package software.mar3ksoftware.streamscribe;

import java.util.Map;

/** A read-only stream over an owned copy of the bytes (mirrors .NET's
 *  {@code ImmutableStream}). */
public final class ImmutableStream {
    private final WireReader reader;

    /** A stream over a copy of {@code bytes}. */
    public ImmutableStream(byte[] bytes) {
        this.reader = new WireReader(bytes);
    }

    /** The underlying reader (cursor shared). */
    public WireReader reader() {
        return this.reader;
    }

    /** Current cursor position. */
    public int position() {
        return this.reader.position();
    }

    /** Buffer length. */
    public int length() {
        return this.reader.length();
    }

    /** Whether the buffer is empty. */
    public boolean isEmpty() {
        return this.reader.isEmpty();
    }

    /** Unconsumed tail. */
    public byte[] slice() {
        return this.reader.remainingBytes();
    }

    /** Reads a model row from the cursor. */
    public Map<String, Object> readModel(ModelDef model, ScribeOptions options) {
        return ScribeModel.readObject(this.reader, model, options);
    }

    /** Reads a model row from the cursor with default caps. */
    public Map<String, Object> readModel(ModelDef model) {
        return readModel(model, ScribeOptions.defaults());
    }
}
