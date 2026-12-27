package software.mar3ksoftware.streamscribe;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares one case of a polymorphic union on an abstract
 *  {@link ScribeSerializable} root class (the
 *  {@code [ScribeUnionCase]} analogue). The tag is written first
 *  (VarUInt32), followed by the case's own members. The root must be
 *  abstract and carry no {@link ScribeField} members of its own;
 *  each case is a concrete subclass carrying
 *  {@link ScribeSerializable}. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(ScribeUnionCases.class)
public @interface ScribeUnionCase {
    /** Discriminator tag (greater than or equal to 0, unique in the union). */
    int value();

    /** The concrete case type deriving from the annotated root. On a
     *  permitted subtype of a sealed root, omit it (or leave the
     *  default) to mean the annotated type itself. */
    Class<?> type() default Void.class;
}
