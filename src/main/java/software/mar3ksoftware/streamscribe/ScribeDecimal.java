package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Conversions for the .NET {@code decimal} wire type: a 96-bit unsigned
 *  mantissa scaled by 10^-scale (scale 0-28) with a sign flag — exactly the
 *  four 32-bit words the writer emits ({@code lo, mid, hi, flags}; flags:
 *  sign at bit 31, scale in bits 16-23). Values ride in rows as
 *  {@link BigDecimal}; this class converts. */
public final class ScribeDecimal {
    /** Largest mantissa (2^96 - 1). */
    public static final BigInteger MAX_MANTISSA = BigInteger.ONE.shiftLeft(96).subtract(BigInteger.ONE);

    private ScribeDecimal() {
    }

    /** Builds a decimal from the four wire words.
     *
     * @param lo the low 32 bits of the mantissa
     * @param mid the middle 32 bits of the mantissa
     * @param hi the high 32 bits of the mantissa
     * @param flags the sign/scale flag word
     * @return the decimal value
     */
    public static BigDecimal fromBits(long lo, long mid, long hi, long flags) {
        BigInteger mantissa = BigInteger.valueOf(lo & 0xffffffffL)
                .add(BigInteger.valueOf(mid & 0xffffffffL).shiftLeft(32))
                .add(BigInteger.valueOf(hi & 0xffffffffL).shiftLeft(64));
        int scale = (int) ((flags >> 16) & 0xff);
        BigDecimal value = new BigDecimal(mantissa, scale);
        if ((flags & 0x80000000L) != 0 && mantissa.signum() != 0) {
            value = value.negate();
        }
        return value;
    }

    /** The four wire words ({@code lo, mid, hi, flags}) for a value, rounding
     *  half-even to scale 28 when the value carries excess precision (like
     *
     * @param value the decimal value to decompose
     * @return {lo, mid, hi, flags}
     *  a .NET decimal conversion). */
    public static long[] toBits(BigDecimal value) {
        // Guard the exponent before any 10^n work: a hostile "1e999999999"
        // would otherwise try to materialize a billion-digit integer.
        if (value.scale() > 1000000 || value.scale() < -1000000) {
            throw new ScribeFormatException("decimal value out of range: '" + value.toString() + "'");
        }
        BigDecimal v = value;
        if (v.scale() > 28) {
            v = v.setScale(28, RoundingMode.HALF_EVEN);
        }
        BigInteger mantissa = v.unscaledValue().abs();
        int scale = v.scale();
        if (scale < 0) {
            mantissa = mantissa.multiply(BigInteger.TEN.pow(-scale));
            scale = 0;
        }
        if (mantissa.compareTo(MAX_MANTISSA) > 0) {
            throw new ScribeFormatException("decimal value out of range: '" + value.toPlainString() + "'");
        }
        long lo = mantissa.longValue() & 0xffffffffL;
        long mid = mantissa.shiftRight(32).longValue() & 0xffffffffL;
        long hi = mantissa.shiftRight(64).longValue() & 0xffffffffL;
        long flags = ((long) scale << 16) | (v.signum() < 0 && mantissa.signum() != 0 ? 0x80000000L : 0L);
        return new long[] { lo, mid, hi, flags };
    }

    /** Parses a decimal string such as {@code "123.450"}, {@code "-0.001"} or
     *  {@code "1.2e3"}, applying .NET range/scale rules (trailing scale is
     *
     * @param text the decimal text to parse
     * @return the parsed decimal value
     *  preserved: {@code "1.230"} keeps scale 3). */
    public static BigDecimal parse(String text) {
        if (text == null) {
            throw new ScribeFormatException("cannot parse empty decimal string");
        }
        String s = text.trim();
        if (s.isEmpty()) {
            throw new ScribeFormatException("cannot parse empty decimal string");
        }
        if (s.endsWith(".")) {
            s = s + "0";
        }
        BigDecimal value;
        try {
            value = new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw new ScribeFormatException("invalid decimal string '" + text + "'");
        }
        long[] bits = toBits(value);
        return fromBits(bits[0], bits[1], bits[2], bits[3]);
    }
}
