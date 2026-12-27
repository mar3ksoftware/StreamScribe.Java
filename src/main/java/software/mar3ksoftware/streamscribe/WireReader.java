package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Cursor-based binary reader over an in-memory byte array: every primitive
 *  of the wire format (WIRE-SPEC sections 2-5) plus GUID/decimal/date-time
 *  words and length-prefixed strings/blobs. Prefixed lengths are checked
 *  against {@code maxArrayLength} (default 1,000,000). Multi-byte values take
 *  an explicit {@link Endian}. */
public final class WireReader {
    private final byte[] bytes;
    private int pos;
    private int maxArrayLength;

    /** Creates a reader over a copy of {@code bytes} with default caps.
     * @param bytes the input bytes to read from (copied; null reads as empty)
     */
    public WireReader(byte[] bytes) {
        this(bytes, ScribeOptions.DEFAULT_MAX_ARRAY_LENGTH);
    }

    /** Creates a reader with an explicit length cap.
     * @param bytes the input bytes to read from (copied; null reads as empty)
     * @param maxArrayLength the maximum prefixed length/count accepted
     */
    public WireReader(byte[] bytes, int maxArrayLength) {
        this.bytes = bytes == null ? new byte[0] : bytes.clone();
        this.pos = 0;
        this.maxArrayLength = maxArrayLength;
    }

    /** Sets the prefixed-length cap.
     * @param maxArrayLength the new prefixed-length cap
     */
    public void setMaxArrayLength(int maxArrayLength) {
        this.maxArrayLength = maxArrayLength;
    }

    /** The prefixed-length cap.
     * @return the current prefixed-length cap
     */
    public int getMaxArrayLength() {
        return this.maxArrayLength;
    }

    /** Current read position.
     * @return the current read position (byte offset)
     */
    public int position() {
        return this.pos;
    }

    /** Absolute cursor set.
     * @param pos the absolute byte offset to move the cursor to
     */
    public void setPosition(int pos) {
        if (pos < 0 || pos > this.bytes.length) {
            throw new PointerOverflowException(
                    "Index " + pos + " is outside the stream (length " + this.bytes.length + ").");
        }
        this.pos = pos;
    }

    /** Relative cursor move (negative moves backward).
     * @param delta the signed byte offset to move by (negative moves backward)
     */
    public void moveBy(int delta) {
        long next = (long) this.pos + delta;
        if (next < 0 || next > this.bytes.length) {
            throw new PointerOverflowException(
                    "Index " + next + " is outside the stream (length " + this.bytes.length + ").");
        }
        this.pos = (int) next;
    }

    /** Total input length.
     * @return the total input length in bytes
     */
    public int length() {
        return this.bytes.length;
    }

    /** Whether the input is empty.
     * @return true if the input is empty
     */
    public boolean isEmpty() {
        return this.bytes.length == 0;
    }

    /** Bytes not yet consumed.
     * @return the number of bytes not yet consumed
     */
    public int remaining() {
        return this.bytes.length - this.pos;
    }

    /** True when the cursor is at the end.
     * @return true if the cursor is at the end of the input
     */
    public boolean atEnd() {
        return this.pos >= this.bytes.length;
    }

    /** The whole input (a copy).
     * @return a copy of the entire input
     */
    public byte[] toBytes() {
        return this.bytes.clone();
    }

    /** The unconsumed suffix (a copy).
     * @return all bytes from the cursor to the end
     */
    public byte[] remainingBytes() {
        return Arrays.copyOfRange(this.bytes, this.pos, this.bytes.length);
    }

    /** The byte at an absolute index.
     * @param index the absolute byte index to peek at
     * @return the byte at the given absolute index
     */
    public byte byteAt(int index) {
        if (index < 0 || index >= this.bytes.length) {
            throw new PointerOverflowException(
                    "Index " + index + " is outside the stream (length " + this.bytes.length + ").");
        }
        return this.bytes[index];
    }

    private void need(int count) {
        if (count > remaining()) {
            throw new ScribeTruncatedInputException("Cannot read " + count + " bytes at position "
                    + this.pos + " (got " + remaining() + ").");
        }
    }

