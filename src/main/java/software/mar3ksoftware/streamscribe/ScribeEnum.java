package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares the integral scalar a Java enum is encoded as when used
 *  on a {@link ScribeField}. Member values are the enum ordinals
 *  unless a constant carries {@link ScribeEnumValue}. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ScribeEnum {
    /** Underlying integral wire type name ({@code "int32"} by default). */
    String underlying() default "int32";
}
