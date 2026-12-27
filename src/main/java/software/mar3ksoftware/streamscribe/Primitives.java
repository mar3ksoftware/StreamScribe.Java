package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Scalar primitive codec: every WIRE-SPEC section 2 type in every selectable
 *  integer format, plus the value-coercion helpers the model engine uses.
 *  Writers are lenient about which Java type carries a number (any
 *  {@link Number}, {@link Boolean} or {@link Character} where an integral is
 *  expected), matching the other ports.
 *
 *  <p>Canonical read forms: bool→{@link Boolean}; byte→{@link Integer}
 *  (unsigned 0..255, so 255 does not wrap to -1); sbyte→{@link Byte};
 *  int16→{@link Short}; uint16/char→{@link Integer}/{@link Character};
 *  int32→{@link Integer}; uint32/int64/datetime/timespan→{@link Long};
 *  uint64→{@link BigInteger}; float16→{@link Float16}; float32→{@link Float};
 *  float64→{@link Double}; guid→{@link ScribeGuid}; decimal→{@link BigDecimal};
 *  datetimeoffset→{@link ScribeDateTimeOffset}; enums read as their underlying
 *  canonical form.</p> */
public final class Primitives {
    private Primitives() {
    }

    /** Extracts an exact integer from an integral/bool/char value, or null.
     *
     * @param v the value to convert
     * @return the exact integer value, or null if v is not integral/bool/char
     */
    public static BigInteger valueToBigInteger(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean) {
            return ((Boolean) v).booleanValue() ? BigInteger.ONE : BigInteger.ZERO;
        }
        if (v instanceof Character) {
            return BigInteger.valueOf(((Character) v).charValue());
        }
        if (v instanceof Byte || v instanceof Short || v instanceof Integer || v instanceof Long) {
            return BigInteger.valueOf(((Number) v).longValue());
        }
        if (v instanceof BigInteger) {
            return (BigInteger) v;
        }
        if (v instanceof Float16) {
            return BigInteger.valueOf((int) ((Float16) v).toFloat());
        }
        return null;
    }

    /** Extracts a long from an integral value when it fits, or null.
     *
     * @param v the value to convert
     * @return the long value if it fits exactly, or null
     */
    public static Long valueToLong(Object v) {
        BigInteger b = valueToBigInteger(v);
        if (b == null) {
            return null;
        }
        try {
            return Long.valueOf(b.longValueExact());
        } catch (ArithmeticException e) {
            return null;
        }
    }

    /** Extracts a double from a numeric value, or null.
     *
     * @param v the value to convert
     * @return the double value, or null if v is not numeric/bool/char
     */
    public static Double valueToDouble(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean) {
            return Double.valueOf(((Boolean) v).booleanValue() ? 1d : 0d);
        }
        if (v instanceof Character) {
            return Double.valueOf(((Character) v).charValue());
        }
        if (v instanceof Float16) {
            return Double.valueOf(((Float16) v).toDouble());
        }
        if (v instanceof Number) {
            return Double.valueOf(((Number) v).doubleValue());
        }
        return null;
    }

    /** Extracts a boolean (Boolean values pass through; integral non-zero is true).
     *
     * @param v the value to convert
     * @return true if v is Boolean true or a nonzero integral value
     */
    public static boolean valueToBool(Object v) {
        if (v instanceof Boolean) {
            return ((Boolean) v).booleanValue();
        }
        BigInteger b = valueToBigInteger(v);
        return b != null && b.signum() != 0;
    }

    private static ScribeFormatException rangeErr(BigInteger value, String what) {
        return new ScribeFormatException("Value " + value + " is out of range for " + what + ".");
    }

    private static void checkRange(BigInteger v, BigInteger min, BigInteger max, String what) {
        if (v.compareTo(min) < 0 || v.compareTo(max) > 0) {
            throw rangeErr(v, what);
        }
    }

    private static BigInteger bi(long v) {
        return BigInteger.valueOf(v);
    }

    /** True when the scalar is an unsigned integral kind. */
    static boolean isUnsigned(ScalarType s) {
        return s == ScalarType.Byte || s == ScalarType.UInt16
                || s == ScalarType.UInt32 || s == ScalarType.UInt64;
    }

    private static void writeIntegral(WireWriter w, ScalarType scalar, IntFormat format, Endian e, BigInteger v) {
        switch (format) {
            case VarUInt32:
                checkRange(v, BigInteger.ZERO, bi(0xffffffffL), "varUInt32");
                w.writeVarUint32(v.longValue());
                return;
            case VarInt32:
            case SevenBit:
                checkRange(v, bi(Integer.MIN_VALUE), bi(Integer.MAX_VALUE), "varInt32");
                w.writeVarInt32(v.intValue());
                return;
            case UInt24:
                checkRange(v, BigInteger.ZERO, bi(0xffffffL), "uint24");
                w.writeUint24(v.longValue(), e);
                return;
            case Int24:
                checkRange(v, bi(-0x800000L), bi(0x7fffffL), "int24");
                w.writeInt24(v.intValue(), e);
                return;
            case UInt48:
                checkRange(v, BigInteger.ZERO, BigInteger.ONE.shiftLeft(48).subtract(BigInteger.ONE), "uint48");
                w.writeUint48(v.longValue(), e);
                return;
            case Int48:
                checkRange(v, BigInteger.ONE.shiftLeft(47).negate(),
                        BigInteger.ONE.shiftLeft(47).subtract(BigInteger.ONE), "int48");
                w.writeInt48(v.longValue(), e);
                return;
            case Default:
            default:
                break;
        }
        switch (scalar) {
            case Byte:
                checkRange(v, BigInteger.ZERO, bi(255), "byte");
                w.writeU8(v.intValue());
                break;
            case SByte:
                checkRange(v, bi(-128), bi(127), "sbyte");
                w.writeI8(v.intValue());
                break;
            case Int16:
                checkRange(v, bi(Short.MIN_VALUE), bi(Short.MAX_VALUE), "int16");
                w.writeI16(v.intValue(), e);
                break;
            case UInt16:
                checkRange(v, BigInteger.ZERO, bi(65535), "uint16");
                w.writeU16(v.intValue(), e);
                break;
            case Char:
                checkRange(v, BigInteger.ZERO, bi(65535), "char");
                w.writeU16(v.intValue(), e);
                break;
            case Int32:
                checkRange(v, bi(Integer.MIN_VALUE), bi(Integer.MAX_VALUE), "int32");
                w.writeI32(v.intValue(), e);
                break;
            case UInt32:
                checkRange(v, BigInteger.ZERO, bi(0xffffffffL), "uint32");
                w.writeU32(v.longValue(), e);
                break;
            case Int64:
                checkRange(v, bi(Long.MIN_VALUE), bi(Long.MAX_VALUE), "int64");
                w.writeI64(v.longValue(), e);
                break;
            case UInt64:
                checkRange(v, BigInteger.ZERO, BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE), "uint64");
                w.writeU64(v.longValue(), e);
                break;
            default:
                throw new ScribeFormatException("integer format on a non-integer scalar");
        }
    }

    private static Object readIntegral(WireReader r, ScalarType scalar, IntFormat format, Endian e) {
        switch (format) {
            case VarUInt32:
                return canonical(scalar, bi(r.readVarUint32()));
            case VarInt32:
            case SevenBit:
                return canonical(scalar, bi(r.readVarInt32()));
            case UInt24:
                return canonical(scalar, bi(r.readUint24(e)));
            case Int24:
                return canonical(scalar, bi(r.readInt24(e)));
            case UInt48:
                return canonical(scalar, bi(r.readUint48(e)));
            case Int48:
                return canonical(scalar, bi(r.readInt48(e)));
            case Default:
            default:
                break;
        }
        switch (scalar) {
            case Byte:
                // Unsigned byte: canonical form is Integer 0..255
                // (a Java Byte would wrap 255 to -1 and fail the
                // unsigned range check on re-encode).
                return Integer.valueOf(r.readU8());
            case SByte:
                return Byte.valueOf(r.readI8());
            case Int16:
                return Short.valueOf(r.readI16(e));
            case UInt16:
                return Integer.valueOf(r.readU16(e));
            case Char:
                return Character.valueOf(r.readChar(e));
            case Int32:
                return Integer.valueOf(r.readI32(e));
            case UInt32:
                return Long.valueOf(r.readU32(e));
            case Int64:
                return Long.valueOf(r.readI64(e));
            case UInt64:
                return BigInteger.valueOf(r.readU64(e)).and(BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE));
            default:
                throw new ScribeFormatException("integer format on a non-integer scalar");
        }
    }

    /** Canonical Java form for an integral value of the given scalar kind. */
    private static Object canonical(ScalarType scalar, BigInteger v) {
        switch (scalar) {
            case Byte:
                return Integer.valueOf(v.intValue());
            case SByte:
                return Byte.valueOf(v.byteValue());
            case Int16:
                return Short.valueOf(v.shortValue());
            case UInt16:
                return Integer.valueOf(v.intValue());
            case Char:
                return Character.valueOf((char) v.intValue());
            case Int32:
                return Integer.valueOf(v.intValue());
            case UInt32:
                return Long.valueOf(v.longValue());
            case UInt64:
                return v;
            default:
                return Integer.valueOf(v.intValue());
        }
    }

    /** Writes one scalar value.
     *
     * @param w the writer to write to
     * @param scalar the scalar kind
     * @param format the integer format
     * @param e the byte order
     * @param value the member value to write
     */
    public static void writeScalar(WireWriter w, ScalarType scalar, IntFormat format, Endian e, Object value) {
        switch (scalar) {
            case Bool:
                w.writeBool(valueToBool(value));
                return;
            case Float16:
                if (value instanceof Float16) {
                    w.writeF16Bits(((Float16) value).bits, e);
                } else {
                    Double d = valueToDouble(value);
                    if (d == null) {
                        throw new ScribeFormatException("float16 member requires a numeric value");
                    }
                    w.writeF16(d.floatValue(), e);
                }
                return;
            case Float32: {
                Double d = valueToDouble(value);
                if (d == null) {
                    throw new ScribeFormatException("float32 member requires a numeric value");
                }
                w.writeF32(d.floatValue(), e);
                return;
            }
            case Float64: {
                Double d = valueToDouble(value);
                if (d == null) {
                    throw new ScribeFormatException("float64 member requires a numeric value");
                }
                w.writeF64(d.doubleValue(), e);
                return;
            }
            case Guid:
                if (value instanceof ScribeGuid) {
                    w.writeGuid((ScribeGuid) value);
                } else if (value instanceof String) {
                    w.writeGuid(ScribeGuid.parse((String) value));
                } else {
                    throw new ScribeFormatException("guid member requires a Guid value");
                }
                return;
            case Decimal:
                if (value instanceof BigDecimal) {
                    w.writeDecimal((BigDecimal) value);
                } else {
                    Long lv = valueToLong(value);
                    if (lv == null) {
                        throw new ScribeFormatException("decimal member requires a Decimal value");
                    }
                    w.writeDecimal(BigDecimal.valueOf(lv.longValue()));
                }
                return;
            case DateTime: {
                Long ticks = valueToLong(value);
                if (ticks == null) {
                    throw new ScribeFormatException("datetime member requires tick count");
                }
                w.writeI64(ticks.longValue(), e);
                return;
            }
            case TimeSpan: {
                Long ticks = valueToLong(value);
                if (ticks == null) {
                    throw new ScribeFormatException("timespan member requires tick count");
                }
                w.writeI64(ticks.longValue(), e);
                return;
            }
            case DateTimeOffset:
                if (value instanceof ScribeDateTimeOffset) {
                    w.writeDateTimeOffset((ScribeDateTimeOffset) value, e);
                } else {
                    throw new ScribeFormatException("datetimeoffset member requires a DateTimeOffset value");
                }
                return;
            case Char: {
                BigInteger code;
                if (value instanceof Character) {
                    code = bi(((Character) value).charValue());
                } else if (value instanceof String) {
                    String s = (String) value;
                    if (s.codePointCount(0, s.length()) != 1) {
                        throw new ScribeFormatException("char member requires a single character");
                    }
                    code = bi(s.codePointAt(0));
                } else {
                    code = valueToBigInteger(value);
                    if (code == null) {
                        throw new ScribeFormatException("char member requires a numeric value");
                    }
                }
                writeIntegral(w, ScalarType.Char, format, e, code);
                return;
            }
            default: {
                BigInteger v = valueToBigInteger(value);
                if (v == null) {
                    throw new ScribeFormatException("integral member requires a numeric value");
                }
                writeIntegral(w, scalar, format, e, v);
            }
        }
    }

    /** Reads one scalar value (canonical Java form).
     *
     * @param r the reader to read from
     * @param scalar the scalar kind
     * @param format the integer format
     * @param e the byte order
     * @return the decoded value in canonical Java form
     */
    public static Object readScalar(WireReader r, ScalarType scalar, IntFormat format, Endian e) {
        switch (scalar) {
            case Bool:
                return Boolean.valueOf(r.readBool());
            case Float16:
                return new Float16(r.readF16Bits(e));
            case Float32:
                return Float.valueOf(r.readF32(e));
            case Float64:
                return Double.valueOf(r.readF64(e));
            case Guid:
                return r.readGuid();
            case Decimal:
                return r.readDecimal();
            case DateTime:
                return Long.valueOf(r.readI64(e));
            case TimeSpan:
                return Long.valueOf(r.readI64(e));
            case DateTimeOffset:
                return r.readDateTimeOffset(e);
            default:
                return readIntegral(r, scalar, format, e);
        }
    }

    /** Writes an enum value (underlying integral type).
     *
     * @param w the writer to write to
     * @param underlying the enum underlying scalar kind
     * @param format the integer format
     * @param e the byte order
     * @param value the enum value (or its wire code) to write
     */
    public static void writeEnum(WireWriter w, ScalarType underlying, IntFormat format, Endian e, Object value) {
        BigInteger v = valueToBigInteger(value);
        if (v == null) {
            throw new ScribeFormatException("enum member requires a numeric value");
        }
        writeIntegral(w, underlying, format, e, v);
    }

    /** Reads an enum value as its canonical underlying form.
     *
     * @param r the reader to read from
     * @param underlying the enum underlying scalar kind
     * @param format the integer format
     * @param e the byte order
     * @return the decoded enum wire code in canonical Java form
     */
    public static Object readEnum(WireReader r, ScalarType underlying, IntFormat format, Endian e) {
        return readIntegral(r, underlying, format, e);
    }
}
