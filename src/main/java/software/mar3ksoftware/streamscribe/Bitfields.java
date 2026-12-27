package software.mar3ksoftware.streamscribe;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

/** Bit-packed field groups (WIRE-SPEC section 6): members sharing one order
 *  pack into a single 8/16/32/64-bit unit at their offsets, range-checked
 *  against their signedness. */
public final class Bitfields {
    private Bitfields() {
    }

    /** The scalar a bit field is packed as (enum → underlying; bool → bool).
     *
     * @param field the bit-field member definition
     * @return the scalar kind the field packs as
     */
    public static ScalarType bitfieldScalar(FieldDef field) {
        switch (field.type.kind) {
            case Scalar:
                return field.type.scalar;
            case Enum:
                return field.type.enumDef.underlying;
            default:
                return ScalarType.Int32;
        }
    }

    private static boolean isBoolField(FieldDef field) {
        return field.type.kind == TypeKind.Scalar && field.type.scalar == ScalarType.Bool;
    }

    private static boolean isSigned(ScalarType s) {
        return s == ScalarType.SByte || s == ScalarType.Int16
                || s == ScalarType.Int32 || s == ScalarType.Int64;
    }

    /** The packed unit width in bits for a group (8/16/32/64).
     *
     * @param group the same-order bit-field group
     * @return the total width of the packed unit in bits
     */
    public static int unitBits(List<FieldDef> group) {
        int maxEnd = 0;
        for (FieldDef f : group) {
            int off = f.bitOffset == null ? 0 : f.bitOffset.intValue();
            int w = f.bitWidth == null ? 0 : f.bitWidth.intValue();
            maxEnd = Math.max(maxEnd, off + w);
        }
        if (maxEnd <= 8) {
            return 8;
        }
        if (maxEnd <= 16) {
            return 16;
        }
        if (maxEnd <= 32) {
            return 32;
        }
        return 64;
    }

