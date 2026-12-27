package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks an instance field as a serialized member of a
 *  {@link ScribeSerializable} type and describes its wire encoding
 *  (the {@code [ScribeField]} analogue). Members serialize in
 *  ascending {@link #order}; the order must be unique per model
 *  (bit-field groups share one order). */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
public @interface ScribeField {
    /** Zero-based wire position, unique within the model (shared only
     *  inside a bit-field group). */
    int order();

    /** Wire scalar name override ({@code "int32"}, {@code "uint32"},
     *  {@code "int64"}, {@code "datetime"}, {@code "timespan"}, …) or
     *  {@code "enum"} / {@code "array"} / {@code "string"} /
     *  {@code "bytes"} / {@code "model"} / {@code "custom"}. Empty
     *  means infer from the Java field type. */
    String type() default "";

    /** Member byte order by wire name ({@code "little"} / {@code "big"});
     *  empty means the model default. */
    String endian() default "";

    /** Integer encoding for integral members. */
    IntFormat format() default IntFormat.Default;

    /** Length framing by wire name ({@code "varUInt32"}, {@code "u8"},
     *  {@code "u16"}, {@code "u32"}, {@code "none"}); empty means the
     *  model default. */
    String lengthPrefix() default "";

    /** Text encoding by wire name ({@code "utf8"}, {@code "ascii"},
     *  {@code "latin1"}, {@code "utf16le"}, {@code "utf16be"}); empty
     *  means UTF-8. */
    String textEncoding() default "";

    /** Exact byte/element count with no prefix; 0 means prefixed mode.
     *  Not valid for bit fields. */
    int fixedLength() default 0;

    /** Bit offset within the shared storage unit (from the least
     *  significant bit, 0). Only used with {@link #bitWidth}. */
    int bitOffset() default 0;

    /** Bit width; 1 or more turns the member into a bit field packed
     *  with the other members sharing this {@link #order}. */
    int bitWidth() default 0;

    /** Presence condition over an earlier member:
     *  {@code "HasAddress"}, {@code "Mode == Fast"},
     *  {@code "Count != 0"}. Empty means always present. */
    String when() default "";

    /** Name of an earlier integral member supplying the byte/element
     *  count (no length prefix is written). Empty means none. */
    String countFrom() default "";

    /** Trailing member that may be absent at end of input. Members
     *  after the first optional one must also be optional. */
    boolean optional() default false;

    /** Zero bytes written (and skipped on read) after this member. */
    int padAfter() default 0;
}
