package software.mar3ksoftware.streamscribe;

import java.util.zip.CRC32;
import java.util.zip.CRC32C;

/** CRC-32 (IEEE) and CRC-32C (Castagnoli) checksums, via the JDK's
 *  {@link CRC32} / {@link CRC32C} implementations. */
public final class Crc32 {
    private Crc32() {
    }

    /** CRC-32 (IEEE polynomial) of {@code data}.
     *
     * @param data the bytes to checksum
     * @return the CRC-32 (IEEE) checksum as an unsigned 32-bit value in a long
     */
    public static long crc32(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length);
        return crc.getValue();
    }

    /** CRC-32C (Castagnoli polynomial) of {@code data}.
     *
     * @param data the bytes to checksum
     * @return the CRC-32C (Castagnoli) checksum as an unsigned 32-bit value in a long
     */
    public static long crc32c(byte[] data) {
        CRC32C crc = new CRC32C();
        crc.update(data, 0, data.length);
        return crc.getValue();
    }
}
