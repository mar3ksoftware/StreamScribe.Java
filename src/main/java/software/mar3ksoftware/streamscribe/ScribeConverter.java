package software.mar3ksoftware.streamscribe;

/** A member-level converter: it owns the member's bytes completely
 *  (WIRE-SPEC section 11). Implementations must be deterministic and
 *  side-effect free apart from the writer passed in. */
public interface ScribeConverter {
    /** Stable converter name used by layout hashing (built-ins carry their
     *  .NET type names, e.g. {@code ScribeCrc32Converter}). */
    String name();

    /** Serializes a member value (owns the member's bytes completely). */
    void write(WireWriter writer, Object value, ConverterContext ctx);

    /** Deserializes a member value previously written by {@link #write}. */
    Object read(WireReader reader, ConverterContext ctx);
}
