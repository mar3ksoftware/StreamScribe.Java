package software.mar3ksoftware.streamscribe;

/** An IEEE 754 binary16 (half float) value, held as its raw 16 bits.
 *  Conversions are exact for all finite values in range and
 *  round-to-nearest-even otherwise (subnormals, infinities and NaN handled
 *  per the manual conversion in {@link Float16Util}). */
public final class Float16 {
    /** The raw binary16 bits. */
    public final short bits;

    /** Creates a half float from raw bits. */
    public Float16(short bits) {
        this.bits = bits;
    }

    /** Creates a half float from raw bits. */
    public static Float16 fromBits(int bits) {
        return new Float16((short) bits);
    }

    /** Converts a float to the nearest half float. */
    public static Float16 fromFloat(float value) {
        return new Float16(Float16Util.f32ToF16Bits(value));
    }

    /** Converts a double to the nearest half float (via float, like the
     *  other ports). */
    public static Float16 fromDouble(double value) {
        return new Float16(Float16Util.f32ToF16Bits((float) value));
    }

    /** The nearest float value. */
    public float toFloat() {
        return Float16Util.f16BitsToF32(this.bits);
    }

    /** The nearest double value (exact: every half is representable). */
    public double toDouble() {
        return (double) Float16Util.f16BitsToF32(this.bits);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Float16 && ((Float16) other).bits == this.bits;
    }

    @Override
    public int hashCode() {
        return Short.valueOf(this.bits).hashCode();
    }

    @Override
    public String toString() {
        return Float16Util.f16BitsToF32(this.bits) + " (f16 0x"
                + Integer.toHexString(this.bits & 0xffff) + ")";
    }
}
