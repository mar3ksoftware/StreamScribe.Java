package software.mar3ksoftware.streamscribe;

/** One structured row of an inspect walk. */
public final class ScribeInspectEntry {
    /** Byte offset where this entry starts, or -1 for markers. */
    public final long offset;
    /** End offset (exclusive), or -1 for markers. */
    public final long endOffset;
    /** Dotted member path (empty only for the cap marker). */
    public final String path;
    /** Encoding description; markers carry the note without angle brackets. */
    public final String description;
    /** Decoded-value preview exactly as the text dump renders it (null for markers). */
    public final String preview;
    /** Whether this entry is a marker rather than a decoded member. */
    public final boolean isMarker;

    /** Creates an inspect entry.
     *
     * @param offset the member start offset
     * @param endOffset the member end offset (exclusive)
     * @param path the member path (for example "Inner.X")
     * @param description the member description
     * @param preview the decoded value preview, or null
     * @param isMarker whether this entry is a marker (not a value)
     */
    public ScribeInspectEntry(long offset, long endOffset, String path, String description, String preview, boolean isMarker) {
        this.offset = offset;
        this.endOffset = endOffset;
        this.path = path;
        this.description = description;
        this.preview = preview;
        this.isMarker = isMarker;
    }
}
