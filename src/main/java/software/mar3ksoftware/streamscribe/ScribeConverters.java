package software.mar3ksoftware.streamscribe;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Built-in member converters (WIRE-SPEC section 11), the LZ4 converter, and
 *  the process-wide named-converter registry (mirrors
 *  {@code ScribeConverters.Register}). */
public final class ScribeConverters {
    private ScribeConverters() {
    }

    /** IEEE CRC32 of all preceding bytes, stored as uint32 (member endian). */
    public static final class Crc32Converter implements ScribeConverter {
        @Override
        /**
         * The converter's full name.
         *
         * @return the converter name
         */
        public String name() {
            return "StreamScribe.Serialization.ScribeCrc32Converter";
        }

        @Override
        /**
         * Writes the converted value.
         *
         * @param writer the writer (preceding bytes are checksummed)
         * @param value the member value (ignored; the CRC covers preceding bytes)
         * @param ctx the converter context (member endian)
         */
        public void write(WireWriter writer, Object value, ConverterContext ctx) {
            long crc = Crc32.crc32(writer.toBytes());
            writer.writeU32(crc, ctx.endian);
        }

        @Override
        /**
         * Reads the stored CRC and validates it against the preceding bytes.
         *
         * @param reader the reader positioned just past the preceding bytes
         * @param ctx the converter context (member endian)
         * @return the stored CRC value as a long
         */
        public Object read(WireReader reader, ConverterContext ctx) {
            int pos = reader.position();
            long computed = Crc32.crc32(Arrays.copyOf(reader.toBytes(), pos));
            long stored = reader.readU32(ctx.endian);
            if (stored != computed) {
                throw new ScribeFormatException(
                        "CRC32 mismatch: stored " + stored + ", computed " + computed + ".");
            }
            return Long.valueOf(stored);
        }
    }

    /** The shared CRC32 converter instance.
     *
     * @return the shared CRC32 converter instance
     */
    public static ScribeConverter crc32Converter() {
        return new Crc32Converter();
    }

    /** The {@code ScribeLz4Converter} field converter for {@code bytes}
     *  members: VarUInt32 original length + VarUInt32 compressed length +
     *  raw block. */
    public static final class Lz4Converter implements ScribeConverter {
        /** Maximum accepted original/compressed length. */
        public final int maxArrayLength;

        /** A converter with the default 1,000,000 cap. */
        public Lz4Converter() {
            this(ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH);
        }

        /** A converter with an explicit cap.
         *
         * @param maxArrayLength the maximum decompressed length accepted
         */
        public Lz4Converter(int maxArrayLength) {
            this.maxArrayLength = maxArrayLength;
        }

        @Override
        /**
         * The converter's full name.
         *
         * @return the converter name
         */
        public String name() {
            return "StreamScribe.Serialization.ScribeLz4Converter";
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
                throw new ScribeFormatException("LZ4 converter requires a Bytes value");
            }
            if (payload.length > this.maxArrayLength) {
                throw new ScribeFormatException("LZ4 original length " + payload.length
                        + " exceeds the maximum of " + this.maxArrayLength + ".");
            }
            if (payload.length == 0) {
                writer.writeVarUint32(0);
                writer.writeVarUint32(0);
                return;
            }
            byte[] compressed = Lz4.encodeLz4Block(payload);
            writer.writeVarUint32(payload.length);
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
            long originalLength = reader.readVarUint32();
            if (originalLength > this.maxArrayLength) {
                throw new ScribeFormatException("LZ4 original length " + originalLength
                        + " exceeds the maximum of " + this.maxArrayLength + ".");
            }
            long compressedLength = reader.readVarUint32();
            if (compressedLength > this.maxArrayLength) {
                throw new ScribeFormatException("LZ4 compressed length " + compressedLength
                        + " exceeds the maximum of " + this.maxArrayLength + ".");
            }
            byte[] compressed = reader.readBytes((int) compressedLength);
            if (originalLength == 0) {
                return new byte[0];
            }
            return Lz4.decodeLz4Block(compressed, (int) originalLength, this.maxArrayLength);
        }
    }

    /** The shared LZ4 converter (default cap).
     *
     * @return the shared LZ4 converter instance
     */
    public static ScribeConverter lz4Converter() {
        return new Lz4Converter();
    }

    private static final class RegistryEntry {
        final ScribeConverter converter;
        final String valueType;

        RegistryEntry(ScribeConverter converter, String valueType) {
            this.converter = converter;
            this.valueType = valueType;
        }
    }

    private static final Map<String, RegistryEntry> REGISTRY = new HashMap<String, RegistryEntry>();

    /** Registers a converter under a process-wide name for use via
     *  {@code converterName} on fields. Names are case-sensitive; duplicates
     *  throw; there is no unregister. Registration must happen before first use.
     *  {@code valueType} (nullable) pins the member type the converter handles
     *  (e.g. {@code "int32"}); a pinned converter used on a different member
     *
     * @param name the registered converter name
     * @param converter the converter instance
     * @param valueType the member type the converter applies to
     *  type is rejected. */
    public static synchronized void register(String name, ScribeConverter converter, String valueType) {
        if (name == null || name.trim().isEmpty()) {
            throw new ScribeFormatException("Inline converter name must not be null, empty or whitespace.");
        }
        if (REGISTRY.containsKey(name)) {
            throw new ScribeFormatException("Inline converter '" + name
                    + "' is already registered. Converter names are process-wide; use a unique name (e.g. with a type prefix).");
        }
        REGISTRY.put(name, new RegistryEntry(converter, valueType));
    }

    /** Registers a converter without a member-type pin.
     *
     * @param name the registered converter name
     * @param converter the converter instance
     */
    public static void register(String name, ScribeConverter converter) {
        register(name, converter, null);
    }

    /** Resolves a registered named converter (used by the typed codec).
     *
     * @param name the registered converter name to resolve
     * @param fieldType the member the converter is applied to (for error messages)
     * @param label the converter attribute label (for error messages)
     * @return the resolved converter instance
     */
    public static synchronized ScribeConverter resolveNamed(String name, String fieldType, String label) {
        RegistryEntry entry = REGISTRY.get(name);
        if (entry == null) {
            throw new ScribeFormatException("Member '" + label + "' names unknown inline converter '"
                    + name + "'. Register it with ScribeConverters.register before serializing.");
        }
        if (entry.valueType != null && fieldType != null && !entry.valueType.equals(fieldType)) {
            throw new ScribeFormatException("Member '" + label + "' has type '" + fieldType
                    + "' but inline converter '" + name + "' handles '" + entry.valueType
                    + "'. They must match exactly.");
        }
        return entry.converter;
    }

    /** Test helper: clears the named registry. The other ports have no
     *  unregister by design; this exists so Java test suites can isolate cases
     *  (not used by library code). */
    public static synchronized void clearNamedForTests() {
        REGISTRY.clear();
    }
}
