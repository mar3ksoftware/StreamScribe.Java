package software.mar3ksoftware.streamscribe;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Append-only binary writer: every primitive of the wire format (WIRE-SPEC
 *  sections 2-5) plus GUID/decimal/date-time words and length-prefixed
 *  strings/blobs. Multi-byte values take an explicit {@link Endian} (the
 *  {@code *Native} spellings use the host byte order). */
public final class WireWriter {
    private final ByteArrayOutputStream buf;

    /** Creates an empty writer. */
    public WireWriter() {
        this.buf = new ByteArrayOutputStream(256);
    }

    /** Creates a writer with the given initial capacity hint. */
    public WireWriter(int capacity) {
        this.buf = new ByteArrayOutputStream(Math.max(16, capacity));
    }

    /** Bytes written so far. */
    public int position() {
        return this.buf.size();
    }

    /** True when nothing has been written. */
    public boolean isEmpty() {
        return this.buf.size() == 0;
    }

    /** A copy of everything written so far. */
    public byte[] toBytes() {
        return this.buf.toByteArray();
    }

    /** Resets the writer to empty. */
    public void clear() {
        this.buf.reset();
    }

    /** Appends raw bytes. */
    public void writeBytes(byte[] bytes) {
        this.buf.write(bytes, 0, bytes.length);
    }

    /** Appends one byte (low 8 bits). */
    public void writeU8(int v) {
        this.buf.write(v & 0xff);
    }

    /** Appends one byte. */
    public void writeI8(int v) {
        this.buf.write(v & 0xff);
    }

    /** Appends a boolean as one byte (0 or 1). */
    public void writeBool(boolean v) {
        this.buf.write(v ? 1 : 0);
    }

    void pushU16(int v, Endian e) {
        if (e == Endian.Little) {
            this.buf.write(v & 0xff);
            this.buf.write((v >> 8) & 0xff);
        } else {
            this.buf.write((v >> 8) & 0xff);
            this.buf.write(v & 0xff);
        }
    }

    void pushU32(long v, Endian e) {
        if (e == Endian.Little) {
            this.buf.write((int) v & 0xff);
            this.buf.write(((int) v >> 8) & 0xff);
            this.buf.write(((int) v >> 16) & 0xff);
            this.buf.write(((int) v >> 24) & 0xff);
        } else {
            this.buf.write(((int) v >> 24) & 0xff);
            this.buf.write(((int) v >> 16) & 0xff);
            this.buf.write(((int) v >> 8) & 0xff);
            this.buf.write((int) v & 0xff);
        }
    }

    void pushU64(long v, Endian e) {
        if (e == Endian.Little) {
            for (int i = 0; i < 8; i++) {
                this.buf.write(((int) (v >> (8 * i))) & 0xff);
            }
        } else {
            for (int i = 7; i >= 0; i--) {
                this.buf.write(((int) (v >> (8 * i))) & 0xff);
            }
        }
    }

    /** Writes an unsigned 16-bit value. */
    public void writeU16(int v, Endian e) {
        pushU16(v, e);
    }

    /** Writes a signed 16-bit value. */
    public void writeI16(int v, Endian e) {
        pushU16(v, e);
    }

    /** Writes an unsigned 32-bit value (low 32 bits). */
    public void writeU32(long v, Endian e) {
        pushU32(v, e);
    }

    /** Writes a signed 32-bit value. */
    public void writeI32(int v, Endian e) {
        pushU32(v, e);
    }

    /** Writes an unsigned 64-bit value (raw bits). */
    public void writeU64(long v, Endian e) {
        pushU64(v, e);
    }

    /** Writes a signed 64-bit value. */
    public void writeI64(long v, Endian e) {
        pushU64(v, e);
    }

    /** Writes an IEEE binary32 value. */
    public void writeF32(float v, Endian e) {
        pushU32(Float.floatToRawIntBits(v), e);
    }

