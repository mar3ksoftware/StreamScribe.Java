package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a class as a StreamScribe model type usable with
 *  {@link ScribeModels} (the {@code [ScribeSerializable]} analogue).
 *
 *  <p>Only instance fields carrying {@link ScribeField} participate,
 *  in ascending {@link ScribeField#order} over the whole class
 *  hierarchy; unannotated fields are ignored. Nested model types must
 *  carry this annotation as well. Records deserialize through their
 *  canonical constructor; other annotated types need a parameterless
 *  constructor (any visibility) for deserialization.</p> */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Inherited
public @interface ScribeSerializable {
    /** Stable wire type name (layout hashing / schema export). Empty
     *  means the class's simple name. */
    String value() default "";

    /** Default byte order for members that do not set their own. */
    Endian defaultEndian() default Endian.Little;

    /** Default length framing for variable-size members that do not
     *  set their own. */
    ScribeLengthPrefix defaultLengthPrefix() default ScribeLengthPrefix.VarUInt32;
}
