package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A polymorphic union root: VarUInt32 tag + case payload (WIRE-SPEC section 9). */
public final class UnionDef {
    /** Stable type name. */
    public final String name;
    /** Tag to case model (ascending tag order). */
    public final TreeMap<Integer, ModelDef> cases = new TreeMap<Integer, ModelDef>();

    /** Creates a union definition from a tag-to-model map.
     *
     * @param name the union name
     * @param cases the tag-to-case-model mapping
     */
    public UnionDef(String name, Map<Integer, ModelDef> cases) {
        this.name = name;
        if (cases != null) {
            this.cases.putAll(cases);
        }
    }

    /** Creates an empty union definition (add cases with {@link #addCase}).
     *
     * @param name the union name
     */
    public UnionDef(String name) {
        this.name = name;
    }

    /** Adds (or replaces) a case; returns this for chaining.
     *
     * @param tag the case tag
     * @param model the case model definition
     * @return this union definition
     */
    public UnionDef addCase(int tag, ModelDef model) {
        this.cases.put(Integer.valueOf(tag), model);
        return this;
    }

    /** Finds a case model by tag, or {@code null}.
     *
     * @param tag the case tag to look up
     * @return the case model for tag
     */
    public ModelDef caseModel(int tag) {
        return this.cases.get(Integer.valueOf(tag));
    }

    /** The case tags in ascending order.
     *
     * @return the case tags in ascending order
     */
    public List<Integer> sortedTags() {
        return new ArrayList<Integer>(this.cases.keySet());
    }
}
