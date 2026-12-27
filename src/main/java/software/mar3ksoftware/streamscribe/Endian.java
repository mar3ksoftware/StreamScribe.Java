package software.mar3ksoftware.streamscribe;

/** Byte order for multi-byte members. The wire default is little-endian. */
public enum Endian {
    /** Least-significant byte first (the wire default). */
    Little,
    /** Most-significant byte first. */
    Big;

    /** True when this is little-endian.
     *
     * @return true if this is little-endian
     */
    public boolean isLittle() {
        return this == Little;
    }

    /** The opposite byte order.
     *
     * @return the opposite byte order
     */
    public Endian flipped() {
        return this == Little ? Big : Little;
    }

    /** Stable wire/config name ({@code "little"} / {@code "big"}).
     *
     * @return the wire name ("little" or "big")
     */
    public String wireName() {
        return this == Little ? "little" : "big";
    }

    /** Parses {@code "little"}/{@code "big"} (and {@code "LE"}/{@code "BE"});
 *
 * @param s the text to parse
 * @return the byte order named by s
     *  returns {@code null} for unknown input. */
    public static Endian parse(String s) {
        if (s == null) {
            return null;
        }
        switch (s) {
            case "little":
            case "LE":
            case "le":
                return Little;
            case "big":
            case "BE":
            case "be":
                return Big;
            default:
                return null;
        }
    }
}