    /** Reads {@code count} bytes (a copy); truncated input throws.
     * @param count the number of bytes to read
     * @return the bytes read, in order
     */
    public byte[] readBytes(int count) {
        if (count < 0) {
            throw new ScribeFormatException("Invalid byte count " + count + ".");
        }
        need(count);
        byte[] out = Arrays.copyOfRange(this.bytes, this.pos, this.pos + count);
        this.pos += count;
        return out;
    }

    /** Reads {@code count} bytes; returns {@code null} (cursor unchanged) if short.
     * @param count the number of bytes to read
     * @return the bytes read, or null if fewer than count bytes remain
     */
    public byte[] tryReadBytes(int count) {
        if (count < 0) {
            throw new ScribeFormatException("Invalid byte count " + count + ".");
        }
        if (count > remaining()) {
            return null;
        }
        return readBytes(count);
    }

    /** Reads exactly {@code dest.length} bytes into {@code dest}; truncated
 *
 * @param dest the destination array to fill
     *  input throws (mirrors the strict .NET read). */
    public void readExactlyInto(byte[] dest) {
        int got = Math.min(remaining(), dest.length);
        if (got < dest.length) {
            throw new ScribeTruncatedInputException("Cannot read " + dest.length + " bytes at position "
                    + this.pos + " (got " + got + ").");
        }
        System.arraycopy(this.bytes, this.pos, dest, 0, dest.length);
        this.pos += dest.length;
    }

    /** Skips bytes without copying.
     * @param count the number of bytes to skip
     */
    public void skip(int count) {
        need(count);
        this.pos += count;
    }

    /** Aligns the cursor up to a multiple of {@code alignment} (from buffer start).
     * @param alignment the alignment boundary in bytes
     */
    public void align(int alignment) {
        if (alignment == 0) {
            return;
        }
        int rem = this.pos % alignment;
        if (rem != 0) {
            this.pos = Math.min(this.pos + (alignment - rem), this.bytes.length);
        }
    }

    /** Reads one byte (unsigned).
     * @return the unsigned byte read (0-255)
     */
    public int readU8() {
        need(1);
        return this.bytes[this.pos++] & 0xff;
    }

    /** Reads one signed byte.
     * @return the signed byte read
     */
    public byte readI8() {
        need(1);
        return this.bytes[this.pos++];
    }

    /** Reads one byte if available, else {@code null} (cursor unchanged).
     * @return the unsigned byte read, or null at end of input
     */
    public Integer tryReadU8() {
        if (remaining() < 1) {
            return null;
        }
        return Integer.valueOf(readU8());
    }

    /** Reads a boolean byte (non-zero is true).
     * @return the boolean read (any nonzero byte is true)
     */
    public boolean readBool() {
        return readU8() != 0;
    }

    int takeU16(Endian e) {
        need(2);
        int v;
        if (e == Endian.Little) {
            v = (this.bytes[this.pos] & 0xff) | ((this.bytes[this.pos + 1] & 0xff) << 8);
        } else {
            v = ((this.bytes[this.pos] & 0xff) << 8) | (this.bytes[this.pos + 1] & 0xff);
        }
        this.pos += 2;
        return v;
    }

    long takeU32(Endian e) {
        need(4);
        long v;
        if (e == Endian.Little) {
            v = (this.bytes[this.pos] & 0xffL)
                    | ((this.bytes[this.pos + 1] & 0xffL) << 8)
                    | ((this.bytes[this.pos + 2] & 0xffL) << 16)
                    | ((this.bytes[this.pos + 3] & 0xffL) << 24);
        } else {
            v = ((this.bytes[this.pos] & 0xffL) << 24)
                    | ((this.bytes[this.pos + 1] & 0xffL) << 16)
                    | ((this.bytes[this.pos + 2] & 0xffL) << 8)
                    | (this.bytes[this.pos + 3] & 0xffL);
        }
        this.pos += 4;
        return v;
    }

