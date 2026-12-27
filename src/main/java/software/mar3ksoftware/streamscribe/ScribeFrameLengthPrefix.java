package software.mar3ksoftware.streamscribe;

/** Width of a frame's payload-length prefix. */
public enum ScribeFrameLengthPrefix {
    /** One byte (max payload 255). */
    U8,
    /** Two bytes (max payload 65,535). */
    U16,
    /** Four bytes (the default; frames are byte-identical to earlier releases). */
    U32;

    /** Header size in bytes.
     *
     * @return the header size in bytes
     */
    public int headerSize() {
        switch (this) {
            case U8: return 1;
            case U16: return 2;
            case U32: return 4;
            default: return 4;
        }
    }

    /** Maximum payload the prefix can declare.
     *
     * @return the maximum payload length this prefix can frame, or -1 for unbounded
     */
    public long maxPayload() {
        switch (this) {
            case U8: return 0xffL;
            case U16: return 0xffffL;
            case U32: return 0xffffffffL;
            default: return 0xffffffffL;
        }
    }

    /** Stable config name.
     *
     * @return the wire name
     */
    public String wireName() {
        switch (this) {
            case U8: return "u8";
            case U16: return "u16";
            case U32: return "u32";
            default: return "u32";
        }
    }
}
