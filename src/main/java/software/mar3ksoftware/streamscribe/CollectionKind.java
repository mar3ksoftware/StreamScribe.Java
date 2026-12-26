package software.mar3ksoftware.streamscribe;

/** Collection flavor for layout hashing: mirrors the .NET array vs List plan
 *  kinds (wire bytes are identical). */
public enum CollectionKind {
    /** {@code T[]} plan kind. */
    Array,
    /** {@code List<T>} plan kind. */
    List
}