    long takeU64(Endian e) {
        need(8);
        long v = 0;
        if (e == Endian.Little) {
            for (int i = 7; i >= 0; i--) {
                v = (v << 8) | (this.bytes[this.pos + i] & 0xffL);
            }
        } else {
            for (int i = 0; i < 8; i++) {
                v = (v << 8) | (this.bytes[this.pos + i] & 0xffL);
            }
        }
        this.pos += 8;
        return v;
    }

    /** Reads an unsigned 16-bit value.
     * @param e the byte order
     * @return the decoded unsigned 16-bit integer
     */
    public int readU16(Endian e) {
        return takeU16(e);
    }

    /** Reads a signed 16-bit value.
     * @param e the byte order
     * @return the decoded signed 16-bit integer
     */
    public short readI16(Endian e) {
        return (short) takeU16(e);
    }

    /** Reads an unsigned 32-bit value (as a long in [0, 2^32)).
     * @param e the byte order
     * @return the decoded unsigned 32-bit integer
     */
    public long readU32(Endian e) {
        return takeU32(e);
    }

    /** Reads a signed 32-bit value.
     * @param e the byte order
     * @return the decoded signed 32-bit integer
     */
    public int readI32(Endian e) {
        return (int) takeU32(e);
    }

    /** Reads an unsigned 64-bit value (raw bits in a long).
     * @param e the byte order
     * @return the decoded unsigned 64-bit integer (as signed long bits)
     */
    public long readU64(Endian e) {
        return takeU64(e);
    }

    /** Reads a signed 64-bit value.
     * @param e the byte order
     * @return the decoded signed 64-bit integer
     */
    public long readI64(Endian e) {
        return takeU64(e);
    }

    /** Reads an IEEE binary32 value.
     * @param e the byte order
     * @return the decoded 32-bit float
     */
    public float readF32(Endian e) {
        return Float.intBitsToFloat((int) takeU32(e));
    }

    /** Reads an IEEE binary64 value.
     * @param e the byte order
     * @return the decoded 64-bit float
     */
    public double readF64(Endian e) {
        return Double.longBitsToDouble(takeU64(e));
    }

    /** Reads an IEEE binary16 value as the nearest float.
     * @param e the byte order
     * @return the decoded half-precision float, widened to float
     */
    public float readF16(Endian e) {
        return Float16Util.f16BitsToF32((short) takeU16(e));
    }

    /** Reads raw IEEE binary16 bits.
     * @param e the byte order
     * @return the raw half-precision float bits
     */
    public short readF16Bits(Endian e) {
        return (short) takeU16(e);
    }

    /** Reads a UTF-16 code unit.
     * @param e the byte order
     * @return the decoded UTF-16 code unit
     */
    public char readChar(Endian e) {
        return (char) takeU16(e);
    }

    private Endian nativeEndian() {
        return ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN ? Endian.Big : Endian.Little;
    }

    /** Reads an unsigned 16-bit value in host byte order.
     * @return the decoded unsigned 16-bit integer in host byte order
     */
    public int readU16Native() {
        return takeU16(nativeEndian());
    }

    /** Reads an unsigned 32-bit value in host byte order.
     * @return the decoded unsigned 32-bit integer in host byte order
     */
    public long readU32Native() {
        return takeU32(nativeEndian());
    }

    /** Reads an unsigned 64-bit value in host byte order.
     * @return the decoded unsigned 64-bit integer in host byte order
     */
    public long readU64Native() {
        return takeU64(nativeEndian());
    }

    /** Reads a signed 32-bit value in host byte order.
     * @return the decoded signed 32-bit integer in host byte order
     */
    public int readI32Native() {
        return (int) takeU32(nativeEndian());
    }

    /** Reads a signed 64-bit value in host byte order.
     * @return the decoded signed 64-bit integer in host byte order
     */
    public long readI64Native() {
        return takeU64(nativeEndian());
    }

