package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Message framing and tagged envelopes (WIRE-SPEC section 14): by default
 *  4-byte little-endian length-prefixed frames (configurable to 1- or 2-byte
 *  prefixes, byte order, and per-frame LZ4 compression via
 *  {@link ScribeFramingOptions}), plus strictly-increasing tag+length+payload
 *  envelopes for independently versioned fields.
 *
 *  <p>The Java API is buffer-oriented: frames are {@code [length][payload]}
 *  byte strings ({@link #writeMessageFrame}), read back from a byte array at an
 *  offset ({@link #readMessageFrame}) or scanned ({@link #scanFrames}). Model
 *  convenience helpers ({@link #writeMessage}/{@link #readMessage}) mirror
 *  the other ports' frame APIs.</p> */
public final class ScribeFraming {
    private ScribeFraming() {
    }

    /** The payload and next offset returned by {@link #readMessageFrame}. */
    public static final class ReadResult {
        /** The (decompressed) frame payload. */
        public final byte[] payload;
        /** Offset just past this frame (where the next frame starts). */
        public final int nextOffset;

        /** Creates a read result.
         *
         * @param payload the frame payload
         * @param nextOffset the offset just past the frame
         */
        public ReadResult(byte[] payload, int nextOffset) {
            this.payload = payload;
            this.nextOffset = nextOffset;
        }
    }

    /** Wraps a frame payload for LZ4 compression framing.
     *
     * @param payload the frame payload to compress
     * @param maxLength the maximum uncompressed length allowed
     * @return the compressed payload
     */
    public static byte[] compressFramePayload(byte[] payload, int maxLength) {
        if (payload.length > maxLength) {
            throw new ScribeFormatException("Frame payload of " + payload.length
                    + " byte(s) exceeds the maximum of " + maxLength
                    + " (MaxArrayLength) and cannot be LZ4-compressed.");
        }
        WireWriter writer = new WireWriter();
        if (payload.length == 0) {
            writer.writeVarUint32(0);
            writer.writeVarUint32(0);
            return writer.toBytes();
        }
        byte[] compressed = Lz4.encodeLz4Block(payload);
        writer.writeVarUint32(payload.length);
        writer.writeVarUint32(compressed.length);
        writer.writeBytes(compressed);
        return writer.toBytes();
    }

    /** Reverses {@link #compressFramePayload}; rejects trailing bytes.
     *
     * @param payload the compressed payload
     * @param maxLength the maximum decompressed length accepted
     * @return the decompressed payload
     */
    public static byte[] decompressFramePayload(byte[] payload, int maxLength) {
        WireReader reader = new WireReader(payload, maxLength);
        long originalLength = reader.readVarUint32();
        long compressedLength = reader.readVarUint32();
        if (originalLength > maxLength) {
            throw new ScribeFormatException("Compressed frame declares an original length of "
                    + originalLength + " byte(s), which exceeds the maximum of " + maxLength
                    + " (MaxArrayLength).");
        }
        if (compressedLength > maxLength) {
            throw new ScribeFormatException("Compressed frame declares a compressed length of "
                    + compressedLength + " byte(s), which exceeds the maximum of " + maxLength
                    + " (MaxArrayLength).");
        }
        if (originalLength == 0 && compressedLength == 0) {
            if (!reader.atEnd()) {
                throw new ScribeFormatException("Compressed frame has trailing bytes after the LZ4 block.");
            }
            return new byte[0];
        }
        byte[] compressed = reader.readBytes((int) compressedLength);
        if (!reader.atEnd()) {
            throw new ScribeFormatException("Compressed frame has trailing bytes after the LZ4 block.");
        }
        return Lz4.decodeLz4Block(compressed, (int) originalLength, maxLength);
    }

    private static void checkFramePayloadLength(long length, ScribeFramingOptions options) {
        long max = options.lengthPrefix.maxPayload();
        if (length > max) {
            throw new ScribeFormatException("Frame payload is " + length
                    + " bytes, which exceeds the maximum of " + max
                    + " bytes for a " + options.lengthPrefix.wireName()
                    + " length prefix. Use a wider lengthPrefix (ScribeFramingOptions).");
        }
    }

    /** Wraps {@code payload} as one frame (prefix + possibly-compressed payload).
     *
     * @param payload the payload bytes to frame
     * @param options framing options
     * @return the framed message bytes
     */
    public static byte[] writeMessageFrame(byte[] payload, ScribeFramingOptions options) {
        byte[] framedPayload = options.compression == ScribeFrameCompression.Lz4
                ? compressFramePayload(payload, ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH)
                : payload;
        checkFramePayloadLength(framedPayload.length, options);
        WireWriter writer = new WireWriter();
        switch (options.lengthPrefix) {
            case U8:
                writer.writeU8(framedPayload.length);
                break;
            case U16:
                writer.writeU16(framedPayload.length, options.endian);
                break;
            case U32:
            default:
                writer.writeU32(framedPayload.length, options.endian);
                break;
        }
        writer.writeBytes(framedPayload);
        return writer.toBytes();
    }

    /** Wraps {@code payload} as one frame with default framing.
     *
     * @param payload the payload bytes to frame
     * @return the framed message bytes
     */
    public static byte[] writeMessageFrame(byte[] payload) {
        return writeMessageFrame(payload, ScribeFramingOptions.defaults());
    }

    /** Serializes a model row and wraps it as one frame.
     *
     * @param model the model definition
     * @param row the model row to write
     * @param options framing options
     * @return the framed message bytes
     */
    public static byte[] writeMessage(ModelDef model, Map<String, Object> row, ScribeFramingOptions options) {
        return writeMessageFrame(ScribeModel.serialize(model, row), options);
    }

    /** Reads one frame at {@code offset} (decompressing when configured).
     *
     * @param bytes the framed bytes to read from
     * @param offset the offset to start reading at
     * @param options framing options
     * @return the frame payload and the offset just past it
     */
    public static ReadResult readMessageFrame(byte[] bytes, int offset, ScribeFramingOptions options) {
        int header = options.lengthPrefix.headerSize();
        if (offset + header > bytes.length) {
            throw new ScribeTruncatedInputException("Cannot read " + header + " bytes at position "
                    + offset + " (got " + Math.max(0, bytes.length - offset) + ").");
        }
        long declared;
        switch (options.lengthPrefix) {
            case U8:
                declared = bytes[offset] & 0xffL;
                break;
            case U16:
                if (options.endian == Endian.Little) {
                    declared = (bytes[offset] & 0xffL) | ((bytes[offset + 1] & 0xffL) << 8);
                } else {
                    declared = ((bytes[offset] & 0xffL) << 8) | (bytes[offset + 1] & 0xffL);
                }
                break;
            case U32:
            default:
                if (options.endian == Endian.Little) {
                    declared = (bytes[offset] & 0xffL)
                            | ((bytes[offset + 1] & 0xffL) << 8)
                            | ((bytes[offset + 2] & 0xffL) << 16)
                            | ((bytes[offset + 3] & 0xffL) << 24);
                } else {
                    declared = ((bytes[offset] & 0xffL) << 24)
                            | ((bytes[offset + 1] & 0xffL) << 16)
                            | ((bytes[offset + 2] & 0xffL) << 8)
                            | (bytes[offset + 3] & 0xffL);
                }
                break;
        }
        if (declared > options.maxPayload) {
            throw new ScribeFormatException("Frame payload is " + declared
                    + " bytes, which exceeds the maximum of " + options.maxPayload + " (MaxArrayLength).");
        }
        int start = offset + header;
        long endLong = (long) start + declared;
        if (endLong > bytes.length) {
            throw new ScribeTruncatedInputException("Cannot read " + declared + " bytes at position "
                    + start + " (got " + (bytes.length - start) + ").");
        }
        int end = (int) endLong;
        byte[] raw = Arrays.copyOfRange(bytes, start, end);
        byte[] payload = options.compression == ScribeFrameCompression.Lz4
                ? decompressFramePayload(raw, ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH)
                : raw;
        return new ReadResult(payload, end);
    }

    /** Deserializes the first frame in {@code bytes} under {@code model}.
     *
     * @param model the model definition to read
     * @param bytes the framed bytes to read from
     * @param options framing options
     * @return the decoded model row
     */
    public static Map<String, Object> readMessage(ModelDef model, byte[] bytes, ScribeFramingOptions options) {
        ReadResult result = readMessageFrame(bytes, 0, options);
        return ScribeModel.deserialize(model, result.payload);
    }

    /** Scans a buffer of concatenated frames without throwing on a truncated
 *
 * @param bytes the framed bytes to scan
 * @param options framing options
 * @return one info entry per frame, in order
     *  final frame (it is reported with {@code complete = false}). */
    public static List<ScribeFrameInfo> scanFrames(byte[] bytes, ScribeFramingOptions options) {
        List<ScribeFrameInfo> frames = new ArrayList<ScribeFrameInfo>();
        int offset = 0;
        int header = options.lengthPrefix.headerSize();
        int index = 0;
        while (true) {
            if (offset >= bytes.length) {
                break;
            }
            if (offset + header > bytes.length) {
                frames.add(new ScribeFrameInfo(index, offset, 0, offset, bytes.length - offset, false));
                break;
            }
            long declaredLong;
            switch (options.lengthPrefix) {
                case U8:
                    declaredLong = bytes[offset] & 0xffL;
                    break;
                case U16:
                    if (options.endian == Endian.Little) {
                        declaredLong = (bytes[offset] & 0xffL) | ((bytes[offset + 1] & 0xffL) << 8);
                    } else {
                        declaredLong = ((bytes[offset] & 0xffL) << 8) | (bytes[offset + 1] & 0xffL);
                    }
                    break;
                case U32:
                default:
                    if (options.endian == Endian.Little) {
                        declaredLong = (bytes[offset] & 0xffL)
                                | ((bytes[offset + 1] & 0xffL) << 8)
                                | ((bytes[offset + 2] & 0xffL) << 16)
                                | ((bytes[offset + 3] & 0xffL) << 24);
                    } else {
                        declaredLong = ((bytes[offset] & 0xffL) << 24)
                                | ((bytes[offset + 1] & 0xffL) << 16)
                                | ((bytes[offset + 2] & 0xffL) << 8)
                                | (bytes[offset + 3] & 0xffL);
                    }
                    break;
            }
            int declared = declaredLong > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) declaredLong;
            int payloadOffset = offset + header;
            boolean complete = (long) payloadOffset + declaredLong <= bytes.length;
            frames.add(new ScribeFrameInfo(index, offset, declared, payloadOffset, header + declared, complete));
            if (!complete) {
                break;
            }
            offset = payloadOffset + declared;
            index++;
        }
        return frames;
    }

    // ---------------------------------------------------------------------------
    // Tagged envelopes (WIRE-SPEC section 14): strictly increasing u32 tag,
    // u32 length (both little-endian), payload. Tag 0 is reserved.
    // ---------------------------------------------------------------------------

    private static byte[] taggedWriter(List<ScribeTaggedField> fields, List<Integer> reserved, boolean sort, String what) {
        List<ScribeTaggedField> ordered = new ArrayList<ScribeTaggedField>(fields);
        if (sort) {
            ordered.sort(new Comparator<ScribeTaggedField>() {
                @Override
                /**
                 * Compares tagged fields by tag.
                 *
                 * @param a the first tagged field
                 * @param b the second tagged field
                 * @return a negative, zero, or positive value as a's tag is less than, equal to, or greater than b's
                 */
                public int compare(ScribeTaggedField a, ScribeTaggedField b) {
                    return Integer.compare(a.tag, b.tag);
                }
            });
        }
        WireWriter writer = new WireWriter();
        Integer prev = null;
        for (ScribeTaggedField field : ordered) {
            int tag = field.tag;
            if (tag == 0) {
                throw new ScribeFormatException(
                        "Tagged " + what + " uses reserved tag 0; tags are 1-based.");
            }
            if (reserved != null && reserved.contains(Integer.valueOf(tag))) {
                throw new ScribeFormatException("Tagged " + what + " uses reserved tag " + tag + ".");
            }
            if (prev != null && tag <= prev.intValue()) {
                throw new ScribeFormatException("Tagged fields must be strictly increasing by tag (got "
                        + prev + " then " + tag + ").");
            }
            writer.writeU32(tag, Endian.Little);
            writer.writeU32(field.payload.length, Endian.Little);
            writer.writeBytes(field.payload);
            prev = Integer.valueOf(tag);
        }
        return writer.toBytes();
    }

    /** Writes a tagged envelope from fields (sorted ascending;
 *
 * @param fields the tagged fields to write
 * @return the encoded tagged-field bytes
     *  duplicate/non-increasing tags throw). Tag 0 is reserved. */
    public static byte[] writeTagged(List<ScribeTaggedField> fields) {
        return taggedWriter(fields, null, true, "envelope");
    }

    /** Writes a tagged envelope with reserved-tag enforcement (sorted).
     *
     * @param fields the tagged fields to write
     * @param options codec options
     * @return the encoded tagged-field bytes
     */
    public static byte[] writeTaggedWithOptions(List<ScribeTaggedField> fields, TaggedOptions options) {
        return taggedWriter(fields, options.reservedTags, true, "envelope");
    }

    /** Reads all fields of a tagged envelope in wire order, validating strictly
 *
 * @param bytes the tagged-field bytes to read
 * @param options codec options
 * @return the decoded tagged fields, in wire order
     *  increasing tags, reserved tag 0, and the length cap. */
    public static List<ScribeTaggedField> readAllFields(byte[] bytes, TaggedOptions options) {
        int cap = options.maxMessageLength == 0
                ? ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH
                : options.maxMessageLength;
        if (bytes.length > cap) {
            throw new ScribeFormatException("Tagged envelope of " + bytes.length
                    + " byte(s) exceeds the maximum message length " + cap + ".");
        }
        WireReader reader = new WireReader(bytes, cap);
        List<ScribeTaggedField> fields = new ArrayList<ScribeTaggedField>();
        Integer prev = null;
        while (!reader.atEnd()) {
            int tag = (int) reader.readU32(Endian.Little);
            long len = reader.readU32(Endian.Little);
            if (tag == 0) {
                throw new ScribeFormatException("Tagged envelope uses reserved tag 0; tags are 1-based.");
            }
            if (options.reservedTags.contains(Integer.valueOf(tag))) {
                throw new ScribeFormatException("Tagged envelope uses reserved tag " + tag + ".");
            }
            if (prev != null && tag <= prev.intValue()) {
                throw new ScribeFormatException("Tagged fields must be strictly increasing by tag (got "
                        + prev + " then " + tag + ").");
            }
            byte[] payload = reader.readBytes((int) len);
            fields.add(new ScribeTaggedField(tag, payload));
            prev = Integer.valueOf(tag);
        }
        return fields;
    }

    /** Writes preserved fields back (unknown-field preservation round-trip).
 *
 * @param fields the tagged fields to write
 * @param options codec options
 * @return the encoded tagged-field bytes
     *  Fields are written in the order given and must be strictly increasing. */
    public static byte[] writeAllFields(List<ScribeTaggedField> fields, TaggedOptions options) {
        return taggedWriter(fields, options.reservedTags, false, "envelope");
    }

    /** Scans a tagged envelope without throwing; truncated/out-of-order fields
 *
 * @param bytes the tagged-field bytes to scan
 * @return one info entry per field, in wire order
     *  are flagged {@code complete = false}. */
    public static List<ScribeTaggedFieldInfo> scanTaggedFields(byte[] bytes) {
        List<ScribeTaggedFieldInfo> fields = new ArrayList<ScribeTaggedFieldInfo>();
        int offset = 0;
        Integer prev = null;
        while (offset + 8 <= bytes.length) {
            int tag = (bytes[offset] & 0xff)
                    | ((bytes[offset + 1] & 0xff) << 8)
                    | ((bytes[offset + 2] & 0xff) << 16)
                    | ((bytes[offset + 3] & 0xff) << 24);
            int len = (bytes[offset + 4] & 0xff)
                    | ((bytes[offset + 5] & 0xff) << 8)
                    | ((bytes[offset + 6] & 0xff) << 16)
                    | ((bytes[offset + 7] & 0xff) << 24);
            int payloadOffset = offset + 8;
            boolean inOrder = prev == null || tag > prev.intValue();
            boolean complete = inOrder && tag != 0 && (long) payloadOffset + (len & 0xffffffffL) <= bytes.length;
            fields.add(new ScribeTaggedFieldInfo(tag, offset, len, payloadOffset, complete));
            if (!complete) {
                break;
            }
            prev = Integer.valueOf(tag);
            offset = payloadOffset + len;
        }
        if (offset < bytes.length
                && (fields.isEmpty() || fields.get(fields.size() - 1).complete)) {
            fields.add(new ScribeTaggedFieldInfo(0, offset, 0, offset, false));
        }
        return fields;
    }
}