    /** Writes an IEEE binary64 value. */
    public void writeF64(double v, Endian e) {
        pushU64(Double.doubleToRawLongBits(v), e);
    }

    /** Writes an IEEE binary16 value (nearest, round-to-nearest-even). */
    public void writeF16(float v, Endian e) {
        pushU16(Float16Util.f32ToF16Bits(v), e);
    }

    /** Writes raw binary16 bits. */
    public void writeF16Bits(int bits, Endian e) {
        pushU16(bits, e);
    }

    /** Writes a UTF-16 code unit. */
    public void writeChar(int v, Endian e) {
        pushU16(v, e);
    }

    private Endian nativeEndian() {
        return ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN ? Endian.Big : Endian.Little;
    }

    /** Writes an unsigned 16-bit value in host byte order. */
    public void writeU16Native(int v) {
        pushU16(v, nativeEndian());
    }

    /** Writes an unsigned 32-bit value in host byte order. */
    public void writeU32Native(long v) {
        pushU32(v, nativeEndian());
    }

    /** Writes an unsigned 64-bit value in host byte order. */
    public void writeU64Native(long v) {
        pushU64(v, nativeEndian());
    }

    /** Writes a signed 32-bit value in host byte order. */
    public void writeI32Native(int v) {
        pushU32(v, nativeEndian());
    }

    /** Writes a signed 64-bit value in host byte order. */
    public void writeI64Native(long v) {
        pushU64(v, nativeEndian());
    }

    /** Writes an unsigned 24-bit value (3 bytes). */
    public void writeUint24(long v, Endian e) {
        if (e == Endian.Little) {
            this.buf.write((int) v & 0xff);
            this.buf.write(((int) v >> 8) & 0xff);
            this.buf.write(((int) v >> 16) & 0xff);
        } else {
            this.buf.write(((int) v >> 16) & 0xff);
            this.buf.write(((int) v >> 8) & 0xff);
            this.buf.write((int) v & 0xff);
        }
    }

    /** Writes a signed 24-bit value (3 bytes, two's complement low bits). */
    public void writeInt24(int v, Endian e) {
        writeUint24(v & 0xffffffL, e);
    }

    /** Writes an unsigned 48-bit value (6 bytes). */
    public void writeUint48(long v, Endian e) {
        if (e == Endian.Little) {
            for (int i = 0; i < 6; i++) {
                this.buf.write(((int) (v >> (8 * i))) & 0xff);
            }
        } else {
            for (int i = 5; i >= 0; i--) {
                this.buf.write(((int) (v >> (8 * i))) & 0xff);
            }
        }
    }

    /** Writes a signed 48-bit value (6 bytes, two's complement low bits). */
    public void writeInt48(long v, Endian e) {
        writeUint48(v, e);
    }

    /** Writes a variable-length unsigned 32-bit value (7-bit groups). */
    public void writeVarUint32(long v) {
        long x = v & 0xffffffffL;
        while (true) {
            if (x < 0x80) {
                this.buf.write((int) x);
                return;
            }
            this.buf.write(((int) x & 0x7f) | 0x80);
            x >>>= 7;
        }
    }

    /** Writes a variable-length unsigned 64-bit value (7-bit groups). */
    public void writeVarUint64(long v) {
        long x = v;
        while (true) {
            if ((x & ~0x7fL) == 0) {
                this.buf.write((int) x & 0x7f);
                return;
            }
            this.buf.write(((int) x & 0x7f) | 0x80);
            x >>>= 7;
        }
    }

    /** Writes a .NET 7-bit-encoded signed 32-bit value. */
    public void writeVarInt32(int v) {
        writeVarUint32(v & 0xffffffffL);
    }

    /** Writes a .NET 7-bit-encoded signed 64-bit value. */
    public void writeVarInt64(long v) {
        writeVarUint64(v);
    }

