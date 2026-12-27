package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Container for repeatable {@link ScribeUnionCase} declarations. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ScribeUnionCases {
    /** The declared union cases. */
    ScribeUnionCase[] value();
}
