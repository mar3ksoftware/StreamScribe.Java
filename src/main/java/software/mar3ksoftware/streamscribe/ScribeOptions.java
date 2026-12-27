package software.mar3ksoftware.streamscribe;

/** Runtime safety caps (mirrors {@code ScribeSerializerOptions}):
 *  {@code maxArrayLength} bounds prefixed reads (default 1,000,000) and
 *  {@code maxDepth} bounds nested-model recursion (default 64). */
public final class ScribeOptions {
    /** Default {@code maxArrayLength}. */
    public static final int DEFAULT_MAX_ARRAY_LENGTH = 1_000_000;
    /** Default {@code maxDepth}. */
    public static final int DEFAULT_MAX_DEPTH = 64;

    /** Max items/bytes per prefixed read. */
    public final int maxArrayLength;
    /** Max nested-model depth. */
    public final int maxDepth;

    /** Creates options with explicit caps.
     *
     * @param maxArrayLength the maximum prefixed length/count accepted
     * @param maxDepth the maximum model nesting depth
     */
    public ScribeOptions(int maxArrayLength, int maxDepth) {
        this.maxArrayLength = maxArrayLength;
        this.maxDepth = maxDepth;
    }

    /** Creates options with the default caps. */
    public ScribeOptions() {
        this(DEFAULT_MAX_ARRAY_LENGTH, DEFAULT_MAX_DEPTH);
    }

    /** The shared default-options instance.
     *
     * @return the default codec options
     */
    public static ScribeOptions defaults() {
        return new ScribeOptions();
    }
}