    /** Packs a group of same-order bit fields into one unit and writes it.
     *
     * @param writer the writer to pack into
     * @param group the same-order bit-field group
     * @param row the model row holding the field values
     * @param model the owning model definition
     */
    public static void writeBitGroup(WireWriter writer, List<FieldDef> group,
                                     Map<String, Object> row, ModelDef model) {
        Endian endian = TypeResolution.resolveEndian(group.get(0).type, model);
        long unit = 0;
        for (FieldDef field : group) {
            int width = field.bitWidth == null ? 0 : field.bitWidth.intValue();
            int offset = field.bitOffset == null ? 0 : field.bitOffset.intValue();
            Object value = row == null ? null : row.get(field.name);
            BigInteger raw;
            if (isBoolField(field)) {
                if (value instanceof Boolean) {
                    raw = ((Boolean) value).booleanValue() ? BigInteger.ONE : BigInteger.ZERO;
                } else {
                    BigInteger b = Primitives.valueToBigInteger(value);
                    raw = b == null ? BigInteger.ZERO : b;
                }
            } else {
                ScalarType scalar = bitfieldScalar(field);
                BigInteger r = Primitives.valueToBigInteger(value);
                if (r == null) {
                    throw new ScribeFormatException(
                            "Bit field '" + field.name + "' requires an integral value.");
                }
                if (scalar.isIntegral() && isSigned(scalar)) {
                    BigInteger min = BigInteger.ONE.shiftLeft(width - 1).negate();
                    BigInteger max = BigInteger.ONE.shiftLeft(width - 1).subtract(BigInteger.ONE);
                    if (r.compareTo(min) < 0 || r.compareTo(max) > 0) {
                        throw new ScribeFormatException("Bit field '" + field.name + "' value " + r
                                + " does not fit in " + width + " signed bit(s).");
                    }
                } else {
                    BigInteger max = width >= 128 ? null
                            : BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE);
                    if (r.signum() < 0 || (max != null && r.compareTo(max) > 0)) {
                        throw new ScribeFormatException("Bit field '" + field.name + "' value " + r
                                + " does not fit in " + width + " unsigned bit(s).");
                    }
                }
                raw = r;
            }
            long mask = width >= 64 ? -1L : ((1L << width) - 1L);
            unit |= (raw.longValue() & mask) << offset;
        }
        switch (unitBits(group)) {
            case 8:
                writer.writeU8((int) unit);
                break;
            case 16:
                writer.writeU16((int) unit, endian);
                break;
            case 32:
                writer.writeU32(unit, endian);
                break;
            default:
                writer.writeU64(unit, endian);
                break;
        }
    }

    /** Reads one packed unit and distributes its members into {@code row}
 *
 * @param reader the reader to unpack from
 * @param group the same-order bit-field group
 * @param model the owning model definition
 * @param row the row to fill with the unpacked values
     *  (sign-extending signed members). */
    public static void readBitGroup(WireReader reader, List<FieldDef> group,
                                    ModelDef model, Map<String, Object> row) {
        Endian endian = TypeResolution.resolveEndian(group.get(0).type, model);
        long unit;
        switch (unitBits(group)) {
            case 8:
                unit = reader.readU8();
                break;
            case 16:
                unit = reader.readU16(endian);
                break;
            case 32:
                unit = reader.readU32(endian);
                break;
            default:
                unit = reader.readU64(endian);
                break;
        }
        for (FieldDef field : group) {
            int width = field.bitWidth == null ? 0 : field.bitWidth.intValue();
            int offset = field.bitOffset == null ? 0 : field.bitOffset.intValue();
            long mask = width >= 64 ? -1L : ((1L << width) - 1L);
            BigInteger raw = BigInteger.valueOf(unit >>> offset & mask);
            ScalarType scalar = bitfieldScalar(field);
            if (!isBoolField(field) && isSigned(scalar) && width >= 1
                    && raw.compareTo(BigInteger.ONE.shiftLeft(width - 1)) >= 0) {
                raw = raw.subtract(BigInteger.ONE.shiftLeft(width));
            }
            Object value;
            if (isBoolField(field)) {
                value = Boolean.valueOf(raw.signum() != 0);
            } else {
                switch (scalar) {
                    case Byte:
                        // Unsigned: canonical Integer 0..255 (see Primitives).
                        value = Integer.valueOf(raw.intValue());
                        break;
                    case SByte:
                        value = Byte.valueOf(raw.byteValue());
                        break;
                    case Int16:
                        value = Short.valueOf(raw.shortValue());
                        break;
                    case UInt16:
                        value = Integer.valueOf(raw.intValue());
                        break;
                    case UInt32:
                        value = Long.valueOf(raw.longValue());
                        break;
                    case UInt64:
                        value = raw;
                        break;
                    default:
                        value = Long.valueOf(raw.longValue());
                        break;
                }
            }
            row.put(field.name, value);
        }
    }

    /** Validates a bit-field member's offset/width and option combination.
     *
     * @param field the bit-field member to validate
     * @param modelName the owning model name (for error messages)
     */
    public static void validateBitField(FieldDef field, String modelName) {
        int width = field.bitWidth == null ? 0 : field.bitWidth.intValue();
        int offset = field.bitOffset == null ? 0 : field.bitOffset.intValue();
        if (width < 1 || offset + width > 64) {
            throw new ScribeFormatException("Bit field '" + field.name + "' in model '" + modelName
                    + "' has invalid offset/width (" + offset + "+" + width + ").");
        }
        if (isBoolField(field) && width != 1) {
            throw new ScribeFormatException("Bit field '" + field.name + "' in model '" + modelName
                    + "': bool bit fields are exactly 1 bit.");
        }
        if (field.optional || field.countFrom != null || field.when != null || field.padAfter != 0) {
            throw new ScribeFormatException("Bit field '" + field.name + "' in model '" + modelName
                    + "' takes no optional/CountFrom/When/PadAfter options.");
        }
    }
}
