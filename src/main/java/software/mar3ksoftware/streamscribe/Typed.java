package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Typed-value codec: strings/blobs framing, collections, nested models,
 *  unions and custom converters (WIRE-SPEC sections 4-5, 7, 9, 11). Nested
 *  model traversal delegates to {@link ScribeModel}. */
public final class Typed {
    private Typed() {
    }

    /** Defaults a member inherits when it does not specify its own: byte order
     *  and string/bytes/collection length prefix. */
    public static final class Env {
        /** Effective byte order. */
        public final Endian endian;
        /** Effective length prefix. */
        public final ScribeLengthPrefix prefix;

        /** Creates an environment.
         *
         * @param endian the byte order inherited by members
         * @param prefix the length prefix inherited by members
         */
        public Env(Endian endian, ScribeLengthPrefix prefix) {
            this.endian = endian;
            this.prefix = prefix;
        }
    }

    private static ScribeConverter resolveConverter(TypeOptions t, FieldDef field) {
        if (t.converter != null) {
            return t.converter;
        }
        if (field != null && field.type.converterName != null) {
            return ScribeConverters.resolveNamed(field.type.converterName, typeNameOf(t), field.name);
        }
        return null;
    }

    /** The schema type name of a field type (for named-converter type pinning).
     *
     * @param t the type options to name
     * @return the schema type name for t
     */
    public static String typeNameOf(TypeOptions t) {
        switch (t.kind) {
            case Scalar:
                return t.scalar.wireName();
            case Str:
                return "string";
            case Bytes:
                return "bytes";
            case Enum:
                return "enum";
            case Model:
                return "model";
            case Union:
                return "union";
            case Array:
                return "array";
            case Custom:
            default:
                return "custom";
        }
    }

    private static Long ownerCount(Map<String, Object> owner, String source) {
        if (owner == null) {
            return null;
        }
        return Primitives.valueToLong(owner.get(source));
    }

    private static String labelOf(FieldDef field) {
        return field != null ? "member '" + field.name + "'" : "element";
    }

