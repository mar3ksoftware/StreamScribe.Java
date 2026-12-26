package software.mar3ksoftware.streamscribe;

/** A model or union definition whose layout hash can be taken (the Java
 *  analogue of the other ports' {@code ModelDef | UnionDef} parameter). */
public final class LayoutTarget {
    /** The model definition (null for union targets). */
    public final ModelDef model;
    /** The union definition (null for model targets). */
    public final UnionDef union;

    private LayoutTarget(ModelDef model, UnionDef union) {
        this.model = model;
        this.union = union;
    }

    /** A model target. */
    public static LayoutTarget ofModel(ModelDef model) {
        return new LayoutTarget(model, null);
    }

    /** A union target. */
    public static LayoutTarget ofUnion(UnionDef union) {
        return new LayoutTarget(null, union);
    }

    /** True for model targets. */
    public boolean isModel() {
        return this.model != null;
    }

    /** The definition's name. */
    public String name() {
        return this.model != null ? this.model.name : this.union.name;
    }
}
