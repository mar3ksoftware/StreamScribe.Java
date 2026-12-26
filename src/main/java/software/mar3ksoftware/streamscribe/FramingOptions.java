package software.mar3ksoftware.streamscribe;

/** Frame length-prefix options. Defaults ({@code u32}, little, no
 *  compression) produce frames byte-identical to earlier releases. */
public final class FramingOptions {
    /** Length prefix width. */
    public FrameLengthPrefix lengthPrefix = FrameLengthPrefix.U32;
    /** Byte order for u16/u32 prefixes. */
    public Endian endian = Endian.Little;
    /** Per-frame compression. */
    public FrameCompression compression = FrameCompression.None;
    /** Maximum accepted frame payload length on read. */
    public long maxPayload = ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH;

    /** Creates options with the default (u32/little/none) framing. */
    public FramingOptions() {
    }

    /** The default options. */
    public static FramingOptions defaults() {
        return new FramingOptions();
    }

    /** Sets the prefix width. */
    public FramingOptions withPrefix(FrameLengthPrefix prefix) {
        this.lengthPrefix = prefix;
        return this;
    }

    /** Sets the byte order. */
    public FramingOptions withEndian(Endian endian) {
        this.endian = endian;
        return this;
    }

    /** Sets compression. */
    public FramingOptions withCompression(FrameCompression compression) {
        this.compression = compression;
        return this;
    }

    /** Sets the read cap. */
    public FramingOptions withMaxPayload(long max) {
        this.maxPayload = max;
        return this;
    }
}
