package software.mar3ksoftware.streamscribe;

/** Per-frame payload compression. */
public enum ScribeFrameCompression {
    /** Payloads are written verbatim. */
    None,
    /** Each payload is wrapped as VarUInt32 original + VarUInt32 compressed
     *  length + LZ4 block (the frame length then covers compressed bytes). */
    Lz4
}
