package software.mar3ksoftware.streamscribe;

/** The Brotli member converter (WIRE-SPEC section 11) with a pluggable codec.
 *
 *  <p>The JDK has no Brotli, so the codec is injected: pass any Brotli
 *  implementation (for example a wrapper around a Brotli library) to
 *  {@link #makeBrotliConverter}. Without a codec, writes fail with a clear
 *  "codec unavailable" format error — mirroring the Rust/Dart ports. The wire
 *  form is identical to .NET's {@code ScribeBrotliConverter}: VarUInt32
 *  compressed length + raw stream (empty payload = a zero length prefix).</p> */
public final class Brotli {
    private Brotli() {
    }

    /** A Brotli compressor/decompressor supplied by the caller. */
    public interface Codec {
        /** Compresses {@code data} into a complete Brotli stream. */
        byte[] compress(byte[] data);

        /** Decompresses a complete Brotli stream, refusing output larger than
         *  {@code maxOutput} bytes. */
        byte[] decompress(byte[] data, int maxOutput);
    }

    /** Builds the Brotli converter around an optional caller-supplied codec
 *
 * @param maxArrayLength the maximum decompressed length accepted
 * @param codec the Brotli codec to use
 * @return a converter using codec
     *  ({@code null} = no codec; writes then fail clearly). */
    public static ScribeConverter makeBrotliConverter(int maxArrayLength, Codec codec) {
        return new BrotliConverter(maxArrayLength, codec);
    }

    /** The Brotli converter (see class docs). */
    public static final class BrotliConverter implements ScribeConverter {
        /** Maximum accepted compressed/decompressed length. */
        public final int maxArrayLength;
        /** The caller-supplied codec, if any. */
        public final Codec codec;

        /** Creates a converter.
         *
         * @param maxArrayLength the maximum decompressed length accepted
         * @param codec the Brotli codec to use
         */
        public BrotliConverter(int maxArrayLength, Codec codec) {
            this.maxArrayLength = maxArrayLength;
            this.codec = codec;
        }

        @Override
        /**
         * The converter's full name.
         *
         * @return the converter name
         */
        public String name() {
            return "StreamScribe.Serialization.ScribeBrotliConverter";
        }

        private Codec requireCodec() {
            if (this.codec == null) {
                throw new ScribeFormatException("Brotli codec unavailable: pass a Brotli codec "
                        + "(e.g. wrapping a Brotli library) to Brotli.makeBrotliConverter.");
            }
            return this.codec;
        }

        @Override
        /**
         * Compresses and writes the bytes value.
         *
         * @param writer the writer to write to
         * @param value the byte[] value to compress
         * @param ctx the converter context
         */
        public void write(WireWriter writer, Object value, ConverterContext ctx) {
            byte[] payload;
            if (value == null) {
                payload = new byte[0];
            } else if (value instanceof byte[]) {
                payload = (byte[]) value;
            } else {
                throw new ScribeFormatException("Brotli converter requires a Bytes value");
            }
            if (payload.length == 0) {
                writer.writeVarUint32(0);
                return;
            }
            byte[] compressed = requireCodec().compress(payload);
            if (compressed.length > this.maxArrayLength) {
                throw new ScribeFormatException("Compressed payload of " + compressed.length
                        + " bytes exceeds the maximum of " + this.maxArrayLength + ".");
            }
            writer.writeVarUint32(compressed.length);
            writer.writeBytes(compressed);
        }

        @Override
        /**
         * Decompresses and reads the bytes value.
         *
         * @param reader the reader to read from
         * @param ctx the converter context
         * @return the decompressed byte[] value
         */
        public Object read(WireReader reader, ConverterContext ctx) {
            long length = reader.readVarUint32();
            if (length > this.maxArrayLength) {
                throw new ScribeFormatException("Compressed payload declares " + length
                        + " bytes, which exceeds the maximum of " + this.maxArrayLength + ".");
            }
            if (length == 0) {
                return new byte[0];
            }
            byte[] compressed = reader.readBytes((int) length);
            byte[] decompressed = requireCodec().decompress(compressed, this.maxArrayLength);
            if (decompressed.length > this.maxArrayLength) {
                throw new ScribeFormatException("Decompressed payload exceeds the maximum of "
                        + this.maxArrayLength + " bytes.");
            }
            return decompressed;
        }
    }
}
