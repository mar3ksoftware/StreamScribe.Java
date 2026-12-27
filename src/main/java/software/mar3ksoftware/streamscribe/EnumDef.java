package software.mar3ksoftware.streamscribe;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;

/** Definition of an enum member type: encoded as its underlying integral
 *  type. {@code values} maps member names to values and is used to resolve
 *  {@code WhenCondition} literals (e.g. {@code Mode == On}). */
public final class EnumDef {
    /** Stable (usually .NET full) type name used by layout hashing/schema export. */
    public final String name;
    /** The integral scalar the enum is encoded as. */
    public final ScalarType underlying;
    /** Member name to value map (insertion ordered, mutable). */
    public final Map<String, BigInteger> values = new LinkedHashMap<String, BigInteger>();

    /** Creates an enum definition with no named values.
     *
     * @param name the enum name (may be null)
     * @param underlying the underlying scalar kind
     */
    public EnumDef(String name, ScalarType underlying) {
        this.name = name == null ? "" : name;
        this.underlying = underlying;
    }

    /** Creates an enum definition with the given values.
     *
     * @param name the enum name (may be null)
     * @param underlying the underlying scalar kind
     * @param values the member-name to wire-code mapping
     */
    public EnumDef(String name, ScalarType underlying, Map<String, BigInteger> values) {
        this.name = name == null ? "" : name;
        this.underlying = underlying;
        if (values != null) {
            this.values.putAll(values);
        }
    }

    /** Adds (or replaces) a named value; returns this for chaining.
     *
     * @param member the enum member name
     * @param value the member's wire code
     * @return this enum definition with the member added
     */
    public EnumDef withValue(String member, long value) {
        this.values.put(member, BigInteger.valueOf(value));
        return this;
    }
}
