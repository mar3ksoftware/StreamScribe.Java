package software.mar3ksoftware.streamscribe;

import java.math.BigInteger;
import java.util.Map;

/** Conditional members (WIRE-SPEC section 8): {@code Member},
 *  {@code Member == literal}, {@code Member != literal} where literals are
 *  booleans, enum member names, or integers (decimal or {@code 0x} hex). */
public final class WhenCondition {
    private WhenCondition() {
    }

    /** The comparison operator of a {@code when} condition. */
    public enum Op {
        /** Bare member: bool true / integral non-zero. */
        Truthy,
        /** {@code ==}. */
        Eq,
        /** {@code !=}. */
        Ne
    }

    /** A {@code when} literal (boolean or integer). */
    public static final class Literal {
        /** True for a boolean literal. */
        public final boolean isBool;
        /** Boolean value (when {@link #isBool}). */
        public final boolean boolValue;
        /** Integer value (when not {@link #isBool}). */
        public final BigInteger intValue;

        private Literal(boolean isBool, boolean boolValue, BigInteger intValue) {
            this.isBool = isBool;
            this.boolValue = boolValue;
            this.intValue = intValue;
        }

        /** A boolean literal.
         *
         * @param b the boolean literal value
         * @return a boolean literal
         */
        public static Literal ofBool(boolean b) {
            return new Literal(true, b, null);
        }

        /** An integer literal.
         *
         * @param v the integral literal value
         * @return an integral literal
         */
        public static Literal ofInt(BigInteger v) {
            return new Literal(false, false, v);
        }
    }

    /** A parsed {@code when} condition. */
    public static final class Condition {
        /** Source member name. */
        public final String source;
        /** Operator. */
        public final Op op;
        /** Comparison literal for eq/ne (null for truthy). */
        public final Literal literal;

        /** Creates a condition.
         *
         * @param source the source member name
         * @param op the comparison operator (==, !=, or null for truthiness)
         * @param literal the literal to compare against, if any
         */
        public Condition(String source, Op op, Literal literal) {
            this.source = source;
            this.op = op;
            this.literal = literal;
        }
    }

    private static boolean sourceIsBool(FieldDef field) {
        return field.type.kind == TypeKind.Scalar && field.type.scalar == ScalarType.Bool;
    }

    private static Literal parseLiteral(String text, FieldDef source) {
        String t = text.trim();
        if (sourceIsBool(source)) {
            if (t.equals("true") || t.equals("True")) {
                return Literal.ofBool(true);
            }
            if (t.equals("false") || t.equals("False")) {
                return Literal.ofBool(false);
            }
            throw new ScribeFormatException(
                    "When literal '" + text + "' is not a boolean (member '" + source.name + "').");
        }
        if (source.type.kind == TypeKind.Enum) {
            BigInteger named = source.type.enumDef.values.get(t);
            if (named != null) {
                return Literal.ofInt(named);
            }
        }
        boolean neg = false;
        String hexpart = t;
        if (hexpart.startsWith("-")) {
            neg = true;
            hexpart = hexpart.substring(1);
        }
        if (hexpart.startsWith("0x")) {
            String digits = hexpart.substring(2);
            if (!digits.isEmpty() && isAllHex(digits)) {
                BigInteger v = new BigInteger(digits, 16);
                return Literal.ofInt(neg ? v.negate() : v);
            }
        }
        String body = t.startsWith("-") ? t.substring(1) : t;
        if (!body.isEmpty() && isAllDigits(body)) {
            BigInteger v = new BigInteger(t);
            return Literal.ofInt(v);
        }
        if (source.type.kind == TypeKind.Enum) {
            throw new ScribeFormatException("When literal '" + text + "' is not a known "
                    + source.type.enumDef.underlying.wireName()
                    + " member name or number (member '" + source.name + "').");
        }
        throw new ScribeFormatException(
                "When literal '" + text + "' is not an integer (member '" + source.name + "').");
    }

