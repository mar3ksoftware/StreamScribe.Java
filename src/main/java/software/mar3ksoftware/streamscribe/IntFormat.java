package software.mar3ksoftware.streamscribe;

/** Integer encodings selectable per member (ScribeFormat). */
public enum IntFormat {
    /** Fixed-width encoding implied by the scalar type. */
    Default,
    /** Unsigned 24-bit. */
    UInt24,
    /** Signed 24-bit two's complement. */
    Int24,
    /** Unsigned 48-bit. */
    UInt48,
    /** Signed 48-bit two's complement. */
    Int48,
    /** Variable-length unsigned 32-bit. */
    VarUInt32,
    /** .NET 7-bit-encoded signed 32-bit (two's-complement bits, LEB128). */
    VarInt32,
    /** Alias of {@link #VarInt32} (the .NET BinaryWriter spelling). */
    SevenBit;

    /** Stable config name used by schema exporters.
     *
     * @return the wire name
     */
    public String wireName() {
        switch (this) {
            case Default: return "default";
            case UInt24: return "uint24";
            case Int24: return "int24";
            case UInt48: return "uint48";
            case Int48: return "int48";
            case VarUInt32: return "varUInt32";
            case VarInt32: return "varInt32";
            case SevenBit: return "sevenBit";
            default: return "default";
        }
    }

    /** Parses a config name; returns {@code null} for unknown input.
     *
     * @param s the format name to parse
     * @return the integer format named by s
     */
    public static IntFormat parse(String s) {
        if (s == null) {
            return null;
        }
        switch (s) {
            case "default":
            case "Default":
                return Default;
            case "uint24":
            case "UInt24":
                return UInt24;
            case "int24":
            case "Int24":
                return Int24;
            case "uint48":
            case "UInt48":
                return UInt48;
            case "int48":
            case "Int48":
                return Int48;
            case "varUInt32":
            case "VarUInt32":
                return VarUInt32;
            case "varInt32":
            case "VarInt32":
                return VarInt32;
            case "sevenBit":
            case "SevenBit":
                return SevenBit;
            default:
                return null;
        }
    }
}
