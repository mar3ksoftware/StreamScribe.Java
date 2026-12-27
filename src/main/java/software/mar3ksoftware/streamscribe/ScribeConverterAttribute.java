package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Attaches a custom {@link ScribeConverter} to a field (the
 *  {@code [ScribeConverter]} analogue). Exactly one of {@link #value}
 *  and {@link #type} must be set. Named converters are resolved from
 *  {@link ScribeConverters#register} at serialization time, so registration
 *  must run before first use. The {@code Attribute} suffix avoids
 *  clashing with the {@link ScribeConverter} interface. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ScribeConverterAttribute {
    /** Name of a converter registered via {@link ScribeConverters#register}. */
    String value() default "";

    /** A concrete converter class with a parameterless constructor. */
    Class<?> type() default Void.class;
}
