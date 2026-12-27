package software.mar3ksoftware.streamscribe;

/** 32/64-bit pack/unpack helpers (LSB-first, mirroring .NET {@code BitPack}).
 *  Inserts mask the value to the field width (like the Rust/Go ports; the
 *  TypeScript port throws on overflow instead). */
public final class BitPack {
    private BitPack() {
    }

    /** Mask with the low {@code count} bits set (wrapping for count ≥ 32, like .NET).
     *
     * @param count the number of low bits in the mask (0-32)
     * @return a 32-bit mask with the low count bits set
     */
    public static int maskU32(int count) {
        if (count >= 32) {
            return -1;
        }
        return (1 << count) - 1;
    }

    /** Mask with the low {@code count} bits set (wrapping for count ≥ 64).
     *
     * @param count the number of low bits in the mask (0-64)
     * @return a 64-bit mask with the low count bits set
     */
    public static long maskU64(int count) {
        if (count >= 64) {
            return -1L;
        }
        return (1L << count) - 1L;
    }

    private static void check32(int offset, int count) {
        if (offset + count > 32) {
            throw new ScribeFormatException("Field width " + count + " at offset " + offset
                    + " exceeds the 32-bit unit.");
        }
    }

    private static void check64(int offset, int count) {
        if (offset + count > 64) {
            throw new ScribeFormatException("Field width " + count + " at offset " + offset
                    + " exceeds the 64-bit unit.");
        }
    }

    /** Extracts {@code count} bits at {@code offset} from a 32-bit word.
     *
     * @param raw the bit pattern to extract from
     * @param offset the zero-based starting bit position
     * @param count the number of bits to extract
     * @return the unsigned extracted bits
     */
    public static int getBits(int raw, int offset, int count) {
        check32(offset, count);
        return (raw >>> offset) & maskU32(count);
    }

    /** Extracts {@code count} bits at {@code offset} from a 64-bit word.
     *
     * @param raw the bit pattern to extract from
     * @param offset the zero-based starting bit position
     * @param count the number of bits to extract
     * @return the unsigned extracted bits
     */
    public static long getBits64(long raw, int offset, int count) {
        check64(offset, count);
        return (raw >>> offset) & maskU64(count);
    }

    /** Inserts {@code field} at {@code offset} (width {@code count}) in a 32-bit word (value masked).
     *
     * @param raw the bit pattern to modify
     * @param offset the zero-based starting bit position
     * @param count the number of bits the field occupies
     * @param field the value to insert
     * @return raw with field inserted at offset
     */
    public static int setBits(int raw, int offset, int count, int field) {
        check32(offset, count);
        return (raw & ~(maskU32(count) << offset)) | ((field & maskU32(count)) << offset);
    }

    /** Inserts {@code field} at {@code offset} (width {@code count}) in a 64-bit word.
     *
     * @param raw the bit pattern to modify
     * @param offset the zero-based starting bit position
     * @param count the number of bits the field occupies
     * @param field the value to insert
     * @return raw with field inserted at offset
     */
    public static long setBits64(long raw, int offset, int count, long field) {
        check64(offset, count);
        return (raw & ~(maskU64(count) << offset)) | ((field & maskU64(count)) << offset);
    }

    /** Extracts a sign-extended {@code count}-bit field from a 32-bit word.
     *
     * @param raw the bit pattern to extract from
     * @param offset the zero-based starting bit position
     * @param count the number of bits to extract
     * @return the sign-extended extracted bits
     */
    public static int getSignedBits(int raw, int offset, int count) {
        long v = getBits(raw, offset, count);
        if (count >= 1 && v >= (1L << (count - 1))) {
            return (int) (v - (1L << count));
        }
        return (int) v;
    }

    /** Extracts a sign-extended {@code count}-bit field from a 64-bit word.
     *
     * @param raw the bit pattern to extract from
     * @param offset the zero-based starting bit position
     * @param count the number of bits to extract
     * @return the sign-extended extracted bits
     */
    public static long getSignedBits64(long raw, int offset, int count) {
        long v = getBits64(raw, offset, count);
        if (count >= 1 && count < 64 && v >= (1L << (count - 1))) {
            return v - (1L << count);
        }
        if (count == 64) {
            return v;
        }
        return v;
    }

    /** Inserts a signed field (two's complement truncated to {@code count} bits).
     *
     * @param raw the bit pattern to modify
     * @param offset the zero-based starting bit position
     * @param count the number of bits the field occupies
     * @param field the signed value to insert
     * @return raw with field inserted at offset
     */
    public static int setSignedBits(int raw, int offset, int count, int field) {
        return setBits(raw, offset, count, field);
    }

    /** Inserts a signed field (two's complement truncated to {@code count} bits).
     *
     * @param raw the bit pattern to modify
     * @param offset the zero-based starting bit position
     * @param count the number of bits the field occupies
     * @param field the signed value to insert
     * @return raw with field inserted at offset
     */
    public static long setSignedBits64(long raw, int offset, int count, long field) {
        return setBits64(raw, offset, count, field);
    }

    /** Packs {@code (value, width)} field pairs LSB-first into a 32-bit word.
     *
     * @param fields each entry is {value, width}
     * @return the packed 32-bit pattern
     */
    public static int packU32(int[][] fields) {
        int raw = 0;
        int offset = 0;
        for (int[] f : fields) {
            raw = setBits(raw, offset, f[1], f[0]);
            offset += f[1];
        }
        return raw;
    }

    /** Packs {@code (value, width)} field pairs LSB-first into a 64-bit word.
     *
     * @param fields each entry is {value, width}
     * @return the packed 64-bit pattern
     */
    public static long packU64(long[][] fields) {
        long raw = 0;
        int offset = 0;
        for (long[] f : fields) {
            raw = setBits64(raw, offset, (int) f[1], f[0]);
            offset += (int) f[1];
        }
        return raw;
    }

    /** Unpacks LSB-first fields of the given widths from a 32-bit word.
     *
     * @param raw the packed bit pattern
     * @param widths the width of each field, in order
     * @return the unpacked field values, in order
     */
    public static int[] unpackU32(int raw, int[] widths) {
        int[] out = new int[widths.length];
        int offset = 0;
        for (int i = 0; i < widths.length; i++) {
            out[i] = getBits(raw, offset, widths[i]);
            offset += widths[i];
        }
        return out;
    }

    /** Unpacks LSB-first fields of the given widths from a 64-bit word.
     *
     * @param raw the packed bit pattern
     * @param widths the width of each field, in order
     * @return the unpacked field values, in order
     */
    public static long[] unpackU64(long raw, int[] widths) {
        long[] out = new long[widths.length];
        int offset = 0;
        for (int i = 0; i < widths.length; i++) {
            out[i] = getBits64(raw, offset, widths[i]);
            offset += widths[i];
        }
        return out;
    }
}
