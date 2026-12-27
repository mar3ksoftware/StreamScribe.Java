package software.mar3ksoftware.streamscribe;

/** An IEEE 754 binary16 (half float) value, held as its raw 16 bits.
 *  Conversions are exact for all finite values in range and
 *  round-to-nearest-even otherwise (subnormals, infinities and NaN handled
 *  per the manual conversion in {@link Float16Util}). */
public final class Float16 {
    /** The raw binary16 bits. */
    public final short bits;

    /** Creates a half float from raw bits.
     *
     * @param bits the raw half-precision bits
     */
    public Float16(short bits) {
        this.bits = bits;
    }

    /** Creates a half float from raw bits.
     *
     * @param bits the raw half-precision bits
     * @return a Float16 wrapping bits
     */
    public static Float16 fromBits(int bits) {
        return new Float16((short) bits);
    }

    /** Converts a float to the nearest half float.
     *
     * @param value the float value to convert
     * @return the closest half-precision value
     */
    public static Float16 fromFloat(float value) {
        return new Float16(Float16Util.f32ToF16Bits(value));
    }

    /** Converts a double to the nearest half float (via float, like the
 *
 * @param value the double value to convert
 * @return the closest half-precision value
     *  other ports). */
    public static Float16 fromDouble(double value) {
        return new Float16(Float16Util.f32ToF16Bits((float) value));
    }

    /** The nearest float value.
     *
     * @return the value widened to float
     */
    public float toFloat() {
        return Float16Util.f16BitsToF32(this.bits);
    }

    /** The nearest double value (exact: every half is representable).
     *
     * @return the value widened to double
     */
    public double toDouble() {
        return (double) Float16Util.f16BitsToF32(this.bits);
    }

    @Override
    /**
     * Compares by bit pattern.
     *
     * @param other the object to compare with
     * @return true if other is a Float16 with identical bits
     */
    public boolean equals(Object other) {
        return other instanceof Float16 && ((Float16) other).bits == this.bits;
    }

    @Override
    /**
     * Hashes the bit pattern.
     *
     * @return a hash code derived from the bits
     */
    public int hashCode() {
        return Short.valueOf(this.bits).hashCode();
    }

    @Override
    /**
     * The value as text.
     *
     * @return the text form of the value
     */
    public String toString() {
        return Float16Util.f16BitsToF32(this.bits) + " (f16 0x"
                + Integer.toHexString(this.bits & 0xffff) + ")";
    }
}
