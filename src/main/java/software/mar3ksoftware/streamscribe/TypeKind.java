package software.mar3ksoftware.streamscribe;

/** The wire type of a field (or array element). */
public enum TypeKind {
    /** A scalar wire type. */
    Scalar,
    /** A string (length-prefixed or fixed). */
    Str,
    /** A byte blob (length-prefixed or fixed). */
    Bytes,
    /** An enum encoded as its underlying integral type. */
    Enum,
    /** A nested model. */
    Model,
    /** A polymorphic union. */
    Union,
    /** A counted collection of the element type. */
    Array,
    /** A value owned by a custom converter. */
    Custom
}
