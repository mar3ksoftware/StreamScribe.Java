package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Excludes a field from serialization even inside a
 *  {@link ScribeSerializable} type (the {@code [ScribeIgnore]}
 *  analogue). Unannotated fields are already ignored; this marker
 *  documents intent. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ScribeIgnore {
}
