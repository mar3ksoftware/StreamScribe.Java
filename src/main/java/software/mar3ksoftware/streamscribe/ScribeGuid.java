package software.mar3ksoftware.streamscribe;

import java.util.Arrays;

/** A 128-bit GUID held in .NET wire byte order (first three fields
 *  little-endian, the last eight bytes verbatim — as {@code Guid.ToByteArray()}
 *  produces). The canonical text form is the dashed "D" format. */
public final class ScribeGuid {
    /** The all-zero GUID. */
    public static final ScribeGuid ZERO = new ScribeGuid(new byte[16]);

    private final byte[] wireBytes;

    /** Creates a GUID from 16 wire-order bytes (copied).
     *
     * @param wireBytes the 16 wire-order bytes (copied)
     */
    public ScribeGuid(byte[] wireBytes) {
        if (wireBytes == null || wireBytes.length != 16) {
            throw new ScribeFormatException("GUID requires exactly 16 bytes.");
        }
        this.wireBytes = wireBytes.clone();
    }

    /** Creates a GUID from 16 wire-order bytes (copied).
     *
     * @param wireBytes the 16 wire-order bytes (copied)
     * @return a GUID wrapping a copy of wireBytes
     */
    public static ScribeGuid fromBytes(byte[] wireBytes) {
        return new ScribeGuid(wireBytes);
    }

    /** The 16 wire-order bytes (a copy).
     *
     * @return a copy of the 16 wire-order bytes
     */
    public byte[] asBytes() {
        return this.wireBytes.clone();
    }

    /** Parses the dashed "D" text form (optionally wrapped in {@code { }} or
 *
 * @param text the dashed GUID text to parse
 * @return the parsed GUID
     *  {@code ( )}, as .NET accepts). */
    public static ScribeGuid parse(String text) {
        if (text == null) {
            throw new ScribeFormatException("invalid GUID string 'null'");
        }
        String s = text.trim();
        if ((s.startsWith("{") && s.endsWith("}")) || (s.startsWith("(") && s.endsWith(")"))) {
            s = s.substring(1, s.length() - 1);
        }
        String[] parts = s.split("-", -1);
        if (parts.length != 5
                || parts[0].length() != 8 || parts[1].length() != 4 || parts[2].length() != 4
                || parts[3].length() != 4 || parts[4].length() != 12) {
            throw new ScribeFormatException("invalid GUID string '" + text + "'");
        }
        byte[] b = new byte[16];
        try {
            long f1 = Long.parseLong(parts[0], 16);
            b[0] = (byte) f1;
            b[1] = (byte) (f1 >> 8);
            b[2] = (byte) (f1 >> 16);
            b[3] = (byte) (f1 >> 24);
            int f2 = Integer.parseInt(parts[1], 16);
            b[4] = (byte) f2;
            b[5] = (byte) (f2 >> 8);
            int f3 = Integer.parseInt(parts[2], 16);
            b[6] = (byte) f3;
            b[7] = (byte) (f3 >> 8);
            for (int i = 0; i < 2; i++) {
                int v = Integer.parseInt(parts[3].substring(i * 2, i * 2 + 2), 16);
                b[8 + i] = (byte) v;
            }
            for (int i = 0; i < 6; i++) {
                int v = Integer.parseInt(parts[4].substring(i * 2, i * 2 + 2), 16);
                b[10 + i] = (byte) v;
            }
        } catch (NumberFormatException e) {
            throw new ScribeFormatException("invalid GUID string '" + text + "'");
        }
        return new ScribeGuid(b);
    }

    /** The canonical dashed "D" text form.
     *
     * @return the dashed D-format text
     */
    @Override
    public String toString() {
        byte[] b = this.wireBytes;
        StringBuilder sb = new StringBuilder(36);
        appendHex(sb, b[3] & 0xff);
        appendHex(sb, b[2] & 0xff);
        appendHex(sb, b[1] & 0xff);
        appendHex(sb, b[0] & 0xff);
        sb.append('-');
        appendHex(sb, b[5] & 0xff);
        appendHex(sb, b[4] & 0xff);
        sb.append('-');
        appendHex(sb, b[7] & 0xff);
        appendHex(sb, b[6] & 0xff);
        sb.append('-');
        appendHex(sb, b[8] & 0xff);
        appendHex(sb, b[9] & 0xff);
        sb.append('-');
        for (int i = 10; i < 16; i++) {
            appendHex(sb, b[i] & 0xff);
        }
        return sb.toString();
    }

    private static void appendHex(StringBuilder sb, int v) {
        final char[] digits = "0123456789abcdef".toCharArray();
        sb.append(digits[(v >> 4) & 0xf]);
        sb.append(digits[v & 0xf]);
    }

    /** Converts a dashed GUID string to 16 wire-order bytes (.NET layout),
 *
 * @param text the dashed GUID text
 * @return the 16 wire-order bytes
     *  mirroring the other ports' {@code guidToBytes}. */
    public static byte[] guidToBytes(String text) {
        return parse(text).asBytes();
    }

    /** Converts 16 wire-order bytes back to the dashed GUID string.
     *
     * @param wireBytes the 16 wire-order bytes
     * @return the dashed text form
     */
    public static String guidFromBytes(byte[] wireBytes) {
        return new ScribeGuid(wireBytes).toString();
    }

    @Override
    /**
     * Compares by wire bytes.
     *
     * @param other the object to compare with
     * @return true if other is a ScribeGuid with identical wire bytes
     */
    public boolean equals(Object other) {
        if (!(other instanceof ScribeGuid)) {
            return false;
        }
        return Arrays.equals(this.wireBytes, ((ScribeGuid) other).wireBytes);
    }

    @Override
    /**
     * Hashes the wire bytes.
     *
     * @return a hash code derived from the wire bytes
     */
    public int hashCode() {
        return Arrays.hashCode(this.wireBytes);
    }
}