    /** Writes a length prefix for {@code len} in the given framing/endian. */
    public void writeLengthPrefix(long len, ScribeLengthPrefix prefix, Endian e) {
        switch (prefix) {
            case VarUInt32:
                writeVarUint32(len);
                break;
            case U8:
                if (len > 255) {
                    throw new ScribeFormatException(
                            "Length " + len + " exceeds the maximum of 255 for a U8 length prefix.");
                }
                this.buf.write((int) len);
                break;
            case U16:
                if (len > 65535) {
                    throw new ScribeFormatException(
                            "Length " + len + " exceeds the maximum of 65535 for a U16 length prefix.");
                }
                pushU16((int) len, e);
                break;
            case U32:
                pushU32(len, e);
                break;
            case None:
                break;
            default:
                break;
        }
    }

    /** Writes a GUID in .NET wire byte order. */
    public void writeGuid(ScribeGuid v) {
        writeBytes(v.asBytes());
    }

    /** Writes a .NET decimal (lo, mid, hi, flags — always little-endian words). */
    public void writeDecimal(BigDecimal v) {
        long[] bits = ScribeDecimal.toBits(v);
        for (int i = 0; i < 4; i++) {
            pushU32(bits[i], Endian.Little);
        }
    }

    /** Writes DateTime ticks (int64) in the given byte order. */
    public void writeDateTimeTicks(long ticks, Endian e) {
        pushU64(ticks, e);
    }

    /** Writes a DateTimeOffset: clock ticks (int64) then offset minutes
     *  (int16), both in the given byte order. */
    public void writeDateTimeOffset(ScribeDateTimeOffset dto, Endian e) {
        pushU64(dto.clockTicks(), e);
        pushU16(dto.offsetMinutes, e);
    }

    /** Writes {@code count} zero bytes of padding. */
    public void writePadding(int count) {
        for (int i = 0; i < count; i++) {
            this.buf.write(0);
        }
    }

    /** Encodes and writes a prefixed string. */
    public void writeString(String s, ScribeTextEncoding encoding, ScribeLengthPrefix prefix, Endian e) {
        byte[] payload = TextCodec.encodeString(s, encoding, e);
        writeLengthPrefix(payload.length, prefix, e);
        writeBytes(payload);
    }

    /** Writes a prefixed byte blob. */
    public void writeBlob(byte[] bytes, ScribeLengthPrefix prefix, Endian e) {
        writeLengthPrefix(bytes.length, prefix, e);
        writeBytes(bytes);
    }

    /** Writes a UTF-8 string with a U8 length prefix (cap 255). */
    public void writeStringU8(String s) {
        byte[] payload = s.getBytes(StandardCharsets.UTF_8);
        if (payload.length > 255) {
            throw new ScribeFormatException(
                    "UTF-8 payload is " + payload.length + " bytes, exceeds U8 max 255.");
        }
        this.buf.write(payload.length);
        writeBytes(payload);
    }

    /** Writes a UTF-8 string with a U16-LE length prefix. */
    public void writeStringU16(String s) {
        byte[] payload = s.getBytes(StandardCharsets.UTF_8);
        if (payload.length > 65535) {
            throw new ScribeFormatException(
                    "UTF-8 payload is " + payload.length + " bytes, exceeds U16 max.");
        }
        pushU16(payload.length, Endian.Little);
        writeBytes(payload);
    }

    /** Writes a UTF-8 string with a U32-LE length prefix. */
    public void writeStringU32(String s) {
        byte[] payload = s.getBytes(StandardCharsets.UTF_8);
        pushU32(payload.length, Endian.Little);
        writeBytes(payload);
    }

    /** CRC-32 (IEEE) over everything written so far. */
    public long crc32() {
        return Crc32.crc32(this.buf.toByteArray());
    }

    /** CRC-32C (Castagnoli) over everything written so far. */
    public long crc32c() {
        return Crc32.crc32c(this.buf.toByteArray());
    }
}
