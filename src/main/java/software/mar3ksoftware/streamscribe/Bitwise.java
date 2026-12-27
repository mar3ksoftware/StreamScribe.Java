package software.mar3ksoftware.streamscribe;

/** Single-bit and flag helpers for {@code int} and {@code long} words
 *  (mirroring .NET {@code Bitwise}). Positions outside the word throw
 *  {@link ScribeFormatException}. */
public final class Bitwise {
    private Bitwise() {
    }

    private static void checkPosition(int position, int bits) {
        if (position < 0 || position >= bits) {
            throw new ScribeFormatException("Bit position " + position
                    + " is out of range for a " + bits + "-bit value.");
        }
    }

    /** Clears one bit in a 32-bit word.
     *
     * @param value the bit pattern to clear a bit in
     * @param position the zero-based bit position to clear
     * @return value with the bit at position cleared to 0
     */
    public static int clearBit(int value, int position) {
        checkPosition(position, 32);
        return value & ~(1 << position);
    }

    /** Clears one bit in a 64-bit word.
     *
     * @param value the bit pattern to clear a bit in
     * @param position the zero-based bit position to clear
     * @return value with the bit at position cleared to 0
     */
    public static long clearBit(long value, int position) {
        checkPosition(position, 64);
        return value & ~(1L << position);
    }

    /** Sets one bit in a 32-bit word.
     *
     * @param value the bit pattern to set a bit in
     * @param position the zero-based bit position to set
     * @return value with the bit at position set to 1
     */
    public static int setBit(int value, int position) {
        checkPosition(position, 32);
        return value | (1 << position);
    }

    /** Sets one bit in a 64-bit word.
     *
     * @param value the bit pattern to set a bit in
     * @param position the zero-based bit position to set
     * @return value with the bit at position set to 1
     */
    public static long setBit(long value, int position) {
        checkPosition(position, 64);
        return value | (1L << position);
    }

    /** Tests one bit in a 32-bit word.
     *
     * @param value the bit pattern to test
     * @param position the zero-based bit position to test
     * @return true if the bit at position is 1
     */
    public static boolean isBitSet(int value, int position) {
        checkPosition(position, 32);
        return (value & (1 << position)) != 0;
    }

    /** Tests one bit in a 64-bit word.
     *
     * @param value the bit pattern to test
     * @param position the zero-based bit position to test
     * @return true if the bit at position is 1
     */
    public static boolean isBitSet(long value, int position) {
        checkPosition(position, 64);
        return (value & (1L << position)) != 0;
    }

    /** Extracts {@code amount} bits at {@code position} from a 32-bit word.
     *
     * @param value the bit pattern to extract from
     * @param position the zero-based starting bit position
     * @param amount the number of bits to extract
     * @return the unsigned value formed by the extracted bits
     */
    public static int extractValue(int value, int position, int amount) {
        checkPosition(position, 32);
        return (value >>> position) & BitPack.maskU32(amount);
    }

    /** Extracts {@code amount} bits at {@code position} from a 64-bit word.
     *
     * @param value the bit pattern to extract from
     * @param position the zero-based starting bit position
     * @param amount the number of bits to extract
     * @return the unsigned value formed by the extracted bits
     */
    public static long extractValue(long value, int position, int amount) {
        checkPosition(position, 64);
        return (value >>> position) & BitPack.maskU64(amount);
    }

    /** Inserts all bits of {@code field} at {@code position} in a 32-bit word (no masking).
     *
     * @param value the bit pattern to insert into
     * @param position the zero-based starting bit position
     * @param field the value to insert (masked to the remaining width)
     * @return value with field inserted at position
     */
    public static int insertValue(int value, int position, int field) {
        checkPosition(position, 32);
        return value | (field << position);
    }

    /** Inserts all bits of {@code field} at {@code position} in a 64-bit word (no masking).
     *
     * @param value the bit pattern to insert into
     * @param position the zero-based starting bit position
     * @param field the value to insert (masked to the remaining width)
     * @return value with field inserted at position
     */
    public static long insertValue(long value, int position, long field) {
        checkPosition(position, 64);
        return value | (field << position);
    }

    /** Inserts {@code field} masked to {@code amount} bits at {@code position} in a 32-bit word.
     *
     * @param value the bit pattern to insert into
     * @param position the zero-based starting bit position
     * @param amount the number of bits field occupies
     * @param field the value to insert
     * @return value with the low amount bits of field inserted at position
     */
    public static int insertValueMasked(int value, int position, int amount, int field) {
        checkPosition(position, 32);
        int mask = BitPack.maskU32(amount) << position;
        return (value & ~mask) | ((field << position) & mask);
    }

    /** Inserts {@code field} masked to {@code amount} bits at {@code position} in a 64-bit word.
     *
     * @param value the bit pattern to insert into
     * @param position the zero-based starting bit position
     * @param amount the number of bits field occupies
     * @param field the value to insert
     * @return value with the low amount bits of field inserted at position
     */
    public static long insertValueMasked(long value, int position, int amount, long field) {
        checkPosition(position, 64);
        long mask = BitPack.maskU64(amount) << position;
        return (value & ~mask) | ((field << position) & mask);
    }

    /** True when every flag bit is present in a 32-bit word.
     *
     * @param value the flag pattern to test
     * @param flag the flag bits to test for
     * @return true if all flag bits are set in value
     */
    public static boolean hasFlag(int value, int flag) {
        return (value & flag) == flag;
    }

    /** True when every flag bit is present in a 64-bit word.
     *
     * @param value the flag pattern to test
     * @param flag the flag bits to test for
     * @return true if all flag bits are set in value
     */
    public static boolean hasFlag(long value, long flag) {
        return (value & flag) == flag;
    }

    /** Sets all flag bits in a 32-bit word.
     *
     * @param value the flag pattern to set bits in
     * @param flag the flag bits to set
     * @return value with all flag bits set
     */
    public static int setFlag(int value, int flag) {
        return value | flag;
    }

    /** Sets all flag bits in a 64-bit word.
     *
     * @param value the flag pattern to set bits in
     * @param flag the flag bits to set
     * @return value with all flag bits set
     */
    public static long setFlag(long value, long flag) {
        return value | flag;
    }

    /** Clears all flag bits in a 32-bit word.
     *
     * @param value the flag pattern to clear bits in
     * @param flag the flag bits to clear
     * @return value with all flag bits cleared
     */
    public static int clearFlag(int value, int flag) {
        return value & ~flag;
    }

    /** Clears all flag bits in a 64-bit word.
     *
     * @param value the flag pattern to clear bits in
     * @param flag the flag bits to clear
     * @return value with all flag bits cleared
     */
    public static long clearFlag(long value, long flag) {
        return value & ~flag;
    }

    /** True when no flag bit is present in a 32-bit word.
     *
     * @param value the flag pattern to test
     * @param flag the flag bits to test for absence
     * @return true if no flag bits are set in value
     */
    public static boolean hasNoFlag(int value, int flag) {
        return (value & flag) == 0;
    }

    /** True when no flag bit is present in a 64-bit word.
     *
     * @param value the flag pattern to test
     * @param flag the flag bits to test for absence
     * @return true if no flag bits are set in value
     */
    public static boolean hasNoFlag(long value, long flag) {
        return (value & flag) == 0;
    }
}
