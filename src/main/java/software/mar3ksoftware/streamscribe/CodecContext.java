package software.mar3ksoftware.streamscribe;

/** Runtime context threaded through (de)serialization recursion: the active
 *  caps plus the current nesting depth. */
public final class CodecContext {
    /** The active safety caps. */
    public final ScribeOptions options;
    /** Current nesting depth (0 at the root model). */
    public final int depth;

    /** Creates a root context with the given options.
     *
     * @param options the codec options
     */
    public CodecContext(ScribeOptions options) {
        this.options = options == null ? ScribeOptions.defaults() : options;
        this.depth = 0;
    }

    private CodecContext(ScribeOptions options, int depth) {
        this.options = options;
        this.depth = depth;
    }

    /** Creates a root context with default options.
     *
     * @return a new context with default options
     */
    public static CodecContext create() {
        return new CodecContext(ScribeOptions.defaults());
    }

    /** Creates a root context with explicit options.
     *
     * @param options the codec options to use
     * @return a context carrying options at the same depth
     */
    public static CodecContext withOptions(ScribeOptions options) {
        return new CodecContext(options);
    }

    /** Returns the child context for one nesting level deeper.
     *
     * @return a context one level deeper
     */
    public CodecContext deeper() {
        return new CodecContext(this.options, this.depth + 1);
    }
}
