package software.mar3ksoftware.streamscribe;

/** Consume-once factory for streams (mirrors .NET's {@code StreamBuilder}):
 *  each slot may be built exactly once. */
public final class StreamBuilder {
    private MutableStream mutable;
    private ImmutableStream immutable;

    /** An empty builder. */
    public StreamBuilder() {
    }

    /** A new empty builder (the ports' shared-instance factory).
     *
     * @return the singleton instance
     */
    public static StreamBuilder getInstance() {
        return new StreamBuilder();
    }

    /** Supplies the mutable stream to build.
     *
     * @param stream the mutable stream to wrap
     * @return this builder, wrapping stream
     */
    public StreamBuilder withMutable(MutableStream stream) {
        this.mutable = stream;
        return this;
    }

    /** Supplies the immutable stream to build.
     *
     * @param stream the immutable stream to wrap
     * @return this builder, wrapping stream
     */
    public StreamBuilder withImmutable(ImmutableStream stream) {
        this.immutable = stream;
        return this;
    }

    /** Consumes the mutable slot.
     *
     * @return the wrapped mutable stream
     */
    public MutableStream buildMutableStream() {
        if (this.mutable == null) {
            throw new ContextNullException(
                    "Mutable stream context has already been consumed or was not set.");
        }
        MutableStream result = this.mutable;
        this.mutable = null;
        return result;
    }

    /** Consumes the immutable slot.
     *
     * @return the wrapped immutable stream
     */
    public ImmutableStream buildImmutableStream() {
        if (this.immutable == null) {
            throw new ContextNullException(
                    "Immutable stream context has already been consumed or was not set.");
        }
        ImmutableStream result = this.immutable;
        this.immutable = null;
        return result;
    }

    /** Creates an empty mutable stream.
     *
     * @return a new empty mutable stream
     */
    public static MutableStream createMutableStream() {
        return new MutableStream();
    }

    /** Creates an immutable stream over a copy of {@code bytes}.
     *
     * @param bytes the bytes to wrap
     * @return a new immutable stream over bytes
     */
    public static ImmutableStream createImmutableStream(byte[] bytes) {
        return new ImmutableStream(bytes);
    }

    /** Creates a builder.
     *
     * @return a new stream builder
     */
    public static StreamBuilder createStreamBuilder() {
        return new StreamBuilder();
    }
}
