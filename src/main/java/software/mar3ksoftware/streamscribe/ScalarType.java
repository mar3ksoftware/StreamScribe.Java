package software.mar3ksoftware.streamscribe;

/** Scalar wire types (WIRE-SPEC section 2). */
public enum ScalarType {
    /** One byte: 0 or 1 on the wire. */
    Bool,
    /** Unsigned 8-bit. */
    Byte,
    /** Signed 8-bit. */
    SByte,
    /** Signed 16-bit. */
    Int16,
    /** Unsigned 16-bit. */
    UInt16,
    /** UTF-16 code unit (two bytes in the member endian). */
    Char,
    /** Signed 32-bit. */
    Int32,
    /** Unsigned 32-bit. */
    UInt32,
    /** Signed 64-bit. */
    Int64,
    /** Unsigned 64-bit. */
    UInt64,
    /** IEEE binary16 half float. */
    Float16,
    /** IEEE binary32. */
    Float32,
    /** IEEE binary64. */
    Float64,
    /** 128-bit GUID in .NET mixed-endian byte order. */
    Guid,
    /** DateTime as 64-bit ticks (100ns since 0001-01-01). */
    DateTime,
    /** TimeSpan as signed 64-bit ticks (100ns units). */
    TimeSpan,
    /** DateTimeOffset: ticks + offset minutes. */
    DateTimeOffset,
    /** .NET decimal: 128-bit (96-bit mantissa, scale, sign). */
    Decimal;

    /** Stable config name (the IDL/scalar spelling used by every port).
     *
     * @return the wire type name
     */
    public String wireName() {
        switch (this) {
            case Bool: return "bool";
            case Byte: return "byte";
            case SByte: return "sbyte";
            case Int16: return "int16";
            case UInt16: return "uint16";
            case Char: return "char";
            case Int32: return "int32";
            case UInt32: return "uint32";
            case Int64: return "int64";
            case UInt64: return "uint64";
            case Float16: return "float16";
            case Float32: return "float32";
            case Float64: return "float64";
            case Guid: return "guid";
            case DateTime: return "datetime";
            case TimeSpan: return "timespan";
            case DateTimeOffset: return "datetimeoffset";
            case Decimal: return "decimal";
            default: return "int32";
        }
    }

    /** Parses a scalar name (also accepts the .NET/IDL aliases {@code int},
     *  {@code uint}, {@code long}, {@code ulong}, {@code short},
     *  {@code ushort}, {@code float}, {@code double}, {@code half});
     *
     * @param s the type name to parse
     * @return the scalar kind named by s
     *  returns {@code null} for unknown input. */
    public static ScalarType parse(String s) {
        if (s == null) {
            return null;
        }
        switch (s) {
            case "bool": return Bool;
            case "byte": return Byte;
            case "sbyte": return SByte;
            case "int16": case "short": return Int16;
            case "uint16": case "ushort": return UInt16;
            case "char": return Char;
            case "int32": case "int": return Int32;
            case "uint32": case "uint": return UInt32;
            case "int64": case "long": return Int64;
            case "uint64": case "ulong": return UInt64;
            case "float16": case "half": return Float16;
            case "float32": case "float": return Float32;
            case "float64": case "double": return Float64;
            case "guid": case "Guid": return Guid;
            case "datetime": case "DateTime": return DateTime;
            case "timespan": case "TimeSpan": return TimeSpan;
            case "datetimeoffset": case "DateTimeOffset": return DateTimeOffset;
            case "decimal": case "Decimal": return Decimal;
            default: return null;
        }
    }

    /** True for integral scalars (enum underlyings, WhenCondition/CountFrom sources).
     *
     * @return true if this kind is integral
     */
    public boolean isIntegral() {
        switch (this) {
            case Byte:
            case SByte:
            case Int16:
            case UInt16:
            case Char:
            case Int32:
            case UInt32:
            case Int64:
            case UInt64:
                return true;
            default:
                return false;
        }
    }
}
