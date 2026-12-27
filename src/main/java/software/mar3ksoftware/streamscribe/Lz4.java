package software.mar3ksoftware.streamscribe;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** LZ4 block codec for the {@code ScribeLz4Converter} wire form (WIRE-SPEC
 *  section 11): VarUInt32 original length + VarUInt32 compressed length +
 *  raw LZ4 block. An empty payload is two zero prefixes and no block bytes.
 *
 *  <p>The decoder implements the full LZ4 block format with bounds checks on
 *  every run/offset/output position. The encoder is a hash-table match
 *  finder producing standard LZ4 blocks (any StreamScribe decoder reads
 *  them; byte-identity with the .NET encoder is not required).</p> */
public final class Lz4 {
    private Lz4() {
    }

    /** Decodes one raw LZ4 block.
     *
     * @param source the compressed LZ4 block bytes
     * @param expectedLength the expected decompressed length
     * @param maxOutputLength the maximum decompressed length accepted
     * @return the decompressed bytes
     */
    public static byte[] decodeLz4Block(byte[] source, int expectedLength, int maxOutputLength) {
        if (expectedLength > maxOutputLength) {
            throw new ScribeFormatException("LZ4 original length " + expectedLength
                    + " exceeds the maximum of " + maxOutputLength + ".");
        }
        byte[] out = new byte[expectedLength];
        int sp = 0;
        int op = 0;
        int[] cursor = new int[] { 0 };
        while (sp < source.length) {
            int token = source[sp++] & 0xff;
            int literalLength = token >> 4;
            if (literalLength == 0x0f) {
                cursor[0] = sp;
                literalLength += readLenExt(source, cursor);
                sp = cursor[0];
            }
            if (literalLength > 0) {
                if (sp + literalLength > source.length) {
                    throw new ScribeFormatException("LZ4 literal run overruns the block.");
                }
                if (op + literalLength > out.length) {
                    throw new ScribeFormatException("LZ4 literal run overruns the output.");
                }
                System.arraycopy(source, sp, out, op, literalLength);
                sp += literalLength;
                op += literalLength;
            }
            if (sp >= source.length) {
                break; // last sequence is literals-only
            }
            if (sp + 2 > source.length) {
                throw new ScribeFormatException("LZ4 block ends inside a match offset.");
            }
            int offset = (source[sp] & 0xff) | ((source[sp + 1] & 0xff) << 8);
            sp += 2;
            if (offset == 0 || offset > op) {
                throw new ScribeFormatException("LZ4 match offset " + offset
                        + " is invalid at output position " + op + ".");
            }
            int matchLength = token & 0x0f;
            if (matchLength == 0x0f) {
                cursor[0] = sp;
                matchLength += readLenExt(source, cursor);
                sp = cursor[0];
            }
            matchLength += 4;
            if (op + matchLength > out.length) {
                throw new ScribeFormatException("LZ4 match overruns the output.");
            }
            int from = op - offset;
            for (int i = 0; i < matchLength; i++) {
                out[op++] = out[from++];
            }
        }
        if (op != out.length) {
            throw new ScribeFormatException("LZ4 decoded " + op + " byte(s), expected " + expectedLength + ".");
        }
        return out;
    }

    private static int readLenExt(byte[] source, int[] cursor) {
        int sum = 0;
        while (true) {
            if (cursor[0] >= source.length) {
                throw new ScribeFormatException("LZ4 block ends inside a length extension.");
            }
            int b = source[cursor[0]++] & 0xff;
            sum += b;
            if (b != 0xff) {
                return sum;
            }
        }
    }

    private static int read32(byte[] source, int at) {
        return (source[at] & 0xff)
                | ((source[at + 1] & 0xff) << 8)
                | ((source[at + 2] & 0xff) << 16)
                | ((source[at + 3] & 0xff) << 24);
    }

    private static int hash32(int v) {
        return (int) (((v * 2654435761L) & 0xffffffffL) >> (32 - 12));
    }

    /** Encodes bytes as an LZ4 block with real match compression (hash-table
     *  match finder; matches never extend into the last 5 bytes and never
     *
     * @param source the bytes to compress
     * @return the compressed LZ4 block bytes
     *  start in the last 12 bytes, per the LZ4 block spec end conditions). */
    public static byte[] encodeLz4Block(byte[] source) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int len = source.length;
        if (len < 13) {
            emitLastLiterals(out, source, 0);
            return out.toByteArray();
        }

        int tableSize = 1 << 12;
        int[] table = new int[tableSize];
        Arrays.fill(table, -1);
        int matchLimit = len - 5;
        int searchLimit = len - 12;
        int anchor = 0;
        int ip = 0;
        while (ip < searchLimit) {
            int seq = read32(source, ip);
            int slot = hash32(seq);
            int reference = table[slot];
            table[slot] = ip;
            if (reference < 0 || ip - reference >= 65536 || read32(source, reference) != seq) {
                ip += 1;
                continue;
            }
            int matchLength = 4;
            while (ip + matchLength < matchLimit && source[reference + matchLength] == source[ip + matchLength]) {
                matchLength += 1;
            }
            int literalLength = ip - anchor;
            int matchCode = matchLength - 4;
            out.write(((Math.min(literalLength, 0x0f)) << 4) | Math.min(matchCode, 0x0f));
            if (literalLength >= 0x0f) {
                int rest = literalLength - 0x0f;
                while (rest >= 0xff) {
                    out.write(0xff);
                    rest -= 0xff;
                }
                out.write(rest);
            }
            out.write(source, anchor, literalLength);
            int offset = ip - reference;
            out.write(offset & 0xff);
            out.write((offset >> 8) & 0xff);
            if (matchCode >= 0x0f) {
                int rest = matchCode - 0x0f;
                while (rest >= 0xff) {
                    out.write(0xff);
                    rest -= 0xff;
                }
                out.write(rest);
            }
            ip += matchLength;
            anchor = ip;
            if (ip >= 2 && ip - 2 < searchLimit) {
                table[hash32(read32(source, ip - 2))] = ip - 2;
            }
        }
        emitLastLiterals(out, source, anchor);
        return out.toByteArray();
    }

    private static void emitLastLiterals(ByteArrayOutputStream out, byte[] source, int from) {
        int literalLength = source.length - from;
        if (literalLength == 0) {
            return;
        }
        if (literalLength < 0x0f) {
            out.write(literalLength << 4);
        } else {
            out.write(0xf0);
            int rest = literalLength - 0x0f;
            while (rest >= 0xff) {
                out.write(0xff);
                rest -= 0xff;
            }
            out.write(rest);
        }
        out.write(source, from, literalLength);
    }
}
