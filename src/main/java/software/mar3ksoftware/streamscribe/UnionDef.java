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

    /** Creates a union definition from a tag-to-model map. */
    public UnionDef(String name, Map<Integer, ModelDef> cases) {
        this.name = name;
        if (cases != null) {
            this.cases.putAll(cases);
        }
    }

    /** Creates an empty union definition (add cases with {@link #addCase}). */
    public UnionDef(String name) {
        this.name = name;
    }

    /** Adds (or replaces) a case; returns this for chaining. */
    public UnionDef addCase(int tag, ModelDef model) {
        this.cases.put(Integer.valueOf(tag), model);
        return this;
    }

    /** Finds a case model by tag, or {@code null}. */
    public ModelDef caseModel(int tag) {
        return this.cases.get(Integer.valueOf(tag));
    }

    /** The case tags in ascending order. */
    public List<Integer> sortedTags() {
        return new ArrayList<Integer>(this.cases.keySet());
    }
}