    /** Reads an unsigned 24-bit value.
     * @param e the byte order
     * @return the decoded unsigned 24-bit integer
     */
    public long readUint24(Endian e) {
        need(3);
        long v;
        if (e == Endian.Little) {
            v = (this.bytes[this.pos] & 0xffL)
                    | ((this.bytes[this.pos + 1] & 0xffL) << 8)
                    | ((this.bytes[this.pos + 2] & 0xffL) << 16);
        } else {
            v = ((this.bytes[this.pos] & 0xffL) << 16)
                    | ((this.bytes[this.pos + 1] & 0xffL) << 8)
                    | (this.bytes[this.pos + 2] & 0xffL);
        }
        this.pos += 3;
        return v;
    }

    /** Reads a signed 24-bit value.
     * @param e the byte order
     * @return the decoded signed 24-bit integer
     */
    public int readInt24(Endian e) {
        long v = readUint24(e);
        if ((v & 0x800000L) != 0) {
            v |= ~0xffffffL;
        }
        return (int) v;
    }

    /** Reads an unsigned 48-bit value.
     * @param e the byte order
     * @return the decoded unsigned 48-bit integer
     */
    public long readUint48(Endian e) {
        need(6);
        long v = 0;
        if (e == Endian.Little) {
            for (int i = 5; i >= 0; i--) {
                v = (v << 8) | (this.bytes[this.pos + i] & 0xffL);
            }
        } else {
            for (int i = 0; i < 6; i++) {
                v = (v << 8) | (this.bytes[this.pos + i] & 0xffL);
            }
        }
        this.pos += 6;
        return v;
    }

    /** Reads a signed 48-bit value.
     * @param e the byte order
     * @return the decoded signed 48-bit integer
     */
    public long readInt48(Endian e) {
        long v = readUint48(e);
        if ((v & (1L << 47)) != 0) {
            v |= ~((1L << 48) - 1);
        }
        return v;
    }

    /** Reads a variable-length unsigned 32-bit value.
     * @return the decoded unsigned LEB128 value (VarUInt32)
     */
    public long readVarUint32() {
        long result = 0;
        int shift = 0;
        while (true) {
            int b = readU8();
            if (shift < 35) {
                result |= (long) (b & 0x7f) << shift;
            }
            if ((b & 0x80) == 0) {
                return result & 0xffffffffL;
            }
            shift += 7;
            if (shift > 63) {
                throw new ScribeFormatException("Variable-length integer is too long.");
            }
        }
    }

    /** Reads a variable-length unsigned 64-bit value (raw bits).
     * @return the decoded unsigned LEB128 value (VarUInt64)
     */
    public long readVarUint64() {
        long result = 0;
        int shift = 0;
        while (true) {
            int b = readU8();
            if (shift < 64) {
                result |= (long) (b & 0x7f) << shift;
            }
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
            if (shift > 70) {
                throw new ScribeFormatException("Variable-length integer is too long.");
            }
        }
    }

    /** Reads a .NET 7-bit-encoded signed 32-bit value.
     * @return the decoded zigzag LEB128 value (VarInt32)
     */
    public int readVarInt32() {
        return (int) readVarUint32();
    }

    /** Reads a .NET 7-bit-encoded signed 64-bit value.
     * @return the decoded zigzag LEB128 value (VarInt64)
     */
    public long readVarInt64() {
        return readVarUint64();
    }

    /** Reads a length prefix, enforcing the {@code maxArrayLength} cap.
     * @param prefix the length-prefix kind to read
     * @param e the byte order
     * @return the decoded length/count
     */
    public long readLengthPrefix(ScribeLengthPrefix prefix, Endian e) {
        long v;
        switch (prefix) {
            case VarUInt32:
                v = readVarUint32();
                break;
            case U8:
                v = readU8();
                break;
            case U16:
                v = takeU16(e);
                break;
            case U32:
                v = takeU32(e);
                break;
            case None:
                return remaining();
            default:
                v = readVarUint32();
                break;
        }
        if (v > this.maxArrayLength) {
            throw new ScribeFormatException("Length " + v + " exceeds the maximum of "
                    + this.maxArrayLength + " (MaxArrayLength).");
        }
        return v;
    }

