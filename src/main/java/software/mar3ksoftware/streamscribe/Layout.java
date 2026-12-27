package software.mar3ksoftware.streamscribe;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Wire-layout introspection (mirrors .NET {@code ScribeDebug.DumpLayout} /
 *  {@code LayoutHash} and {@code ScribeProtocol}): a human-readable layout
 *  dump and a stable FNV-1a fingerprint of everything that affects the wire
 *  bytes. Hash parity with .NET holds when model/enum names are the .NET
 *  full type names and scalar members use the CLR type names below. */
public final class Layout {
    private Layout() {
    }

    private static final String OBJECT_NAME = "System.Object";

    // ScribeMemberKind ordinals.
    private static final int KIND_PRIMITIVE = 0;
    private static final int KIND_STRING = 1;
    private static final int KIND_BYTES = 2;
    private static final int KIND_ARRAY = 3;
    private static final int KIND_LIST = 4;
    private static final int KIND_NESTED = 5;

    private static String clrScalar(ScalarType s) {
        switch (s) {
            case Bool: return "System.Boolean";
            case Byte: return "System.Byte";
            case SByte: return "System.SByte";
            case Int16: return "System.Int16";
            case UInt16: return "System.UInt16";
            case Char: return "System.Char";
            case Int32: return "System.Int32";
            case UInt32: return "System.UInt32";
            case Int64: return "System.Int64";
            case UInt64: return "System.UInt64";
            case Float16: return "System.Half";
            case Float32: return "System.Single";
            case Float64: return "System.Double";
            case Guid: return "System.Guid";
            case DateTime: return "System.DateTime";
            case TimeSpan: return "System.TimeSpan";
            case DateTimeOffset: return "System.DateTimeOffset";
            case Decimal: return "System.Decimal";
            default: return "System.Object";
        }
    }

    private static int formatInt(IntFormat format) {
        switch (format) {
            case Default: return 0;
            case UInt24: return 1;
            case Int24: return 2;
            case UInt48: return 3;
            case Int48: return 4;
            case VarUInt32: return 5;
            case VarInt32: return 6;
            case SevenBit: return 7;
            default: return 0;
        }
    }

    private static String formatName(IntFormat format) {
        switch (format) {
            case Default: return "Default";
            case UInt24: return "UInt24";
            case Int24: return "Int24";
            case UInt48: return "UInt48";
            case Int48: return "Int48";
            case VarUInt32: return "VarUInt32";
            case VarInt32: return "VarInt32";
            case SevenBit: return "SevenBit";
            default: return "Default";
        }
    }

    private static int prefixInt(ScribeLengthPrefix prefix) {
        switch (prefix) {
            case None: return 1;
            case U8: return 2;
            case U16: return 3;
            case U32: return 4;
            case VarUInt32: return 5;
            default: return 5;
        }
    }

    private static String prefixName(int prefixInt) {
        switch (prefixInt) {
            case 1: return "None";
            case 2: return "U8";
            case 3: return "U16";
            case 4: return "U32";
            default: return "VarUInt32";
        }
    }

    private static int encodingInt(ScribeTextEncoding encoding) {
        switch (encoding) {
            case Utf8: return 0;
            case Ascii: return 1;
            case Latin1: return 2;
            // The TS/.NET plan collapses UTF-16LE/BE into one ordinal (3);
            // the member endianness distinguishes them in the hash.
            case Utf16Le:
            case Utf16Be:
                return 3;
            default: return 0;
        }
    }

    private static String encodingName(ScribeTextEncoding encoding) {
        switch (encoding) {
            case Utf8: return "Utf8";
            case Ascii: return "Ascii";
            case Latin1: return "Latin1";
            case Utf16Le: return "Utf16";
            case Utf16Be: return "Utf16BE";
            default: return "Utf8";
        }
    }

    private static String enumStableName(TypeOptions t) {
        if (t.kind == TypeKind.Enum) {
            if (t.enumDef != null && t.enumDef.name != null && !t.enumDef.name.isEmpty()) {
                return t.enumDef.name;
            }
            return clrScalar(t.enumDef.underlying);
        }
        return clrScalar(ScalarType.Int32);
    }

