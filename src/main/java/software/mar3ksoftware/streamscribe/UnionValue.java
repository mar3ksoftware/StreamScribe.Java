package software.mar3ksoftware.streamscribe;

/** A union runtime value: case tag + case row (the row is a
 *  {@code Map<String,Object>} in field order). */
public final class UnionValue {
    /** The case tag written on the wire. */
    public final int tag;
    /** The case model row. */
    public final java.util.Map<String, Object> row;

    /** Creates a union value.
     *
     * @param tag the union case tag
     * @param row the case model row
     */
    public UnionValue(int tag, java.util.Map<String, Object> row) {
        this.tag = tag;
        this.row = row;
    }

    @Override
    /**
     * Compares by tag and row.
     *
     * @param other the object to compare with
     * @return true if other is a UnionValue with the same tag and an equal row
     */
    public boolean equals(Object other) {
        if (!(other instanceof UnionValue)) {
            return false;
        }
        UnionValue o = (UnionValue) other;
        return this.tag == o.tag && java.util.Objects.equals(this.row, o.row);
    }

    @Override
    /**
     * Hashes the tag and row.
     *
     * @return a hash code derived from the tag and row
     */
    public int hashCode() {
        return java.util.Objects.hash(Integer.valueOf(this.tag), this.row);
    }

    @Override
    /**
     * The value as text.
     *
     * @return the text form of the value
     */
    public String toString() {
        return "UnionValue{tag=" + this.tag + ", row=" + this.row + "}";
    }
}
