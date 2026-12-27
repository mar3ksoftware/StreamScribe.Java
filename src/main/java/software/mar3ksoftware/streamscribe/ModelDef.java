package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.List;

/** A serializable model definition (the {@code [ScribeSerializable]} class
 *  analogue). Fields may be supplied in any order; {@link ScribeModel#defineModel}
 *  validates and returns an order-sorted copy. */
public final class ModelDef {
    /** Stable type name used by layout hashing and schema export. */
    public final String name;
    /** Members (any order on construction). */
    public final List<FieldDef> fields;
    /** Model-wide default byte order (null = little). */
    public Endian defaultEndian;
    /** Model-wide default length prefix (null = VarUInt32). */
    public ScribeLengthPrefix defaultLengthPrefix;

    /** Creates a model definition (fields are used as given).
     *
     * @param name the model name
     * @param fields the member definitions
     */
    public ModelDef(String name, List<FieldDef> fields) {
        this.name = name;
        this.fields = fields == null ? new ArrayList<FieldDef>() : new ArrayList<FieldDef>(fields);
    }

    /** Creates a model definition from vararg fields.
     *
     * @param name the model name
     * @param fields the member definitions
     */
    public ModelDef(String name, FieldDef... fields) {
        this.name = name;
        this.fields = new ArrayList<FieldDef>();
        if (fields != null) {
            for (FieldDef f : fields) {
                this.fields.add(f);
            }
        }
    }

    /** Sets the model-wide default byte order.
     *
     * @param endian the default byte order
     * @return a model definition with the default byte order set
     */
    public ModelDef withDefaultEndian(Endian endian) {
        this.defaultEndian = endian;
        return this;
    }

    /** Sets the model-wide default length prefix.
     *
     * @param prefix the default length prefix
     * @return a model definition with the default length prefix set
     */
    public ModelDef withDefaultLengthPrefix(ScribeLengthPrefix prefix) {
        this.defaultLengthPrefix = prefix;
        return this;
    }

    /** Finds a field by name, or {@code null}.
     *
     * @param name the member name to look up
     * @return the member definition, or null if absent
     */
    public FieldDef field(String name) {
        for (FieldDef f : fields) {
            if (f.name.equals(name)) {
                return f;
            }
        }
        return null;
    }
}
