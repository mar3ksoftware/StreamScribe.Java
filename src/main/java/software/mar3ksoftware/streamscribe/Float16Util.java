package software.mar3ksoftware.streamscribe;

/** Manual IEEE 754 binary16 conversions (Java 11 has no {@code java.lang.Float16}).
 *  Transliterated from the Rust/Go ports: exact for finite in-range values,
 *  round-to-nearest-even elsewhere. */
public final class Float16Util {
    private Float16Util() {
    }

    /** Converts f32 bits to binary16 bits.
     *
     * @param value the float value to convert
     * @return the half-precision bit pattern
     */
    public static short f32ToF16Bits(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >> 16) & 0x8000;
        int exp = (bits >> 23) & 0xff;
        int mant = bits & 0x007fffff;

        if (exp == 0xff) {
            if (mant != 0) {
                return (short) (sign | 0x7e00); // quiet NaN
            }
            return (short) (sign | 0x7c00); // inf
        }

        int e = exp - 127 + 15; // biased half exponent
        if (e >= 31) {
            return (short) (sign | 0x7c00); // overflow → inf
        }
        if (e <= 0) {
            if (e < -10) {
                return (short) sign; // underflow to zero
            }
            int m = mant | 0x00800000;
            int shift = 14 - e; // 14..24
            int halfMant = roundShift(m, shift);
            return (short) (sign | halfMant);
        }
        int rounded = roundShift(mant, 13);
        int out = sign | (((e & 0x1f) << 10));
        if ((rounded & 0x0400) != 0) {
            out += 0x0400;
            return (short) ((out & 0x7fff) | sign);
        }
        return (short) (out | (rounded & 0x03ff));
    }

    /** Arithmetic right shift with round-to-nearest-even of the discarded bits. */
    private static int roundShift(int value, int shift) {
        if (shift == 0) {
            return value;
        }
        int kept = value >>> shift;
        int discarded = value & ((1 << shift) - 1);
        int halfway = 1 << (shift - 1);
        if (discarded > halfway || (discarded == halfway && (kept & 1) == 1)) {
            return kept + 1;
        }
        return kept;
    }

    /** Converts binary16 bits to the nearest f32.
     *
     * @param bits the half-precision bit pattern
     * @return the widened float value
     */
    public static float f16BitsToF32(short bits) {
        int sign = (bits & 0x8000) << 16;
        int exp = (bits >> 10) & 0x1f;
        int mant = bits & 0x03ff;
        int outBits;
        if (exp == 31) {
            outBits = sign | (0xff << 23) | (mant << 13);
        } else if (exp == 0) {
            if (mant == 0) {
                outBits = sign;
            } else {
                int e = -1;
                int m = mant;
                while ((m & 0x0400) == 0) {
                    m <<= 1;
                    e -= 1;
                }
                m &= ~0x0400;
                int biased = e + 114; // subnormal step is 2^-24, so unbiased exponent = e - 13
                outBits = sign | (biased << 23) | (m << 13);
            }
        } else {
            outBits = sign | ((exp + 112) << 23) | (mant << 13);
        }
        return Float.intBitsToFloat(outBits);
    }
}
