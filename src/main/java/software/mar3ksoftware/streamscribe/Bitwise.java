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

    /** Clears one bit in a 32-bit word. */
    public static int clearBit(int value, int position) {
        checkPosition(position, 32);
        return value & ~(1 << position);
    }

    /** Clears one bit in a 64-bit word. */
    public static long clearBit(long value, int position) {
        checkPosition(position, 64);
        return value & ~(1L << position);
    }

    /** Sets one bit in a 32-bit word. */
    public static int setBit(int value, int position) {
        checkPosition(position, 32);
        return value | (1 << position);
    }

    /** Sets one bit in a 64-bit word. */
    public static long setBit(long value, int position) {
        checkPosition(position, 64);
        return value | (1L << position);
    }

    /** Tests one bit in a 32-bit word. */
    public static boolean isBitSet(int value, int position) {
        checkPosition(position, 32);
        return (value & (1 << position)) != 0;
    }

    /** Tests one bit in a 64-bit word. */
    public static boolean isBitSet(long value, int position) {
        checkPosition(position, 64);
        return (value & (1L << position)) != 0;
    }

    /** Extracts {@code amount} bits at {@code position} from a 32-bit word. */
    public static int extractValue(int value, int position, int amount) {
        checkPosition(position, 32);
        return (value >>> position) & BitPack.maskU32(amount);
    }

    /** Extracts {@code amount} bits at {@code position} from a 64-bit word. */
    public static long extractValue(long value, int position, int amount) {
        checkPosition(position, 64);
        return (value >>> position) & BitPack.maskU64(amount);
    }

    /** Inserts all bits of {@code field} at {@code position} in a 32-bit word (no masking). */
    public static int insertValue(int value, int position, int field) {
        checkPosition(position, 32);
        return value | (field << position);
    }

    /** Inserts all bits of {@code field} at {@code position} in a 64-bit word (no masking). */
    public static long insertValue(long value, int position, long field) {
        checkPosition(position, 64);
        return value | (field << position);
    }

    /** Inserts {@code field} masked to {@code amount} bits at {@code position} in a 32-bit word. */
    public static int insertValueMasked(int value, int position, int amount, int field) {
        checkPosition(position, 32);
        int mask = BitPack.maskU32(amount) << position;
        return (value & ~mask) | ((field << position) & mask);
    }

    /** Inserts {@code field} masked to {@code amount} bits at {@code position} in a 64-bit word. */
    public static long insertValueMasked(long value, int position, int amount, long field) {
        checkPosition(position, 64);
        long mask = BitPack.maskU64(amount) << position;
        return (value & ~mask) | ((field << position) & mask);
    }

    /** True when every flag bit is present in a 32-bit word. */
    public static boolean hasFlag(int value, int flag) {
        return (value & flag) == flag;
    }

    /** True when every flag bit is present in a 64-bit word. */
    public static boolean hasFlag(long value, long flag) {
        return (value & flag) == flag;
    }

    /** Sets all flag bits in a 32-bit word. */
    public static int setFlag(int value, int flag) {
        return value | flag;
    }

    /** Sets all flag bits in a 64-bit word. */
    public static long setFlag(long value, long flag) {
        return value | flag;
    }

    /** Clears all flag bits in a 32-bit word. */
    public static int clearFlag(int value, int flag) {
        return value & ~flag;
    }

    /** Clears all flag bits in a 64-bit word. */
    public static long clearFlag(long value, long flag) {
        return value & ~flag;
    }

    /** True when no flag bit is present in a 32-bit word. */
    public static boolean hasNoFlag(int value, int flag) {
        return (value & flag) == 0;
    }

    /** True when no flag bit is present in a 64-bit word. */
    public static boolean hasNoFlag(long value, long flag) {
        return (value & flag) == 0;
    }
}
