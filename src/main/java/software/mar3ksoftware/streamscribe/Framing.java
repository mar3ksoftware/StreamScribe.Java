package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Message framing and tagged envelopes (WIRE-SPEC section 14): by default
 *  4-byte little-endian length-prefixed frames (configurable to 1- or 2-byte
 *  prefixes, byte order, and per-frame LZ4 compression via
 *  {@link FramingOptions}), plus strictly-increasing tag+length+payload
 *  envelopes for independently versioned fields.
 *
 *  <p>The Java API is buffer-oriented: frames are {@code [length][payload]}
 *  byte strings ({@link #writeFrame}), read back from a byte array at an
 *  offset ({@link #readFrame}) or scanned ({@link #scanFrames}). Model
 *  convenience helpers ({@link #writeMessage}/{@link #readMessage}) mirror
 *  the other ports' frame APIs.</p> */
public final class Framing {
    private Framing() {
    }

    /** The payload and next offset returned by {@link #readFrame}. */
    public static final class ReadResult {
        /** The (decompressed) frame payload. */
        public final byte[] payload;
        /** Offset just past this frame (where the next frame starts). */
        public final int nextOffset;

        /** Creates a read result. */
        public ReadResult(byte[] payload, int nextOffset) {
            this.payload = payload;
            this.nextOffset = nextOffset;
        }
    }

    /** Wraps a frame payload for LZ4 compression framing. */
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

    /** Reverses {@link #compressFramePayload}; rejects trailing bytes. */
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

    private static void checkFramePayloadLength(long length, FramingOptions options) {
        long max = options.lengthPrefix.maxPayload();
        if (length > max) {
            throw new ScribeFormatException("Frame payload is " + length
                    + " bytes, which exceeds the maximum of " + max
                    + " bytes for a " + options.lengthPrefix.wireName()
                    + " length prefix. Use a wider lengthPrefix (FramingOptions).");
        }
    }

    /** Wraps {@code payload} as one frame (prefix + possibly-compressed payload). */
    public static byte[] writeFrame(byte[] payload, FramingOptions options) {
        byte[] framedPayload = options.compression == FrameCompression.Lz4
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

    /** Wraps {@code payload} as one frame with default framing. */
    public static byte[] writeFrame(byte[] payload) {
        return writeFrame(payload, FramingOptions.defaults());
    }

    /** Serializes a model row and wraps it as one frame. */
    public static byte[] writeMessage(ModelDef model, Map<String, Object> row, FramingOptions options) {
        return writeFrame(ScribeModel.serialize(model, row), options);
    }

    /** Reads one frame at {@code offset} (decompressing when configured). */
    public static ReadResult readFrame(byte[] bytes, int offset, FramingOptions options) {
        int header = options.lengthPrefix.headerSize();
        if (offset + header > bytes.length) {
            throw new ScribeTruncatedException("Cannot read " + header + " bytes at position "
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
            throw new ScribeTruncatedException("Cannot read " + declared + " bytes at position "
                    + start + " (got " + (bytes.length - start) + ").");
        }
        int end = (int) endLong;
        byte[] raw = Arrays.copyOfRange(bytes, start, end);
        byte[] payload = options.compression == FrameCompression.Lz4
                ? decompressFramePayload(raw, ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH)
                : raw;
        return new ReadResult(payload, end);
    }

    /** Deserializes the first frame in {@code bytes} under {@code model}. */
    public static Map<String, Object> readMessage(ModelDef model, byte[] bytes, FramingOptions options) {
        ReadResult result = readFrame(bytes, 0, options);
        return ScribeModel.deserialize(model, result.payload);
    }

    /** Scans a buffer of concatenated frames without throwing on a truncated
     *  final frame (it is reported with {@code complete = false}). */
    public static List<FrameInfo> scanFrames(byte[] bytes, FramingOptions options) {
        List<FrameInfo> frames = new ArrayList<FrameInfo>();
        int offset = 0;
        int header = options.lengthPrefix.headerSize();
        int index = 0;
        while (true) {
            if (offset >= bytes.length) {
                break;
            }
            if (offset + header > bytes.length) {
                frames.add(new FrameInfo(index, offset, 0, offset, bytes.length - offset, false));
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
            frames.add(new FrameInfo(index, offset, declared, payloadOffset, header + declared, complete));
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

    private static byte[] taggedWriter(List<TaggedField> fields, List<Integer> reserved, boolean sort, String what) {
        List<TaggedField> ordered = new ArrayList<TaggedField>(fields);
        if (sort) {
            ordered.sort(new Comparator<TaggedField>() {
                @Override
                public int compare(TaggedField a, TaggedField b) {
                    return Integer.compare(a.tag, b.tag);
                }
            });
        }
        WireWriter writer = new WireWriter();
        Integer prev = null;
        for (TaggedField field : ordered) {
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
     *  duplicate/non-increasing tags throw). Tag 0 is reserved. */
    public static byte[] writeTagged(List<TaggedField> fields) {
        return taggedWriter(fields, null, true, "envelope");
    }

    /** Writes a tagged envelope with reserved-tag enforcement (sorted). */
    public static byte[] writeTaggedWithOptions(List<TaggedField> fields, TaggedOptions options) {
        return taggedWriter(fields, options.reservedTags, true, "envelope");
    }

    /** Reads all fields of a tagged envelope in wire order, validating strictly
     *  increasing tags, reserved tag 0, and the length cap. */
    public static List<TaggedField> readAllFields(byte[] bytes, TaggedOptions options) {
        int cap = options.maxMessageLength == 0
                ? ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH
                : options.maxMessageLength;
        if (bytes.length > cap) {
            throw new ScribeFormatException("Tagged envelope of " + bytes.length
                    + " byte(s) exceeds the maximum message length " + cap + ".");
        }
        WireReader reader = new WireReader(bytes, cap);
        List<TaggedField> fields = new ArrayList<TaggedField>();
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
            fields.add(new TaggedField(tag, payload));
            prev = Integer.valueOf(tag);
        }
        return fields;
    }

    /** Writes preserved fields back (unknown-field preservation round-trip).
     *  Fields are written in the order given and must be strictly increasing. */
    public static byte[] writeAllFields(List<TaggedField> fields, TaggedOptions options) {
        return taggedWriter(fields, options.reservedTags, false, "envelope");
    }

    /** Scans a tagged envelope without throwing; truncated/out-of-order fields
     *  are flagged {@code complete = false}. */
    public static List<TaggedFieldInfo> scanTaggedFields(byte[] bytes) {
        List<TaggedFieldInfo> fields = new ArrayList<TaggedFieldInfo>();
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
            fields.add(new TaggedFieldInfo(tag, offset, len, payloadOffset, complete));
            if (!complete) {
                break;
            }
            prev = Integer.valueOf(tag);
            offset = payloadOffset + len;
        }
        if (offset < bytes.length
                && (fields.isEmpty() || fields.get(fields.size() - 1).complete)) {
            fields.add(new TaggedFieldInfo(0, offset, 0, offset, false));
        }
        return fields;
    }
}