    private static boolean isAllHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** Parses a field's {@code when} condition against its model.
     *
     * @param field the member carrying the when expression
     * @param model the owning model definition
     * @return the parsed condition
     */
    public static Condition parseWhen(FieldDef field, ModelDef model) {
        String raw = field.when == null ? "" : field.when;
        String text = raw.trim();
        String sourcePart;
        Op op = null;
        String litText = null;
        int eqIdx = text.indexOf("==");
        int neIdx = text.indexOf("!=");
        if (eqIdx >= 0) {
            sourcePart = text.substring(0, eqIdx);
            op = Op.Eq;
            litText = text.substring(eqIdx + 2);
        } else if (neIdx >= 0) {
            sourcePart = text.substring(0, neIdx);
            op = Op.Ne;
            litText = text.substring(neIdx + 2);
        } else {
            sourcePart = text;
        }
        String sourceName = sourcePart.trim();
        if (sourceName.isEmpty() || !isIdentifier(sourceName)) {
            throw new ScribeFormatException(
                    "Invalid when condition '" + raw + "' on member '" + field.name + "'.");
        }
        FieldDef source = model.field(sourceName);
        if (source == null) {
            throw new ScribeFormatException("When on member '" + field.name
                    + "' refers to unknown member '" + sourceName + "'.");
        }
        if (op == null) {
            return new Condition(sourceName, Op.Truthy, null);
        }
        return new Condition(sourceName, op, parseLiteral(litText.trim(), source));
    }

    private static boolean isIdentifier(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_';
            if (!ok) {
                return false;
            }
        }
        char first = s.charAt(0);
        return !(first >= '0' && first <= '9');
    }

    /** Evaluates a condition against a partially built row.
     *
     * @param condition the condition to evaluate
     * @param row the model row read/written so far
     * @return true if the condition holds for row
     */
    public static boolean evaluateWhen(Condition condition, Map<String, Object> row) {
        Object v = row == null ? null : row.get(condition.source);
        switch (condition.op) {
            case Truthy:
                if (v instanceof Boolean) {
                    return ((Boolean) v).booleanValue();
                }
                BigInteger b = Primitives.valueToBigInteger(v);
                return b != null && b.signum() != 0;
            case Eq:
            case Ne:
            default:
                boolean eq;
                Literal lit = condition.literal;
                if (lit != null && lit.isBool && v instanceof Boolean) {
                    eq = lit.boolValue == ((Boolean) v).booleanValue();
                } else if (lit != null && !lit.isBool) {
                    BigInteger actual = Primitives.valueToBigInteger(v);
                    eq = actual != null && actual.equals(lit.intValue);
                } else if (lit != null && lit.isBool) {
                    BigInteger actual = Primitives.valueToBigInteger(v);
                    eq = actual != null && (lit.boolValue == (actual.signum() != 0));
                } else {
                    eq = false;
                }
                return condition.op == Op.Eq ? eq : !eq;
        }
    }

    /** Canonical {@code when} text for layout hashing (mirrors the .NET plan
     *  text: bool sources keep the bare/equality form, integral bare becomes
     *
     * @param field the member carrying the when expression
     * @param model the owning model definition
     * @return the canonical text form of the condition
     *  {@code != 0}). */
    public static String canonicalWhen(FieldDef field, ModelDef model) {
        Condition condition = parseWhen(field, model);
        FieldDef source = model.field(condition.source);
        boolean isBool = source != null && sourceIsBool(source);
        if (isBool) {
            switch (condition.op) {
                case Truthy:
                    return condition.source;
                case Eq:
                    return condition.source + " == " + literalBool(condition.literal);
                case Ne:
                    return condition.source + " != " + literalBool(condition.literal);
                default:
                    return condition.source;
            }
        }
        switch (condition.op) {
            case Truthy:
                return condition.source + " != 0";
            case Eq:
                return condition.source + " == " + literalText(condition.literal);
            case Ne:
                return condition.source + " != " + literalText(condition.literal);
            default:
                return condition.source;
        }
    }

    private static String literalBool(Literal lit) {
        return lit != null && lit.isBool && lit.boolValue ? "true" : "false";
    }

    private static String literalText(Literal lit) {
        if (lit == null) {
            return "";
        }
        if (lit.isBool) {
            return lit.boolValue ? "true" : "false";
        }
        return lit.intValue.toString();
    }
}