    /** Writes one typed value according to its type options.
     *
     * @param writer the writer to write to
     * @param t the member type options
     * @param value the member value to write
     * @param env the inherited byte order/prefix environment
     * @param ctx the codec context
     * @param owner the owning row (for countFrom), or null
     * @param field the member definition, or null for array elements
     */
    public static void writeTyped(WireWriter writer, TypeOptions t, Object value, Env env,
                                  CodecContext ctx, Map<String, Object> owner, FieldDef field) {
        Endian endian = t.endian != null ? t.endian : env.endian;
        String label = labelOf(field);

        ScribeConverter converter = resolveConverter(t, field);
        if (converter != null) {
            converter.write(writer, value, new ConverterContext(endian, ctx.options));
            return;
        }

        switch (t.kind) {
            case Str: {
                String s;
                if (value == null) {
                    s = "";
                } else if (value instanceof String) {
                    s = (String) value;
                } else {
                    s = String.valueOf(value);
                }
                ScribeTextEncoding encoding = t.textEncoding != null ? t.textEncoding : ScribeTextEncoding.Utf8;
                byte[] payload = TextCodec.encodeString(s, encoding, endian);
                writeFramed(writer, payload, t, env, endian, owner, field, label);
                return;
            }
            case Bytes: {
                byte[] payload;
                if (value == null) {
                    payload = new byte[0];
                } else if (value instanceof byte[]) {
                    payload = (byte[]) value;
                } else {
                    throw new ScribeFormatException(label + " expects a Bytes value");
                }
                writeFramed(writer, payload, t, env, endian, owner, field, label);
                return;
            }
            case Array: {
                List<Object> items;
                if (value == null) {
                    items = new ArrayList<Object>();
                } else if (value instanceof List) {
                    items = new ArrayList<Object>((List<?>) value);
                } else if (value instanceof Object[]) {
                    items = Arrays.asList((Object[]) value);
                } else {
                    throw new ScribeFormatException(label + " expects a List value");
                }
                ScribeLengthPrefix effectivePrefix = t.lengthPrefix != null ? t.lengthPrefix : env.prefix;
                if (field != null) {
                    if (field.type.fixedLength != null) {
                        int fixed = field.type.fixedLength.intValue();
                        if (items.size() != fixed) {
                            throw new ScribeFormatException(label + " expects exactly " + fixed
                                    + " elements but has " + items.size() + ".");
                        }
                    } else if (field.countFrom != null) {
                        Long expected = ownerCount(owner, field.countFrom);
                        long exp = expected == null ? 0 : expected.longValue();
                        if (exp < 0 || exp != items.size()) {
                            throw new ScribeFormatException(label + " CountFrom '" + field.countFrom
                                    + "' is " + exp + " but the array has " + items.size() + " element(s).");
                        }
                    } else {
                        writer.writeLengthPrefix(items.size(), effectivePrefix, endian);
                    }
                } else {
                    writer.writeLengthPrefix(items.size(), effectivePrefix, endian);
                }
                Env elemEnv = new Env(endian, effectivePrefix);
                for (Object item : items) {
                    writeTyped(writer, t.element, item, elemEnv, ctx, null, null);
                }
                return;
            }
            case Model: {
                if (!(value instanceof Map)) {
                    throw new ScribeFormatException(label + " expects a nested model value");
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> rowValue = (Map<String, Object>) value;
                ScribeModel.writeModel(writer, t.modelDef, rowValue, ctx.deeper());
                return;
            }
            case Union: {
                if (!(value instanceof UnionValue)) {
                    throw new ScribeFormatException(label + " expects a union value");
                }
                UnionValue uv = (UnionValue) value;
                ModelDef caseModel = t.unionDef.caseModel(uv.tag);
                if (caseModel == null) {
                    throw new ScribeFormatException(label + ": unknown union tag " + uv.tag
                            + " for union '" + t.unionDef.name + "'.");
                }
                writer.writeVarUint32(uv.tag);
                ScribeModel.writeModel(writer, caseModel, uv.row, ctx.deeper());
                return;
            }
            case Custom:
                throw new ScribeFormatException(label + ": type 'custom' needs a converter");
            case Scalar:
                Primitives.writeScalar(writer, t.scalar, t.format, endian, value);
                return;
            case Enum:
                Primitives.writeEnum(writer, t.enumDef.underlying, t.format, endian, value);
                return;
            default:
                throw new ScribeFormatException(label + ": unsupported type kind");
        }
    }

    private static void writeFramed(WireWriter writer, byte[] payload, TypeOptions t, Env env,
                                    Endian endian, Map<String, Object> owner, FieldDef field, String label) {
        if (field != null) {
            if (field.type.fixedLength != null) {
                int fixed = field.type.fixedLength.intValue();
                int n = Math.min(payload.length, fixed);
                writer.writeBytes(Arrays.copyOf(payload, n));
                for (int i = n; i < fixed; i++) {
                    writer.writeU8(0);
                }
                return;
            }
            if (field.countFrom != null) {
                Long expected = ownerCount(owner, field.countFrom);
                long exp = expected == null ? 0 : expected.longValue();
                if (exp < 0 || exp != payload.length) {
                    throw new ScribeFormatException(label + " CountFrom '" + field.countFrom
                            + "' is " + exp + " but the payload has " + payload.length + " byte(s).");
                }
                writer.writeBytes(payload);
                return;
            }
        }
        ScribeLengthPrefix prefix = t.lengthPrefix != null ? t.lengthPrefix : env.prefix;
        writer.writeLengthPrefix(payload.length, prefix, endian);
        writer.writeBytes(payload);
    }

    /** Reads one typed value written by {@link #writeTyped}.
     *
     * @param reader the reader to read from
     * @param t the member type options
     * @param env the inherited byte order/prefix environment
     * @param ctx the codec context
     * @param owner the owning row read so far (for countFrom), or null
     * @param field the member definition, or null for array elements
     * @return the decoded value in canonical Java form
     */
    public static Object readTyped(WireReader reader, TypeOptions t, Env env,
                                   CodecContext ctx, Map<String, Object> owner, FieldDef field) {
        Endian endian = t.endian != null ? t.endian : env.endian;
        String label = labelOf(field);

        ScribeConverter converter = resolveConverter(t, field);
        if (converter != null) {
            return converter.read(reader, new ConverterContext(endian, ctx.options));
        }

        switch (t.kind) {
            case Str: {
                ScribeTextEncoding encoding = t.textEncoding != null ? t.textEncoding : ScribeTextEncoding.Utf8;
                if (field != null && field.type.fixedLength != null) {
                    byte[] payload = reader.readBytes(field.type.fixedLength.intValue());
                    return decodeFixedText(payload, encoding);
                }
                long count = readCount(reader, t, env, endian, owner, field, label);
                byte[] payload = reader.readBytes((int) count);
                return TextCodec.decodeString(payload, encoding, endian);
            }
            case Bytes: {
                if (field != null && field.type.fixedLength != null) {
                    return reader.readBytes(field.type.fixedLength.intValue());
                }
                long count = readCount(reader, t, env, endian, owner, field, label);
                return reader.readBytes((int) count);
            }
            case Array: {
                ScribeLengthPrefix effectivePrefix = t.lengthPrefix != null ? t.lengthPrefix : env.prefix;
                long count;
                if (field != null && field.type.fixedLength != null) {
                    count = field.type.fixedLength.longValue();
                } else if (field != null && field.countFrom != null) {
                    Long c = ownerCount(owner, field.countFrom);
                    if (c == null || c.longValue() < 0) {
                        throw new ScribeFormatException(label + " CountFrom '" + field.countFrom
                                + "' is not a valid count (" + optionDebug(c) + ").");
                    }
                    count = c.longValue();
                } else {
                    count = reader.readLengthPrefix(effectivePrefix, endian);
                }
                Env elemEnv = new Env(endian, effectivePrefix);
                List<Object> out = new ArrayList<Object>();
                for (long i = 0; i < count; i++) {
                    out.add(readTyped(reader, t.element, elemEnv, ctx, null, null));
                }
                return out;
            }
            case Model:
                return ScribeModel.readModel(reader, t.modelDef, ctx.deeper());
            case Union: {
                long tagValue = reader.readVarUint32();
                int tag = (int) tagValue;
                ModelDef caseModel = t.unionDef.caseModel(tag);
                if (caseModel == null) {
                    throw new ScribeFormatException("Unknown union tag " + tag
                            + " for union '" + t.unionDef.name + "'.");
                }
                Map<String, Object> caseRow = ScribeModel.readModel(reader, caseModel, ctx.deeper());
                return new UnionValue(tag, caseRow);
            }
            case Custom:
                throw new ScribeFormatException(label + ": type 'custom' needs a converter");
            case Scalar:
                return Primitives.readScalar(reader, t.scalar, t.format, endian);
            case Enum:
                return Primitives.readEnum(reader, t.enumDef.underlying, t.format, endian);
            default:
                throw new ScribeFormatException(label + ": unsupported type kind");
        }
    }

    private static String optionDebug(Long v) {
        return v == null ? "None" : "Some(" + v + ")";
    }

    private static long readCount(WireReader reader, TypeOptions t, Env env, Endian endian,
                                  Map<String, Object> owner, FieldDef field, String label) {
        if (field != null && field.countFrom != null) {
            Long c = ownerCount(owner, field.countFrom);
            if (c == null || c.longValue() < 0 || c.longValue() > Integer.MAX_VALUE) {
                throw new ScribeFormatException(label + " CountFrom '" + field.countFrom
                        + "' is not a valid count (" + optionDebug(c) + ").");
            }
            return c.longValue();
        }
        ScribeLengthPrefix prefix = t.lengthPrefix != null ? t.lengthPrefix : env.prefix;
        if (prefix == ScribeLengthPrefix.None) {
            throw new ScribeFormatException(label
                    + " uses ScribeLengthPrefix.None without FixedLength/CountFrom; its length cannot be framed.");
        }
        return reader.readLengthPrefix(prefix, endian);
    }

    /** Fixed-length string decode: cut at the first NUL byte/code-unit
     *  (mirrors the .NET backend; zero padding is not part of the string).
     *  With no NUL present the whole payload is the string (the .NET-correct
     *
     * @param bytes the fixed-length bytes to decode
     * @param encoding the text encoding
     * @return the decoded string
     *  behavior; TypeScript/Go have a historical quirk returning "" there). */
    public static String decodeFixedText(byte[] bytes, ScribeTextEncoding encoding) {
        if (encoding == ScribeTextEncoding.Utf16Le || encoding == ScribeTextEncoding.Utf16Be) {
            Endian endian = encoding == ScribeTextEncoding.Utf16Le ? Endian.Little : Endian.Big;
            int end = bytes.length & ~1;
            int i = 0;
            while (i + 1 < bytes.length) {
                if (bytes[i] == 0 && bytes[i + 1] == 0) {
                    end = i;
                    break;
                }
                i += 2;
            }
            if (end == 0) {
                return "";
            }
            try {
                return TextCodec.decodeString(Arrays.copyOf(bytes, end), encoding, endian);
            } catch (RuntimeException e) {
                return "";
            }
        }
        int cut = bytes.length;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == 0) {
                cut = i;
                break;
            }
        }
        try {
            return TextCodec.decodeString(Arrays.copyOf(bytes, cut), encoding, Endian.Little);
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Builds an insertion-ordered row from alternating name/value pairs.
     *
     * @param pairs alternating keys and values
     * @return a LinkedHashMap row with the given entries
     */
    public static Map<String, Object> row(Object... pairs) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            row.put((String) pairs[i], pairs[i + 1]);
        }
        return row;
    }
}
