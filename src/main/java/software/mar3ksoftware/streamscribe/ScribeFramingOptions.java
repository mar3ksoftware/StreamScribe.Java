package software.mar3ksoftware.streamscribe;

/** Frame length-prefix options. Defaults ({@code u32}, little, no
 *  compression) produce frames byte-identical to earlier releases. */
public final class ScribeFramingOptions {
    /** Length prefix width. */
    public ScribeFrameLengthPrefix lengthPrefix = ScribeFrameLengthPrefix.U32;
    /** Byte order for u16/u32 prefixes. */
    public Endian endian = Endian.Little;
    /** Per-frame compression. */
    public ScribeFrameCompression compression = ScribeFrameCompression.None;
    /** Maximum accepted frame payload length on read. */
    public long maxPayload = ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH;

    /** Creates options with the default (u32/little/none) framing. */
    public ScribeFramingOptions() {
    }

    /** The default options. */
    public static ScribeFramingOptions defaults() {
        return new ScribeFramingOptions();
    }

    /** Sets the prefix width. */
    public ScribeFramingOptions withPrefix(ScribeFrameLengthPrefix prefix) {
        this.lengthPrefix = prefix;
        return this;
    }

    /** Sets the byte order. */
    public ScribeFramingOptions withEndian(Endian endian) {
        this.endian = endian;
        return this;
    }

    /** Sets compression. */
    public ScribeFramingOptions withCompression(ScribeFrameCompression compression) {
        this.compression = compression;
        return this;
    }

    /** Sets the read cap. */
    public ScribeFramingOptions withMaxPayload(long max) {
        this.maxPayload = max;
        return this;
    }
}