    /** Stable .NET-style type name of a field's element/member type.
     *
     * @param t the type options to name
     * @return the stable schema type name for t
     */
    public static String stableTypeName(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "System.String";
            case Bytes:
                return "System.Byte[]";
            case Array:
                return stableTypeName(t.element) + "[]";
            case Model:
                return t.modelDef.name;
            case Union:
                return t.unionDef.name;
            case Enum:
                return enumStableName(t);
            case Custom:
                return OBJECT_NAME;
            case Scalar:
            default:
                return clrScalar(t.scalar);
        }
    }

    /** A schema member with its type options resolved to layout primitives. */
    static final class ResolvedMember {
        int kind;
        String memberType;
        String codecType;
        boolean isEnum;
        Endian endian;
        IntFormat format;
        int prefixInt;
        int fixedLength;
        int bitOffset;
        int bitWidth;
        boolean isBitField;
        String countFrom;
        String when;
        boolean optional;
        int padAfter;
        ScribeTextEncoding textEncoding;
        String converterSegment;
        String inlineConverter;
        boolean hasConverter;
    }

    private static ResolvedMember resolveMember(FieldDef field, ModelDef model) {
        ResolvedMember m = new ResolvedMember();
        m.memberType = stableTypeName(field.type);
        m.isBitField = field.bitWidth != null;
        m.isEnum = field.type.kind == TypeKind.Enum;
        m.hasConverter = field.type.converter != null || field.type.converterName != null;
        if (m.isBitField) {
            m.kind = KIND_PRIMITIVE;
            m.codecType = field.type.kind == TypeKind.Enum
                    ? clrScalar(field.type.enumDef.underlying)
                    : m.memberType;
        } else if (m.hasConverter) {
            m.kind = KIND_PRIMITIVE;
            m.codecType = m.memberType;
        } else {
            switch (field.type.kind) {
                case Str:
                    m.kind = KIND_STRING;
                    m.codecType = OBJECT_NAME;
                    break;
                case Bytes:
                    m.kind = KIND_BYTES;
                    m.codecType = OBJECT_NAME;
                    break;
                case Array:
                    m.kind = field.type.collection == CollectionKind.List ? KIND_LIST : KIND_ARRAY;
                    m.codecType = OBJECT_NAME;
                    break;
                case Model:
                case Union:
                    m.kind = KIND_NESTED;
                    m.codecType = OBJECT_NAME;
                    break;
                case Enum:
                    m.kind = KIND_PRIMITIVE;
                    m.codecType = clrScalar(field.type.enumDef.underlying);
                    break;
                case Custom:
                    m.kind = KIND_PRIMITIVE;
                    m.codecType = OBJECT_NAME;
                    break;
                case Scalar:
                default:
                    m.kind = KIND_PRIMITIVE;
                    m.codecType = m.memberType;
                    break;
            }
        }

        m.fixedLength = field.type.fixedLength == null ? 0 : field.type.fixedLength.intValue();
        if (m.kind == KIND_STRING || m.kind == KIND_BYTES) {
            m.prefixInt = m.fixedLength > 0
                    ? prefixInt(ScribeLengthPrefix.None)
                    : prefixInt(TypeResolution.resolvePrefix(field.type, model));
        } else if (m.kind == KIND_ARRAY || m.kind == KIND_LIST) {
            m.prefixInt = prefixInt(TypeResolution.resolvePrefix(field.type, model));
        } else {
            m.prefixInt = prefixInt(ScribeLengthPrefix.VarUInt32);
        }

        if (field.type.converterName != null) {
            m.converterSegment = "named:" + field.type.converterName;
        } else if (field.type.converter != null) {
            m.converterSegment = field.type.converter.name();
        } else {
            m.converterSegment = "-";
        }

        m.endian = TypeResolution.resolveEndian(field.type, model);
        m.format = field.type.format;
        m.bitOffset = field.bitOffset == null ? 0 : field.bitOffset.intValue();
        m.bitWidth = field.bitWidth == null ? 0 : field.bitWidth.intValue();
        m.countFrom = field.countFrom;
        if (field.when != null) {
            try {
                m.when = WhenCondition.canonicalWhen(field, model);
            } catch (RuntimeException e) {
                m.when = "";
            }
        }
        m.optional = field.optional;
        m.padAfter = field.padAfter;
        m.textEncoding = field.type.textEncoding != null ? field.type.textEncoding : ScribeTextEncoding.Utf8;
        m.inlineConverter = field.type.converterName;
        m.hasConverter = field.type.converter != null;
        return m;
    }

    private static String fnv1a64(String text) {
        long hash = 0xcbf29ce484222325L; // FNV-1a 64 offset basis (14695981039346656037)
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xffL);
            hash *= 1099511628211L;
        }
        String hex = Long.toHexString(hash);
        StringBuilder sb = new StringBuilder(16);
        for (int i = hex.length(); i < 16; i++) {
            sb.append('0');
        }
        sb.append(hex);
        return sb.toString();
    }

    /** Stable 64-bit layout hash (16 lowercase hex chars) covering everything
     *  that affects wire bytes. Member names are excluded except
     *
     * @param target the layout target to hash
     * @return the layout hash hex string
     *  CountFrom/WhenCondition targets. */
    public static String layoutHash(LayoutTarget target) {
        StringBuilder out = new StringBuilder();
        out.append(target.name()).append(';');
        if (!target.isModel()) {
            out.append("union|");
            for (Map.Entry<Integer, ModelDef> e : target.union.cases.entrySet()) {
                out.append(e.getKey().intValue()).append(':').append(e.getValue().name).append(';');
            }
            return fnv1a64(out.toString());
        }
        ModelDef model = target.model;
        for (FieldDef field : ScribeModel.sortFields(model.fields)) {
            ResolvedMember m = resolveMember(field, model);
            String[] segments = new String[] {
                Integer.toString(field.order),
                Integer.toString(m.kind),
                m.memberType,
                m.codecType,
                m.isEnum ? "1" : "0",
                m.endian.isLittle() ? "0" : "1",
                Integer.toString(formatInt(m.format)),
                Integer.toString(m.prefixInt),
                Integer.toString(m.fixedLength),
                Integer.toString(m.bitOffset),
                Integer.toString(m.bitWidth),
                m.countFrom == null ? "-" : m.countFrom,
                m.when == null ? "-" : m.when,
                m.optional ? "1" : "0",
                Integer.toString(m.padAfter),
                Integer.toString(encodingInt(m.textEncoding)),
                m.converterSegment,
            };
            out.append(String.join("|", segments));
            out.append(';');
        }
        return fnv1a64(out.toString());
    }

    /** Alias matching the .NET {@code ScribeProtocol.Fingerprint} name.
     *
     * @param target the layout target to fingerprint
     * @return the layout fingerprint hex string
     */
    public static String fingerprint(LayoutTarget target) {
        return layoutHash(target);
    }

    /** Throws {@link ScribeHandshakeException} when the remote fingerprint
 *
 * @param target the local layout target
 * @param remoteFingerprint the remote layout fingerprint to compare with
     *  differs from the local definition's — the peer speaks another protocol version. */
    public static void ensureCompatible(LayoutTarget target, String remoteFingerprint) {
        String local = layoutHash(target);
        if (!local.equals(remoteFingerprint)) {
            throw new ScribeHandshakeException("Protocol mismatch for '" + target.name()
                    + "': local " + local + ", remote " + remoteFingerprint
                    + ". One peer runs a different model version; update both ends to the same protocol.");
        }
    }

    private static int bitStorageBits(List<FieldDef> fields, List<ResolvedMember> members, int order) {
        int highest = 0;
        for (int i = 0; i < fields.size(); i++) {
            ResolvedMember m = members.get(i);
            if (m.isBitField && fields.get(i).order == order) {
                highest = Math.max(highest, m.bitOffset + m.bitWidth);
            }
        }
        if (highest <= 8) {
            return 8;
        }
        if (highest <= 16) {
            return 16;
        }
        if (highest <= 32) {
            return 32;
        }
        return 64;
    }

    /** Human-readable resolved wire layout, mirroring {@code ScribeDebug.DumpLayout}.
     *
     * @param target the layout target to dump
     * @return the human-readable layout text
     */
    public static String dumpLayout(LayoutTarget target) {
        List<String> lines = new ArrayList<String>();
        if (!target.isModel()) {
            lines.add(target.union.name + " (0 members)");
            for (Map.Entry<Integer, ModelDef> e : target.union.cases.entrySet()) {
                lines.add("  [tag " + e.getKey().intValue() + "] " + e.getValue().name);
            }
        } else {
            ModelDef model = target.model;
            List<FieldDef> fields = ScribeModel.sortFields(model.fields);
            List<ResolvedMember> members = new ArrayList<ResolvedMember>();
            for (FieldDef f : fields) {
                members.add(resolveMember(f, model));
            }
            lines.add(model.name + " (" + members.size() + " members)");
            for (int i = 0; i < fields.size(); i++) {
                FieldDef field = fields.get(i);
                ResolvedMember m = members.get(i);
                String endianName = m.endian.isLittle() ? "Little" : "Big";
                StringBuilder details = new StringBuilder(m.memberType);
                if (m.isBitField) {
                    details.append(", bits ").append(m.bitOffset).append('+').append(m.bitWidth)
                            .append(" of ").append(bitStorageBits(fields, members, field.order))
                            .append(" (").append(endianName).append(')');
                } else if (m.kind == KIND_NESTED) {
                    details.append(", nested (").append(endianName).append(" default)");
                } else {
                    details.append(", ").append(endianName);
                }
                if (m.format != IntFormat.Default) {
                    details.append(", ").append(formatName(m.format));
                }
                if (m.kind == KIND_STRING || m.kind == KIND_BYTES
                        || m.kind == KIND_ARRAY || m.kind == KIND_LIST) {
                    if (m.fixedLength > 0) {
                        details.append(", fixed ").append(m.fixedLength);
                    } else {
                        details.append(", prefix ").append(prefixName(m.prefixInt));
                    }
                }
                if (m.countFrom != null) {
                    details.append(", count from ").append(m.countFrom);
                }
                if (m.when != null) {
                    details.append(", when ").append(m.when);
                }
                if (m.inlineConverter != null) {
                    details.append(", inline converter '").append(m.inlineConverter).append('\'');
                } else if (m.hasConverter) {
                    details.append(", converter ").append(m.converterSegment);
                }
                if (m.textEncoding != ScribeTextEncoding.Utf8) {
                    details.append(", ").append(encodingName(m.textEncoding));
                }
                if (m.optional) {
                    details.append(", optional");
                }
                if (m.padAfter > 0) {
                    details.append(", pad ").append(m.padAfter);
                }
                lines.add("  [" + field.order + "] " + field.name + " : " + details.toString());
            }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(lines.get(i));
        }
        out.append('\n');
        return out.toString();
    }
}
