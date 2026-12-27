package software.mar3ksoftware.streamscribe;

/** Length framing for strings, blobs and collections (WIRE-SPEC section 5). */
public enum ScribeLengthPrefix {
    /** Variable-length unsigned 32-bit (7-bit groups) — the default. */
    VarUInt32,
    /** One unsigned byte (max 255). */
    U8,
    /** Two bytes in the member endian (max 65535). */
    U16,
    /** Four bytes in the member endian. */
    U32,
    /** No prefix (only with a fixed length, or to end of input). */
    None;

    /** Stable config name used by schema exporters/IDL.
     *
     * @return the wire name
     */
    public String wireName() {
        switch (this) {
            case VarUInt32: return "varUInt32";
            case U8: return "u8";
            case U16: return "u16";
            case U32: return "u32";
            case None: return "none";
            default: return "varUInt32";
        }
    }

    /** Parses a config name; returns {@code null} for unknown input.
     *
     * @param s the prefix name to parse
     * @return the length prefix named by s
     */
    public static ScribeLengthPrefix parse(String s) {
        if (s == null) {
            return null;
        }
        switch (s) {
            case "varUInt32":
            case "varuint32":
            case "VarUInt32":
                return VarUInt32;
            case "u8":
            case "U8":
                return U8;
            case "u16":
            case "U16":
                return U16;
            case "u32":
            case "U32":
                return U32;
            case "none":
            case "None":
                return None;
            default:
                return null;
        }
    }
}
