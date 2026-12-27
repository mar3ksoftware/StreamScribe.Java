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

    /** A model target.
     *
     * @param model the model definition
     * @return a layout target wrapping model
     */
    public static LayoutTarget ofModel(ModelDef model) {
        return new LayoutTarget(model, null);
    }

    /** A union target.
     *
     * @param union the union definition
     * @return a layout target wrapping union
     */
    public static LayoutTarget ofUnion(UnionDef union) {
        return new LayoutTarget(null, union);
    }

    /** True for model targets.
     *
     * @return true if this target is a model
     */
    public boolean isModel() {
        return this.model != null;
    }

    /** The definition's name.
     *
     * @return the model or union name
     */
    public String name() {
        return this.model != null ? this.model.name : this.union.name;
    }
}
