package software.mar3ksoftware.streamscribe;

/** Text encodings for string members (WIRE-SPEC section 4). */
public enum ScribeTextEncoding {
    /** UTF-8 (the default). */
    Utf8,
    /** 7-bit ASCII (bytes above 127 are masked to 7 bits on encode in this
     *  port, mirroring the other non-.NET ports). */
    Ascii,
    /** Latin-1 (ISO-8859-1): code points 0-255 map to single bytes. */
    Latin1,
    /** UTF-16 little-endian. */
    Utf16Le,
    /** UTF-16 big-endian. */
    Utf16Be;

    /** Stable config name used by schema exporters/IDL.
     *
     * @return the wire name
     */
    public String wireName() {
        switch (this) {
            case Utf8: return "utf8";
            case Ascii: return "ascii";
            case Latin1: return "latin1";
            case Utf16Le: return "utf16le";
            case Utf16Be: return "utf16be";
            default: return "utf8";
        }
    }

    /** Parses a config name ({@code "utf16"} means little-endian, per the
 *
 * @param s the encoding name to parse
 * @return the text encoding named by s
     *  other ports); returns {@code null} for unknown input. */
    public static ScribeTextEncoding parse(String s) {
        if (s == null) {
            return null;
        }
        switch (s) {
            case "utf8":
            case "Utf8":
            case "UTF8":
                return Utf8;
            case "ascii":
            case "Ascii":
            case "ASCII":
                return Ascii;
            case "latin1":
            case "Latin1":
                return Latin1;
            case "utf16":
            case "utf16le":
            case "Utf16LE":
                return Utf16Le;
            case "utf16be":
            case "Utf16BE":
                return Utf16Be;
            default:
                return null;
        }
    }
}
