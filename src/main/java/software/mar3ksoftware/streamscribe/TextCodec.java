package software.mar3ksoftware.streamscribe;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** String encoding/decoding for the four wire text encodings (WIRE-SPEC
 *  section 4).
 *  <ul>
 *  <li>UTF-8: standard, strict on decode (invalid payloads throw).</li>
 *  <li>ASCII: encode masks UTF-8 bytes to 7 bits (matching the other
 *  non-.NET ports); decode yields each byte as a char.</li>
 *  <li>Latin-1: code points 0-255 map to single bytes; higher code points
 *  are masked to their low byte on encode.</li>
 *  <li>UTF-16LE/BE: surrogate pairs handled; lone surrogates become U+FFFD
 *  on decode; odd byte counts throw.</li>
 *  </ul> */
public final class TextCodec {
    private TextCodec() {
    }

    /** Encodes {@code s} in the given encoding/byte order.
     *
     * @param s the string to encode
     * @param encoding the text encoding
     * @param endian the byte order (for UTF-16)
     * @return the encoded bytes
     */
    public static byte[] encodeString(String s, ScribeTextEncoding encoding, Endian endian) {
        switch (encoding) {
            case Utf8:
                return s.getBytes(StandardCharsets.UTF_8);
            case Ascii: {
                byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
                byte[] out = new byte[utf8.length];
                for (int i = 0; i < utf8.length; i++) {
                    out[i] = (byte) (utf8[i] & 0x7f);
                }
                return out;
            }
            case Latin1: {
                int[] cps = s.codePoints().toArray();
                byte[] out = new byte[cps.length];
                for (int i = 0; i < cps.length; i++) {
                    out[i] = (byte) (cps[i] & 0xff);
                }
                return out;
            }
            case Utf16Le:
            case Utf16Be: {
                char[] units = s.toCharArray();
                ByteArrayOutputStream out = new ByteArrayOutputStream(units.length * 2);
                for (char unit : units) {
                    pushU16(out, unit, endian);
                }
                return out.toByteArray();
            }
            default:
                throw new ScribeFormatException("unsupported text encoding: " + encoding);
        }
    }

    /** Decodes bytes in the given encoding/byte order.
     *
     * @param bytes the bytes to decode
     * @param encoding the text encoding
     * @param endian the byte order (for UTF-16)
     * @return the decoded string
     */
    public static String decodeString(byte[] bytes, ScribeTextEncoding encoding, Endian endian) {
        switch (encoding) {
            case Utf8:
                try {
                    return StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes)).toString();
                } catch (CharacterCodingException e) {
                    throw new ScribeFormatException("invalid UTF-8 string payload: " + e.getMessage());
                }
            case Ascii:
            case Latin1: {
                char[] chars = new char[bytes.length];
                for (int i = 0; i < bytes.length; i++) {
                    chars[i] = (char) (bytes[i] & 0xff);
                }
                return new String(chars);
            }
            case Utf16Le:
            case Utf16Be: {
                if ((bytes.length & 1) != 0) {
                    throw new ScribeFormatException("UTF-16 payload has an odd byte count");
                }
                int n = bytes.length / 2;
                int[] units = new int[n];
                for (int i = 0; i < n; i++) {
                    units[i] = readU16(bytes, i * 2, endian);
                }
                StringBuilder sb = new StringBuilder(n);
                for (int i = 0; i < n; i++) {
                    int u = units[i];
                    if (u >= 0xd800 && u <= 0xdbff && i + 1 < n
                            && units[i + 1] >= 0xdc00 && units[i + 1] <= 0xdfff) {
                        sb.append((char) u);
                        sb.append((char) units[i + 1]);
                        i++;
                    } else if (u >= 0xd800 && u <= 0xdfff) {
                        sb.append('\ufffd');
                    } else {
                        sb.append((char) u);
                    }
                }
                return sb.toString();
            }
            default:
                throw new ScribeFormatException("unsupported text encoding: " + encoding);
        }
    }

    private static void pushU16(ByteArrayOutputStream out, int v, Endian e) {
        if (e == Endian.Little) {
            out.write(v & 0xff);
            out.write((v >> 8) & 0xff);
        } else {
            out.write((v >> 8) & 0xff);
            out.write(v & 0xff);
        }
    }

    private static int readU16(byte[] b, int at, Endian e) {
        if (e == Endian.Little) {
            return (b[at] & 0xff) | ((b[at + 1] & 0xff) << 8);
        }
        return ((b[at] & 0xff) << 8) | (b[at + 1] & 0xff);
    }
}
