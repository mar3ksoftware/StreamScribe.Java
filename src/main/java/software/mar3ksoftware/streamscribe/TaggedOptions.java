package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.List;

/** Options for tagged-envelope writing. */
public final class TaggedOptions {
    /** Tags that must never be written (writing one throws) and are rejected
     *  when known on read. */
    public final List<Integer> reservedTags = new ArrayList<Integer>();
    /** Maximum message length accepted on read (0 = default 1,000,000). */
    public int maxMessageLength;

    /** Creates default options. */
    public TaggedOptions() {
    }

    /** Creates options with the given reserved tags.
     *
     * @param reservedTags the reserved tag values
     */
    public TaggedOptions(List<Integer> reservedTags) {
        if (reservedTags != null) {
            this.reservedTags.addAll(reservedTags);
        }
    }
}
