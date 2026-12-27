package software.mar3ksoftware.streamscribe;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Buffer partitioning into fixed-size chunks (mirrors the other ports'
 *  {@code MemoryChunk} generators). */
public final class MemoryChunks {
    private MemoryChunks() {
    }

    /** Partitions {@code source} into {@code chunkSize}-byte chunks (the last
 *
 * @param chunkSize the chunk size in bytes
 * @param source the source chunk to subdivide
 * @return the sub-chunks covering source
     *  chunk may be short; an empty source yields one empty chunk). */
    public static List<MemoryChunk> generateChunks(int chunkSize, byte[] source) {
        if (chunkSize <= 0) {
            throw new ScribeFormatException("Chunk size must be greater than zero.");
        }
        byte[] data = source == null ? new byte[0] : source;
        List<MemoryChunk> out = new ArrayList<MemoryChunk>();
        if (data.length == 0) {
            out.add(new MemoryChunk(new byte[0], 0));
            return out;
        }
        for (int pos = 0; pos < data.length; pos += chunkSize) {
            int len = Math.min(chunkSize, data.length - pos);
            out.add(new MemoryChunk(Arrays.copyOfRange(data, pos, pos + len), pos));
        }
        return out;
    }

    /** Splits a byte stream (iterable of pieces) into {@code chunkSize}-byte
 *
 * @param chunkSize the chunk size in bytes
 * @param source the source bytes to chunk
 * @return the byte blocks of at most chunkSize bytes
     *  owned chunks, regrouping across producer boundaries. */
    public static List<byte[]> generateChunksFrom(int chunkSize, Iterable<byte[]> source) {
        if (chunkSize <= 0) {
            throw new ScribeFormatException("Chunk size must be greater than zero.");
        }
        List<byte[]> out = new ArrayList<byte[]>();
        ByteArrayOutputStream pending = new ByteArrayOutputStream();
        for (byte[] piece : source) {
            if (piece != null) {
                pending.write(piece, 0, piece.length);
            }
            while (pending.size() >= chunkSize) {
                byte[] all = pending.toByteArray();
                out.add(Arrays.copyOf(all, chunkSize));
                pending.reset();
                pending.write(all, chunkSize, all.length - chunkSize);
            }
        }
        if (pending.size() > 0 || out.isEmpty()) {
            out.add(pending.toByteArray());
        }
        return out;
    }
}
