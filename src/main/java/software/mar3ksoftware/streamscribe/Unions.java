package software.mar3ksoftware.streamscribe;

import java.util.Map;

/** Small helpers for extracting the tag/row from union runtime values. */
public final class Unions {
    private Unions() {
    }

    /** The tag of a {@link UnionValue}, or null for non-union values. */
    public static Integer tagOf(Object value) {
        return value instanceof UnionValue ? Integer.valueOf(((UnionValue) value).tag) : null;
    }

    /** The case row of a {@link UnionValue}, or null for non-union values. */
    public static Map<String, Object> rowOf(Object value) {
        return value instanceof UnionValue ? ((UnionValue) value).row : null;
    }

    /** Builds a union value. */
    public static UnionValue unionValue(int tag, Map<String, Object> row) {
        return new UnionValue(tag, row);
    }
}
