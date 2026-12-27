package software.mar3ksoftware.streamscribe;

/** Context handed to custom converters. */
public final class ConverterContext {
    /** The member's effective byte order. */
    public final Endian endian;
    /** The active safety caps. */
    public final ScribeOptions options;

    /** Creates a converter context.
     *
     * @param endian the member byte order
     * @param options the codec options
     */
    public ConverterContext(Endian endian, ScribeOptions options) {
        this.endian = endian == null ? Endian.Little : endian;
        this.options = options == null ? ScribeOptions.defaults() : options;
    }
}
