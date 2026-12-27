package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;

/** Resolution helpers shared by the codec: effective endianness/length prefix
 *  (member option, else model default, else the wire default) and the
 *  canonical default value a {@code when}-absent or missing member reads
 *  back as. */
public final class TypeResolution {
    private TypeResolution() {
    }

    /** Resolves a member's effective endianness (member, else model default, else little).
     *
     * @param t the member type options
     * @param model the owning model definition
     * @return the effective byte order for the member
     */
    public static Endian resolveEndian(TypeOptions t, ModelDef model) {
        if (t.endian != null) {
            return t.endian;
        }
        if (model != null && model.defaultEndian != null) {
            return model.defaultEndian;
        }
        return Endian.Little;
    }

    /** Resolves a member's effective length prefix (member, else model default, else VarUInt32).
     *
     * @param t the member type options
     * @param model the owning model definition
     * @return the effective length prefix for the member
     */
    public static ScribeLengthPrefix resolvePrefix(TypeOptions t, ModelDef model) {
        if (t.lengthPrefix != null) {
            return t.lengthPrefix;
        }
        if (model != null && model.defaultLengthPrefix != null) {
            return model.defaultLengthPrefix;
        }
        return ScribeLengthPrefix.VarUInt32;
    }

    /** The canonical value a {@code when}-absent or missing member reads back as.
     *
     * @param ty the member type options
     * @return the CLR-style default value for absent members of that type
     */
    public static Object defaultValueFor(TypeOptions ty) {
        switch (ty.kind) {
            case Scalar:
                switch (ty.scalar) {
                    case Bool:
                        return Boolean.FALSE;
                    case Byte:
                        return Integer.valueOf(0);
                    case SByte:
                        return Byte.valueOf((byte) 0);
                    case Float16:
                        return new Float16((short) 0);
                    case Float32:
                        return Float.valueOf(0f);
                    case Float64:
                        return Double.valueOf(0d);
                    case Guid:
                        return ScribeGuid.ZERO;
                    case Decimal:
                        return BigDecimal.ZERO;
                    case DateTime:
                        return Long.valueOf(0L);
                    case TimeSpan:
                        return Long.valueOf(0L);
                    case DateTimeOffset:
                        return new ScribeDateTimeOffset(0L, 0);
                    case UInt16:
                        return Integer.valueOf(0);
                    case UInt32:
                        return Long.valueOf(0L);
                    case UInt64:
                        return BigInteger.ZERO;
                    default:
                        return Integer.valueOf(0);
                }
            case Str:
                if (ty.fixedLength != null) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < ty.fixedLength.intValue(); i++) {
                        sb.append('\0');
                    }
                    return sb.toString();
                }
                return "";
            case Bytes:
                return new byte[ty.fixedLength == null ? 0 : ty.fixedLength.intValue()];
            case Enum:
                switch (ty.enumDef.underlying) {
                    case Byte:
                        return Byte.valueOf((byte) 0);
                    case UInt16:
                        return Integer.valueOf(0);
                    case UInt32:
                        return Long.valueOf(0L);
                    case UInt64:
                        return BigInteger.ZERO;
                    default:
                        return Integer.valueOf(0);
                }
            case Array:
                return new ArrayList<Object>();
            case Model:
            case Union:
            case Custom:
            default:
                return null;
        }
    }
}
