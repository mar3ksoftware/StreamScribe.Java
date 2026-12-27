package software.mar3ksoftware.streamscribe;

/** One model member. Members serialize in ascending {@code order}; bit fields
 *  share an order (see {@link #withBits}). */
public final class FieldDef {
    /** Member name (row key). */
    public final String name;
    /** Serialization order (ascending; bit fields share an order). */
    public final int order;
    /** Wire type and options. */
    public final TypeOptions type;
    /** Bit-field offset within the shared unit (null = not a bit field). */
    public Integer bitOffset;
    /** Bit-field width in bits (null = not a bit field). */
    public Integer bitWidth;
    /** Name of an earlier integral member supplying the byte/element count. */
    public String countFrom;
    /** Condition grammar: {@code Member}, {@code Member == literal}, {@code Member != literal}. */
    public String when;
    /** Trailing member that may be absent at end of input (WIRE-SPEC section 10). */
    public boolean optional;
    /** Zero bytes written (and skipped on read) after this member. */
    public int padAfter;

    /** Creates a plain field.
     *
     * @param name the member name
     * @param order the member order
     * @param type the member type options
     */
    public FieldDef(String name, int order, TypeOptions type) {
        this.name = name;
        this.order = order;
        this.type = type;
    }

    /** Sets the bit-field placement.
     *
     * @param offset the bit offset within the unit
     * @param width the bit width
     * @return these options with the bit position set
     */
    public FieldDef withBits(int offset, int width) {
        this.bitOffset = Integer.valueOf(offset);
        this.bitWidth = Integer.valueOf(width);
        return this;
    }

    /** Sets the count-source member.
     *
     * @param source the count-from member name
     * @return these options with countFrom set
     */
    public FieldDef withCountFrom(String source) {
        this.countFrom = source;
        return this;
    }

    /** Sets the presence condition.
     *
     * @param when the when condition expression
     * @return these options with the when condition set
     */
    public FieldDef withWhen(String when) {
        this.when = when;
        return this;
    }

    /** Marks (or unmarks) the member optional.
     *
     * @param optional whether the member is optional
     * @return these options with the optional flag set
     */
    public FieldDef withOptional(boolean optional) {
        this.optional = optional;
        return this;
    }

    /** Sets trailing zero padding.
     *
     * @param pad the padding byte count after the member
     * @return these options with padAfter set
     */
    public FieldDef withPadAfter(int pad) {
        this.padAfter = pad;
        return this;
    }
}