    /** Reads a GUID in .NET wire byte order.
     * @return the decoded GUID
     */
    public ScribeGuid readGuid() {
        return new ScribeGuid(readBytes(16));
    }

    /** Reads a .NET decimal.
     * @return the decoded decimal value
     */
    public BigDecimal readDecimal() {
        long lo = takeU32(Endian.Little);
        long mid = takeU32(Endian.Little);
        long hi = takeU32(Endian.Little);
        long flags = takeU32(Endian.Little);
        return ScribeDecimal.fromBits(lo, mid, hi, flags);
    }

    /** Reads DateTime ticks in the given byte order.
     * @param e the byte order
     * @return the decoded date-time value as stored on the wire (Unix milliseconds)
     */
    public long readDateTimeTicks(Endian e) {
        return takeU64(e);
    }

    /** Reads a DateTimeOffset: clock ticks (int64) then offset minutes (int16).
     * @param e the byte order
     * @return the decoded date-time with offset
     */
    public ScribeDateTimeOffset readDateTimeOffset(Endian e) {
        long clock = takeU64(e);
        int offset = (short) takeU16(e);
        return ScribeDateTimeOffset.fromClock(clock, offset);
    }

    /** Reads a length-prefixed string.
     * @param encoding the text encoding to decode with
     * @param prefix the length-prefix kind framing the string
     * @param e the byte order for fixed-width prefixes
     * @return the decoded string
     */
    public String readString(ScribeTextEncoding encoding, ScribeLengthPrefix prefix, Endian e) {
        long count = readLengthPrefix(prefix, e);
        if (count > Integer.MAX_VALUE) {
            throw new ScribeFormatException("Length " + count + " exceeds the maximum of "
                    + this.maxArrayLength + " (MaxArrayLength).");
        }
        byte[] payload = readBytes((int) count);
        return TextCodec.decodeString(payload, encoding, e);
    }

    /** Reads a length-prefixed byte blob.
     * @param prefix the length-prefix kind framing the blob
     * @param e the byte order for fixed-width prefixes
     * @return the decoded bytes
     */
    public byte[] readBlob(ScribeLengthPrefix prefix, Endian e) {
        long count = readLengthPrefix(prefix, e);
        if (count > Integer.MAX_VALUE) {
            throw new ScribeFormatException("Length " + count + " exceeds the maximum of "
                    + this.maxArrayLength + " (MaxArrayLength).");
        }
        return readBytes((int) count);
    }

    /** Reads a UTF-8 string with a U8 length prefix.
     * @return the decoded UTF-8 string (U8 length prefix)
     */
    public String readStringU8() {
        int len = readU8();
        return new String(readBytes(len), StandardCharsets.UTF_8);
    }

    /** Reads a UTF-8 string with a U16-LE length prefix.
     * @return the decoded UTF-8 string (U16 length prefix)
     */
    public String readStringU16() {
        int len = takeU16(Endian.Little);
        if (len > this.maxArrayLength) {
            throw new ScribeFormatException("Length " + len + " exceeds the maximum of "
                    + this.maxArrayLength + " (MaxArrayLength).");
        }
        return new String(readBytes(len), StandardCharsets.UTF_8);
    }

    /** Reads a UTF-8 string with a U32-LE length prefix.
     * @return the decoded UTF-8 string (U32 length prefix)
     */
    public String readStringU32() {
        long len = takeU32(Endian.Little);
        if (len > this.maxArrayLength) {
            throw new ScribeFormatException("Length " + len + " exceeds the maximum of "
                    + this.maxArrayLength + " (MaxArrayLength).");
        }
        return new String(readBytes((int) len), StandardCharsets.UTF_8);
    }

    /** CRC-32 (IEEE) over the whole input.
     * @return the CRC-32 (IEEE) checksum over the whole input
     */
    public long crc32() {
        return Crc32.crc32(this.bytes);
    }

    /** CRC-32C (Castagnoli) over the whole input.
     * @return the CRC-32C (Castagnoli) checksum over the whole input
     */
    public long crc32c() {
        return Crc32.crc32c(this.bytes);
    }
}
