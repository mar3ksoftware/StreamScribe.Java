package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON projection of models (mirrors .NET {@code ScribeJson} and the other
 *  ports): member names become property names in declaration order;
 *  when-gated members are omitted when false; optional members are omitted
 *  at their type default and default when absent; unknown properties are
 *  ignored. Unions are {@code {"tag": "<CaseName>", "value": {...}}}; bytes
 *  are base64; enums are numbers; guid/datetime/timespan/datetimeoffset/char
 *  are strings. Non-finite floats and converter members throw.
 *
 *  <p>64-bit integers/decimals cross as JSON numbers, so values beyond the
 *  safe-integer range (±2^53) throw on write rather than losing precision.
 *  The JSON parser/serializer is hand-written (numbers keep their raw token
 *  on parse).</p> */
public final class ScribeJson {
    private ScribeJson() {
    }

    /** A parsed JSON value. Numbers retain their raw token text. */
    public static final class JsonValue {
        /** The JSON kind. */
        public enum Kind { Null, Bool, Number, Str, Array, Object }

        /** The kind of this value. */
        public final Kind kind;
        /** Boolean payload (Bool kind). */
        public final boolean boolValue;
        /** Raw token (Number) or decoded string (Str). */
        public final String stringValue;
        /** Items (Array kind). */
        public final List<JsonValue> items;
        /** Entries in document order (Object kind). */
        public final LinkedHashMap<String, JsonValue> entries;

        private JsonValue(Kind kind, boolean boolValue, String stringValue,
                          List<JsonValue> items, LinkedHashMap<String, JsonValue> entries) {
            this.kind = kind;
            this.boolValue = boolValue;
            this.stringValue = stringValue;
            this.items = items;
            this.entries = entries;
        }

        /** The null value.
         *
         * @return the JSON null value
         */
        public static JsonValue nullValue() {
            return new JsonValue(Kind.Null, false, null, null, null);
        }

        /** A boolean value.
         *
         * @param b the boolean value
         * @return a JSON boolean value wrapping b
         */
        public static JsonValue bool(boolean b) {
            return new JsonValue(Kind.Bool, b, null, null, null);
        }

        /** A number value from a raw token.
         *
         * @param raw the raw JSON number text
         * @return a JSON number value
         */
        public static JsonValue number(String raw) {
            return new JsonValue(Kind.Number, false, raw, null, null);
        }

        /** A string value.
         *
         * @param s the string value
         * @return a JSON string value wrapping s
         */
        public static JsonValue str(String s) {
            return new JsonValue(Kind.Str, false, s, null, null);
        }

        /** An array value.
         *
         * @param items the element values
         * @return a JSON array value
         */
        public static JsonValue array(List<JsonValue> items) {
            return new JsonValue(Kind.Array, false, null, items, null);
        }

        /** An object value.
         *
         * @param entries the object entries, in order
         * @return a JSON object value
         */
        public static JsonValue object(LinkedHashMap<String, JsonValue> entries) {
            return new JsonValue(Kind.Object, false, null, null, entries);
        }

        /** Parses JSON text.
         *
         * @param text the JSON text to parse
         * @return the parsed JSON value
         */
        public static JsonValue parse(String text) {
            JsonParser p = new JsonParser(text.toCharArray());
            p.skipWs();
            JsonValue v = p.parseValue();
            p.skipWs();
            if (p.pos != p.chars.length) {
                throw invalidJson("trailing characters after value");
            }
            return v;
        }

        /** Serializes compactly (no spaces), like {@code JSON.stringify(v)}.
         *
         * @return the compact JSON text
         */
        public String toCompact() {
            StringBuilder out = new StringBuilder();
            writeTo(out, false, 0);
            return out.toString();
        }

        /** Serializes with two-space indentation, like {@code JSON.stringify(v, null, 2)}.
         *
         * @return the indented JSON text
         */
        public String toIndented() {
            StringBuilder out = new StringBuilder();
            writeTo(out, true, 0);
            return out.toString();
        }

        private void writeTo(StringBuilder out, boolean indented, int depth) {
            switch (this.kind) {
                case Null:
                    out.append("null");
                    break;
                case Bool:
                    out.append(this.boolValue ? "true" : "false");
                    break;
                case Number:
                    out.append(this.stringValue);
                    break;
                case Str:
                    out.append(quoteJsonString(this.stringValue));
                    break;
                case Array:
                    if (this.items.isEmpty()) {
                        out.append("[]");
                        return;
                    }
                    out.append('[');
                    for (int i = 0; i < this.items.size(); i++) {
                        if (i > 0) {
                            out.append(',');
                        }
                        if (indented) {
                            out.append('\n');
                            appendIndent(out, depth + 1);
                        }
                        this.items.get(i).writeTo(out, indented, depth + 1);
                    }
                    if (indented) {
                        out.append('\n');
                        appendIndent(out, depth);
                    }
                    out.append(']');
                    break;
                case Object:
                    if (this.entries.isEmpty()) {
                        out.append("{}");
                        return;
                    }
                    out.append('{');
                    boolean first = true;
                    for (Map.Entry<String, JsonValue> e : this.entries.entrySet()) {
                        if (!first) {
                            out.append(',');
                        }
                        first = false;
                        if (indented) {
                            out.append('\n');
                            appendIndent(out, depth + 1);
                        }
                        out.append(quoteJsonString(e.getKey()));
                        out.append(':');
                        if (indented) {
                            out.append(' ');
                        }
                        e.getValue().writeTo(out, indented, depth + 1);
                    }
                    if (indented) {
                        out.append('\n');
                        appendIndent(out, depth);
                    }
                    out.append('}');
                    break;
                default:
                    break;
            }
        }

        private static void appendIndent(StringBuilder out, int depth) {
            for (int i = 0; i < depth; i++) {
                out.append("  ");
            }
        }

        /** Looks up a key in an object value, or null.
         *
         * @param key the property name to look up
         * @return the property value, or null if absent
         */
        public JsonValue get(String key) {
            return this.kind == Kind.Object ? this.entries.get(key) : null;
        }
    }

    private static ScribeFormatException invalidJson(String detail) {
        return new ScribeFormatException("Invalid JSON: " + detail);
    }

    private static final class JsonParser {
        final char[] chars;
        int pos;

        JsonParser(char[] chars) {
            this.chars = chars;
        }

        void skipWs() {
            while (this.pos < this.chars.length) {
                char c = this.chars[this.pos];
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    this.pos++;
                } else {
                    break;
                }
            }
        }

        char peek() {
            return this.pos < this.chars.length ? this.chars[this.pos] : '\0';
        }

        boolean hasPeek() {
            return this.pos < this.chars.length;
        }

        JsonValue parseValue() {
            if (!hasPeek()) {
                throw invalidJson("unexpected character");
            }
            char c = peek();
            switch (c) {
                case '{':
                    return parseObject();
                case '[':
                    return parseArray();
                case '"':
                    return JsonValue.str(parseString());
                case 't':
                    expectWord("true");
                    return JsonValue.bool(true);
                case 'f':
                    expectWord("false");
                    return JsonValue.bool(false);
                case 'n':
                    expectWord("null");
                    return JsonValue.nullValue();
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return parseNumber();
                    }
                    throw invalidJson("unexpected character");
            }
        }

        void expectWord(String word) {
            for (int i = 0; i < word.length(); i++) {
                if (!hasPeek() || peek() != word.charAt(i)) {
                    throw invalidJson("invalid literal");
                }
                this.pos++;
            }
        }

        JsonValue parseObject() {
            this.pos++; // {
            LinkedHashMap<String, JsonValue> entries = new LinkedHashMap<String, JsonValue>();
            skipWs();
            if (hasPeek() && peek() == '}') {
                this.pos++;
                return JsonValue.object(entries);
            }
            while (true) {
                skipWs();
                if (!hasPeek() || peek() != '"') {
                    throw invalidJson("object key must be a string");
                }
                String key = parseString();
                skipWs();
                if (!hasPeek() || peek() != ':') {
                    throw invalidJson("expected ':' after object key");
                }
                this.pos++;
                skipWs();
                JsonValue value = parseValue();
                entries.put(key, value);
                skipWs();
                if (hasPeek() && peek() == ',') {
                    this.pos++;
                } else if (hasPeek() && peek() == '}') {
                    this.pos++;
                    return JsonValue.object(entries);
                } else {
                    throw invalidJson("expected ',' or '}' in object");
                }
            }
        }

        JsonValue parseArray() {
            this.pos++; // [
            List<JsonValue> items = new ArrayList<JsonValue>();
            skipWs();
            if (hasPeek() && peek() == ']') {
                this.pos++;
                return JsonValue.array(items);
            }
            while (true) {
                skipWs();
                items.add(parseValue());
                skipWs();
                if (hasPeek() && peek() == ',') {
                    this.pos++;
                } else if (hasPeek() && peek() == ']') {
                    this.pos++;
                    return JsonValue.array(items);
                } else {
                    throw invalidJson("expected ',' or ']' in array");
                }
            }
        }

        String parseString() {
            // assumes current char is '"'
            this.pos++;
            StringBuilder out = new StringBuilder();
            while (true) {
                if (!hasPeek()) {
                    throw invalidJson("unterminated string");
                }
                char c = this.chars[this.pos++];
                if (c == '"') {
                    return out.toString();
                }
                if (c == '\\') {
                    if (!hasPeek()) {
                        throw invalidJson("unterminated escape");
                    }
                    char esc = this.chars[this.pos++];
                    switch (esc) {
                        case '"': out.append('"'); break;
                        case '\\': out.append('\\'); break;
                        case '/': out.append('/'); break;
                        case 'b': out.append('\b'); break;
                        case 'f': out.append('\f'); break;
                        case 'n': out.append('\n'); break;
                        case 'r': out.append('\r'); break;
                        case 't': out.append('\t'); break;
                        case 'u': {
                            int hi = parseHex4();
                            if (hi >= 0xd800 && hi < 0xdc00) {
                                if (hasPeek() && peek() == '\\') {
                                    this.pos++;
                                    if (hasPeek() && peek() == 'u') {
                                        this.pos++;
                                        int lo = parseHex4();
                                        if (lo >= 0xdc00 && lo < 0xe000) {
                                            int cp = 0x10000 + ((hi - 0xd800) << 10) + (lo - 0xdc00);
                                            out.appendCodePoint(cp);
                                        } else {
                                            out.append('\ufffd');
                                            appendCodePointOrReplacement(out, lo);
                                        }
                                    } else {
                                        throw invalidJson("invalid surrogate escape");
                                    }
                                } else {
                                    out.append('\ufffd');
                                }
                            } else {
                                appendCodePointOrReplacement(out, hi);
                            }
                            break;
                        }
                        default:
                            throw invalidJson("invalid escape");
                    }
                } else if (c < 0x20) {
                    throw invalidJson("control character in string");
                } else {
                    out.append(c);
                }
            }
        }

        private void appendCodePointOrReplacement(StringBuilder out, int cp) {
            if (cp >= 0 && cp <= 0x10ffff && !(cp >= 0xd800 && cp <= 0xdfff)) {
                out.appendCodePoint(cp);
            } else {
                out.append('\ufffd');
            }
        }

        int parseHex4() {
            int v = 0;
            for (int i = 0; i < 4; i++) {
                if (!hasPeek()) {
                    throw invalidJson("unterminated \\u escape");
                }
                char c = this.chars[this.pos++];
                int digit = Character.digit(c, 16);
                if (digit < 0) {
                    throw invalidJson("invalid hex digit");
                }
                v = v * 16 + digit;
            }
            return v;
        }

        JsonValue parseNumber() {
            int start = this.pos;
            if (peek() == '-') {
                this.pos++;
            }
            if (hasPeek() && peek() == '0') {
                this.pos++;
            } else if (hasPeek() && peek() >= '0' && peek() <= '9') {
                while (hasPeek() && peek() >= '0' && peek() <= '9') {
                    this.pos++;
                }
            } else {
                throw invalidJson("invalid number");
            }
            if (hasPeek() && peek() == '.') {
                this.pos++;
                if (!hasPeek() || peek() < '0' || peek() > '9') {
                    throw invalidJson("invalid number fraction");
                }
                while (hasPeek() && peek() >= '0' && peek() <= '9') {
                    this.pos++;
                }
            }
            if (hasPeek() && (peek() == 'e' || peek() == 'E')) {
                this.pos++;
                if (hasPeek() && (peek() == '+' || peek() == '-')) {
                    this.pos++;
                }
                if (!hasPeek() || peek() < '0' || peek() > '9') {
                    throw invalidJson("invalid number exponent");
                }
                while (hasPeek() && peek() >= '0' && peek() <= '9') {
                    this.pos++;
                }
            }
            return JsonValue.number(new String(this.chars, start, this.pos - start));
        }
    }

    /** Quotes a string as a JSON string literal (JS-compatible escaping of
 *
 * @param s the string to quote
 * @return the quoted, escaped JSON string literal
     *  control characters, quote and backslash; non-ASCII passes through). */
    public static String quoteJsonString(String s) {
        StringBuilder out = new StringBuilder(s.length() + 2);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", Integer.valueOf(c)));
                    } else {
                        out.append(c);
                    }
                    break;
            }
        }
        out.append('"');
        return out.toString();
    }

    private static final char[] BASE64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    /** Encodes bytes as base64 (with padding).
     *
     * @param bytes the bytes to encode
     * @return the Base64 text
     */
    public static String bytesToBase64(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < bytes.length) {
            int a = bytes[i] & 0xff;
            int b = i + 1 < bytes.length ? bytes[i + 1] & 0xff : 0;
            int c = i + 2 < bytes.length ? bytes[i + 2] & 0xff : 0;
            out.append(BASE64_ALPHABET[a >> 2]);
            out.append(BASE64_ALPHABET[((a & 3) << 4) | (b >> 4)]);
            if (i + 1 < bytes.length) {
                out.append(BASE64_ALPHABET[((b & 15) << 2) | (c >> 6)]);
            } else {
                out.append('=');
            }
            if (i + 2 < bytes.length) {
                out.append(BASE64_ALPHABET[c & 63]);
            } else {
                out.append('=');
            }
            i += 3;
        }
        return out.toString();
    }

    /** Decodes a base64 string (whitespace/non-alphabet characters are skipped,
 *
 * @param text the Base64 text to decode
 * @param label the member label for error messages
 * @return the decoded bytes
     *  like the other ports). */
    public static byte[] base64ToBytes(String text, String label) {
        StringBuilder cleanBuilder = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '+' || c == '/' || c == '=') {
                cleanBuilder.append(c);
            }
        }
        String clean = cleanBuilder.toString();
        if (clean.length() % 4 != 0) {
            throw badBase64(label);
        }
        int padding = 0;
        for (int i = clean.length() - 1; i >= 0 && clean.charAt(i) == '='; i--) {
            padding++;
        }
        if (padding > 2 || clean.substring(0, clean.length() - padding).contains("=")) {
            throw badBase64(label);
        }
        byte[] out = new byte[clean.length() / 4 * 3];
        int outLen = 0;
        int i = 0;
        while (i < clean.length()) {
            int a = base64Value(clean.charAt(i), label);
            int b = base64Value(clean.charAt(i + 1), label);
            Integer c = clean.charAt(i + 2) == '=' ? null : Integer.valueOf(base64Value(clean.charAt(i + 2), label));
            Integer d = clean.charAt(i + 3) == '=' ? null : Integer.valueOf(base64Value(clean.charAt(i + 3), label));
            out[outLen++] = (byte) ((a << 2) | (b >> 4));
            if (c != null) {
                out[outLen++] = (byte) (((b & 15) << 4) | (c.intValue() >> 2));
                if (d != null) {
                    out[outLen++] = (byte) (((c.intValue() & 3) << 6) | d.intValue());
                }
            }
            i += 4;
        }
        return Arrays.copyOf(out, outLen);
    }

    private static ScribeFormatException badBase64(String label) {
        return new ScribeFormatException("Member '" + label + "' must be a base64 string.");
    }

    private static int base64Value(char c, String label) {
        if (c >= 'A' && c <= 'Z') {
            return c - 'A';
        }
        if (c >= 'a' && c <= 'z') {
            return c - 'a' + 26;
        }
        if (c >= '0' && c <= '9') {
            return c - '0' + 52;
        }
        if (c == '+') {
            return 62;
        }
        if (c == '/') {
            return 63;
        }
        throw badBase64(label);
    }

    private static final BigInteger MAX_SAFE_INTEGER = BigInteger.valueOf(9007199254740991L);

    private static void throwIfConverter(TypeOptions t, String label) {
        if (t.converter != null || t.converterName != null || t.kind == TypeKind.Custom) {
            throw new ScribeFormatException("Member '" + label
                    + "' uses a converter, which JSON serialization does not support.");
        }
    }

    private static ScribeFormatException nullMember(String label) {
        return new ScribeFormatException("Member '" + label + "' is null.");
    }

    private static boolean valuesEqual(Object a, Object b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (a instanceof byte[] && b instanceof byte[]) {
            return Arrays.equals((byte[]) a, (byte[]) b);
        }
        if (a instanceof Number && b instanceof Number && !(a instanceof BigDecimal) && !(b instanceof BigDecimal)) {
            BigInteger ai = Primitives.valueToBigInteger(a);
            BigInteger bi = Primitives.valueToBigInteger(b);
            if (ai != null && bi != null) {
                return ai.equals(bi);
            }
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        if (a instanceof Map && b instanceof Map) {
            Map<?, ?> ma = (Map<?, ?>) a;
            Map<?, ?> mb = (Map<?, ?>) b;
            if (!ma.keySet().equals(mb.keySet())) {
                return false;
            }
            for (Object k : ma.keySet()) {
                if (!valuesEqual(ma.get(k), mb.get(k))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof List && b instanceof List) {
            List<?> la = (List<?>) a;
            List<?> lb = (List<?>) b;
            if (la.size() != lb.size()) {
                return false;
            }
            for (int i = 0; i < la.size(); i++) {
                if (!valuesEqual(la.get(i), lb.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return a.equals(b);
    }

    private static boolean isDefaultValue(Object value, TypeOptions t) {
        if (t.kind == TypeKind.Bytes && value instanceof byte[]) {
            return ((byte[]) value).length == 0;
        }
        if (t.kind == TypeKind.Array && value instanceof List) {
            return ((List<?>) value).isEmpty();
        }
        return valuesEqual(value, TypeResolution.defaultValueFor(t));
    }

    private static ScalarType underlyingOf(TypeOptions t) {
        if (t.kind == TypeKind.Scalar) {
            return t.scalar;
        }
        if (t.kind == TypeKind.Enum) {
            return t.enumDef.underlying;
        }
        return ScalarType.Int32;
    }

    private static String formatJsonNumber(double f) {
        if (f == Math.floor(f) && Math.abs(f) < 1e21) {
            return Long.toString((long) f);
        }
        return Double.toString(f);
    }

    private static JsonValue writeScalarJson(TypeOptions t, Object value, String label) {
        ScalarType scalar = underlyingOf(t);
        if (value == null) {
            throw nullMember(label);
        }
        switch (scalar) {
            case Bool:
                if (value instanceof Boolean) {
                    return JsonValue.bool(((Boolean) value).booleanValue());
                }
                throw new ScribeFormatException("Member '" + label + "' must be a boolean.");
            case Byte:
            case SByte:
            case Int16:
            case UInt16:
            case Int32:
            case UInt32: {
                BigInteger v = Primitives.valueToBigInteger(value);
                if (v == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be a finite number.");
                }
                if (v.compareTo(MAX_SAFE_INTEGER) > 0 || v.compareTo(MAX_SAFE_INTEGER.negate()) < 0) {
                    throw new ScribeFormatException(
                            "Member '" + label + "' exceeds the safe integer range for JSON.");
                }
                return JsonValue.number(v.toString());
            }
            case Int64:
            case UInt64: {
                BigInteger v = Primitives.valueToBigInteger(value);
                if (v == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be an integer.");
                }
                if (v.compareTo(MAX_SAFE_INTEGER) > 0 || v.compareTo(MAX_SAFE_INTEGER.negate()) < 0) {
                    throw new ScribeFormatException(
                            "Member '" + label + "' exceeds the safe integer range for JSON.");
                }
                return JsonValue.number(v.toString());
            }
            case Float16:
            case Float32:
            case Float64: {
                Double f = Primitives.valueToDouble(value);
                if (f == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be a finite number.");
                }
                if (!Double.isFinite(f.doubleValue())) {
                    throw new ScribeFormatException("Member '" + label
                            + "' has a non-finite floating-point value, which JSON cannot represent.");
                }
                return JsonValue.number(formatJsonNumber(f.doubleValue()));
            }
            case Char: {
                String ch;
                if (value instanceof Character) {
                    ch = value.toString();
                } else if (value instanceof String) {
                    String s = (String) value;
                    if (s.codePointCount(0, s.length()) != 1) {
                        throw new ScribeFormatException(
                                "Member '" + label + "' must be a single-character string.");
                    }
                    ch = s;
                } else {
                    BigInteger code = Primitives.valueToBigInteger(value);
                    if (code == null) {
                        throw new ScribeFormatException(
                                "Member '" + label + "' must be a single-character string.");
                    }
                    int unit = code.intValue() & 0xffff;
                    ch = (unit >= 0xd800 && unit <= 0xdfff) ? "\ufffd" : String.valueOf((char) unit);
                }
                return JsonValue.str(ch);
            }
            case Guid:
                if (value instanceof ScribeGuid) {
                    return JsonValue.str(value.toString());
                }
                if (value instanceof String) {
                    return JsonValue.str(ScribeGuid.parse((String) value).toString());
                }
                throw new ScribeFormatException("Member '" + label + "' must be a GUID string.");
            case DateTime: {
                Long ticks = Primitives.valueToLong(value);
                if (ticks == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be a Date.");
                }
                return JsonValue.str(Times.formatDateTimeIsoUtc(ticks.longValue()));
            }
            case TimeSpan: {
                Long ticks = Primitives.valueToLong(value);
                if (ticks == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be a TimeSpan string.");
                }
                return JsonValue.str(Times.formatTimespanTicks(ticks.longValue()));
            }
            case DateTimeOffset:
                if (value instanceof ScribeDateTimeOffset) {
                    return JsonValue.str(Times.formatDateTimeOffsetJson((ScribeDateTimeOffset) value));
                }
                throw new ScribeFormatException(
                        "Member '" + label + "' must be a DateTimeOffset value.");
            case Decimal: {
                Double f;
                if (value instanceof BigDecimal) {
                    f = Double.valueOf(((BigDecimal) value).doubleValue());
                } else {
                    f = Primitives.valueToDouble(value);
                }
                if (f == null) {
                    throw new ScribeFormatException("Member '" + label + "' must be a finite decimal.");
                }
                if (!Double.isFinite(f.doubleValue())) {
                    throw new ScribeFormatException("Member '" + label + "' must be a finite decimal.");
                }
                return JsonValue.number(formatJsonNumber(f.doubleValue()));
            }
            default:
                throw new ScribeFormatException(
                        "Member '" + label + "' has unsupported type '" + scalar.wireName() + "'.");
        }
    }

    private static BigInteger jsonNumberAsBigInteger(JsonValue json, String label) {
        if (json.kind != JsonValue.Kind.Number) {
            throw new ScribeFormatException("Member '" + label + "' must be an integer.");
        }
        String raw = json.stringValue;
        try {
            return new BigInteger(raw);
        } catch (NumberFormatException e) {
            try {
                double f = Double.parseDouble(raw);
                if (f == Math.floor(f) && Double.isFinite(f)) {
                    return BigInteger.valueOf((long) f);
                }
            } catch (NumberFormatException ignored) {
                // fall through to the format error below
            }
            throw new ScribeFormatException("Member '" + label + "' must be an integer.");
        }
    }

    private static double jsonNumberAsDouble(JsonValue json, String label) {
        if (json.kind != JsonValue.Kind.Number) {
            throw new ScribeFormatException("Member '" + label + "' must be a JSON number.");
        }
        try {
            return Double.parseDouble(json.stringValue);
        } catch (NumberFormatException e) {
            throw new ScribeFormatException("Member '" + label + "' must be a JSON number.");
        }
    }

    private static Object readScalarJson(TypeOptions t, JsonValue json, String label) {
        ScalarType scalar = underlyingOf(t);
        switch (scalar) {
            case Bool:
                if (json.kind == JsonValue.Kind.Bool) {
                    return Boolean.valueOf(json.boolValue);
                }
                throw new ScribeFormatException("Member '" + label + "' must be a JSON boolean.");
            case Byte:
            case SByte:
            case Int16:
            case UInt16:
            case Int32:
            case UInt32: {
                BigInteger v = jsonNumberAsBigInteger(json, label);
                switch (scalar) {
                    case Byte:
                        return Byte.valueOf(v.byteValue());
                    case SByte:
                        return Byte.valueOf(v.byteValue());
                    case Int16:
                        return Short.valueOf(v.shortValue());
                    case UInt16:
                        return Integer.valueOf(v.intValue());
                    case UInt32:
                        return Long.valueOf(v.longValue());
                    default:
                        return Integer.valueOf(v.intValue());
                }
            }
            case Int64:
            case UInt64: {
                BigInteger v = jsonNumberAsBigInteger(json, label);
                return scalar == ScalarType.UInt64 ? (Object) v : (Object) Long.valueOf(v.longValue());
            }
            case Float16: {
                double f = jsonNumberAsDouble(json, label);
                return new Float16(Float16Util.f32ToF16Bits((float) f));
            }
            case Float32:
                return Float.valueOf((float) jsonNumberAsDouble(json, label));
            case Float64:
                return Double.valueOf(jsonNumberAsDouble(json, label));
            case Char:
                if (json.kind == JsonValue.Kind.Str) {
                    String s = json.stringValue;
                    if (s.codePointCount(0, s.length()) == 1) {
                        int cp = s.codePointAt(0);
                        return cp <= 0xffff ? (Object) Character.valueOf((char) cp)
                                : (Object) Integer.valueOf(cp);
                    }
                }
                throw new ScribeFormatException(
                        "Member '" + label + "' must be a single-character string.");
            case Guid:
                if (json.kind == JsonValue.Kind.Str) {
                    return ScribeGuid.parse(json.stringValue);
                }
                throw new ScribeFormatException("Member '" + label + "' must be a GUID string.");
            case DateTime:
                if (json.kind == JsonValue.Kind.Str) {
                    try {
                        return Long.valueOf(Times.parseDateTimeOffsetText(json.stringValue).utcTicks);
                    } catch (RuntimeException e) {
                        throw new ScribeFormatException("Member '" + label
                                + "' must be an ISO 8601 date-time string.");
                    }
                }
                throw new ScribeFormatException(
                        "Member '" + label + "' must be an ISO 8601 date-time string.");
            case TimeSpan:
                if (json.kind == JsonValue.Kind.Str) {
                    try {
                        return Long.valueOf(Times.parseTimespanTicks(json.stringValue));
                    } catch (RuntimeException e) {
                        throw new ScribeFormatException(
                                "Member '" + label + "' must be a TimeSpan string.");
                    }
                }
                throw new ScribeFormatException("Member '" + label + "' must be a TimeSpan string.");
            case DateTimeOffset:
                if (json.kind == JsonValue.Kind.Str) {
                    try {
                        return Times.parseDateTimeOffsetText(json.stringValue);
                    } catch (RuntimeException e) {
                        throw new ScribeFormatException("Member '" + label
                                + "' must be an ISO 8601 date-time string.");
                    }
                }
                throw new ScribeFormatException(
                        "Member '" + label + "' must be an ISO 8601 date-time string.");
            case Decimal: {
                double f = jsonNumberAsDouble(json, label);
                if (!Double.isFinite(f)) {
                    throw new ScribeFormatException(
                            "Member '" + label + "' must be a JSON number in decimal range.");
                }
                return ScribeDecimal.parse(json.stringValue);
            }
            default:
                throw new ScribeFormatException(
                        "Member '" + label + "' has unsupported type '" + scalar.wireName() + "'.");
        }
    }

    private static boolean isReferenceType(TypeOptions t) {
        switch (t.kind) {
            case Str:
            case Bytes:
            case Array:
            case Model:
            case Union:
                return true;
            default:
                return false;
        }
    }

    private static JsonValue writeValue(TypeOptions t, Object value, String label) {
        throwIfConverter(t, label);
        switch (t.kind) {
            case Str:
                if (value == null) {
                    throw nullMember(label);
                }
                return JsonValue.str(value instanceof String ? (String) value : String.valueOf(value));
            case Bytes:
                if (value == null) {
                    throw nullMember(label);
                }
                if (value instanceof byte[]) {
                    return JsonValue.str(bytesToBase64((byte[]) value));
                }
                throw new ScribeFormatException("Member '" + label + "' must be a Bytes value.");
            case Array: {
                if (value == null) {
                    throw nullMember(label);
                }
                List<Object> items = asObjectList(value, label);
                List<JsonValue> out = new ArrayList<JsonValue>();
                for (Object item : items) {
                    out.add(writeElement(t.element, item, label));
                }
                return JsonValue.array(out);
            }
            case Model:
                if (value instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> row = (Map<String, Object>) value;
                    return writeModelObject(t.modelDef, row);
                }
                throw new ScribeFormatException("Member '" + label
                        + "' is null. Nested model members must be non-null when serializing to JSON.");
            case Union:
                if (value instanceof UnionValue) {
                    UnionValue uv = (UnionValue) value;
                    return writeUnionObject(t.unionDef, uv.tag, uv.row, label);
                }
                throw new ScribeFormatException("Member '" + label
                        + "' is null. Nested model members must be non-null when serializing to JSON.");
            case Custom:
                throw new ScribeFormatException("Member '" + label
                        + "' uses a converter, which JSON serialization does not support.");
            case Scalar:
            case Enum:
            default:
                return writeScalarJson(t, value, label);
        }
    }

    private static JsonValue writeElement(TypeOptions t, Object value, String label) {
        throwIfConverter(t, label);
        switch (t.kind) {
            case Str:
                if (value == null) {
                    throw nullMember(label);
                }
                return JsonValue.str(value instanceof String ? (String) value : String.valueOf(value));
            case Bytes:
                if (value instanceof byte[]) {
                    return JsonValue.str(bytesToBase64((byte[]) value));
                }
                throw nullMember(label);
            case Model:
                if (value instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> row = (Map<String, Object>) value;
                    return writeModelObject(t.modelDef, row);
                }
                throw nullMember(label);
            case Union:
                if (value instanceof UnionValue) {
                    UnionValue uv = (UnionValue) value;
                    return writeUnionObject(t.unionDef, uv.tag, uv.row, label);
                }
                throw nullMember(label);
            case Array: {
                if (value == null) {
                    throw nullMember(label);
                }
                List<JsonValue> out = new ArrayList<JsonValue>();
                for (Object item : asObjectList(value, label)) {
                    out.add(writeElement(t.element, item, label));
                }
                return JsonValue.array(out);
            }
            case Custom:
                throw new ScribeFormatException("Member '" + label
                        + "' uses a converter, which JSON serialization does not support.");
            case Scalar:
            case Enum:
            default:
                return writeScalarJson(t, value, label);
        }
    }

    private static List<Object> asObjectList(Object value, String label) {
        if (value instanceof List) {
            return new ArrayList<Object>((List<?>) value);
        }
        throw new ScribeFormatException("Member '" + label + "' must be an array.");
    }

    private static JsonValue writeModelObject(ModelDef model, Map<String, Object> row) {
        LinkedHashMap<String, JsonValue> entries = new LinkedHashMap<String, JsonValue>();
        for (FieldDef field : ScribeModel.sortFields(model.fields)) {
            String label = model.name + "." + field.name;
            throwIfConverter(field.type, label);
            if (field.when != null) {
                WhenCondition.Condition condition = WhenCondition.parseWhen(field, model);
                if (!WhenCondition.evaluateWhen(condition, row)) {
                    continue;
                }
            }
            Object raw = row != null && row.containsKey(field.name)
                    ? row.get(field.name)
                    : TypeResolution.defaultValueFor(field.type);
            if (field.optional && isDefaultValue(raw, field.type)) {
                continue;
            }
            entries.put(field.name, writeValue(field.type, raw, label));
        }
        return JsonValue.object(entries);
    }

    private static JsonValue writeUnionObject(UnionDef union, int tag, Map<String, Object> row, String label) {
        ModelDef caseModel = union.caseModel(tag);
        if (caseModel == null) {
            throw new ScribeFormatException("Member '" + label + "' has unknown union tag "
                    + tag + " for union '" + union.name + "'.");
        }
        LinkedHashMap<String, JsonValue> entries = new LinkedHashMap<String, JsonValue>();
        entries.put("tag", JsonValue.str(ScribeSchema.shortName(caseModel.name)));
        entries.put("value", writeModelObject(caseModel, row));
        return JsonValue.object(entries);
    }

    private static Object readValue(TypeOptions t, JsonValue json, String label) {
        throwIfConverter(t, label);
        if (json.kind == JsonValue.Kind.Null) {
            if (isReferenceType(t)) {
                return null;
            }
            throw new ScribeFormatException("Member '" + label + "' must not be null.");
        }
        switch (t.kind) {
            case Str:
                if (json.kind == JsonValue.Kind.Str) {
                    return json.stringValue;
                }
                throw new ScribeFormatException("Member '" + label + "' must be a string.");
            case Bytes:
                if (json.kind == JsonValue.Kind.Str) {
                    return base64ToBytes(json.stringValue, label);
                }
                throw new ScribeFormatException("Member '" + label + "' must be a base64 string.");
            case Array: {
                if (json.kind != JsonValue.Kind.Array) {
                    throw new ScribeFormatException("Member '" + label + "' must be a JSON array.");
                }
                List<Object> out = new ArrayList<Object>();
                for (JsonValue item : json.items) {
                    out.add(readElement(t.element, item, label));
                }
                return out;
            }
            case Model:
                return readModelObject(t.modelDef, json, label);
            case Union:
                return readUnionObject(t.unionDef, json, label);
            case Custom:
                throw new ScribeFormatException("Member '" + label
                        + "' uses a converter, which JSON serialization does not support.");
            case Scalar:
            case Enum:
            default:
                return readScalarJson(t, json, label);
        }
    }

    private static Object readElement(TypeOptions t, JsonValue json, String label) {
        throwIfConverter(t, label);
        if (json.kind == JsonValue.Kind.Null) {
            if (isReferenceType(t)) {
                return null;
            }
            throw new ScribeFormatException("Member '" + label + "' must not be null.");
        }
        switch (t.kind) {
            case Str:
                if (json.kind == JsonValue.Kind.Str) {
                    return json.stringValue;
                }
                throw new ScribeFormatException("Member '" + label + "' must be a string.");
            case Bytes:
                if (json.kind == JsonValue.Kind.Str) {
                    return base64ToBytes(json.stringValue, label);
                }
                throw new ScribeFormatException("Member '" + label + "' must be a base64 string.");
            case Model:
                return readModelObject(t.modelDef, json, label);
            case Union:
                return readUnionObject(t.unionDef, json, label);
            case Array: {
                if (json.kind != JsonValue.Kind.Array) {
                    throw new ScribeFormatException("Member '" + label + "' must be a JSON array.");
                }
                List<Object> out = new ArrayList<Object>();
                for (JsonValue item : json.items) {
                    out.add(readElement(t.element, item, label));
                }
                return out;
            }
            case Custom:
                throw new ScribeFormatException("Member '" + label
                        + "' uses a converter, which JSON serialization does not support.");
            case Scalar:
            case Enum:
            default:
                return readScalarJson(t, json, label);
        }
    }

    private static LinkedHashMap<String, JsonValue> asJsonObject(JsonValue json, String label) {
        if (json.kind == JsonValue.Kind.Object) {
            return json.entries;
        }
        throw new ScribeFormatException("Member '" + label + "' must be a JSON object.");
    }

    private static Map<String, Object> readModelObject(ModelDef model, JsonValue json, String ownerLabel) {
        LinkedHashMap<String, JsonValue> entries = asJsonObject(json, ownerLabel);
        List<FieldDef> fields = ScribeModel.sortFields(model.fields);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        for (FieldDef field : fields) {
            String label = model.name + "." + field.name;
            throwIfConverter(field.type, label);
            out.put(field.name, TypeResolution.defaultValueFor(field.type));
        }
        for (FieldDef field : fields) {
            JsonValue jv = entries.get(field.name);
            if (jv != null) {
                String label = model.name + "." + field.name;
                out.put(field.name, readValue(field.type, jv, label));
            }
        }
        return out;
    }

    private static UnionValue readUnionObject(UnionDef union, JsonValue json, String label) {
        LinkedHashMap<String, JsonValue> entries = asJsonObject(json, label);
        JsonValue tagJson = entries.get("tag");
        String tagName;
        if (tagJson != null && tagJson.kind == JsonValue.Kind.Str) {
            tagName = tagJson.stringValue;
        } else {
            throw new ScribeFormatException(
                    "Union '" + label + "' is missing its \"tag\" property.");
        }
        Integer matchedTag = null;
        ModelDef caseModel = null;
        for (Map.Entry<Integer, ModelDef> e : union.cases.entrySet()) {
            if (ScribeSchema.shortName(e.getValue().name).equals(tagName)) {
                matchedTag = e.getKey();
                caseModel = e.getValue();
                break;
            }
        }
        if (caseModel == null) {
            throw new ScribeFormatException(
                    "Unknown union case '" + tagName + "' for '" + union.name + "'.");
        }
        JsonValue valueJson = entries.get("value");
        if (valueJson == null) {
            throw new ScribeFormatException(
                    "Union case '" + tagName + "' is missing its \"value\" property.");
        }
        Map<String, Object> row = readModelObject(caseModel, valueJson, label);
        return new UnionValue(matchedTag.intValue(), row);
    }

    /** Options for {@link #serializeJson}. */
    public static final class JsonSerializeOptions {
        /** Pretty-print with two-space indentation when true (default compact). */
        public boolean indented;

        /** Creates default options. */
        public JsonSerializeOptions() {
        }
    }

    /** Serializes a model value to JSON text (see class docs for the mapping).
     *  {@code target} may be a model or a union root; the value for a union
     *
     * @param target the model type to serialize as
     * @param value the model instance (row map or POJO)
     * @return the JSON text
     *  root is a {@link UnionValue}. */
    public static String serializeJson(LayoutTarget target, Object value) {
        return serializeJsonWithOptions(target, value, new JsonSerializeOptions());
    }

    /** {@link #serializeJson} with options.
     *
     * @param target the model type to serialize as
     * @param value the model instance (row map or POJO)
     * @param options codec options
     * @return the JSON text
     */
    public static String serializeJsonWithOptions(LayoutTarget target, Object value, JsonSerializeOptions options) {
        if (value == null) {
            throw new ScribeFormatException("serializeJson expects a non-null model value.");
        }
        JsonValue projected;
        if (target.isModel()) {
            if (value instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> row = (Map<String, Object>) value;
                projected = writeModelObject(target.model, row);
            } else {
                throw new ScribeFormatException("serializeJson expects a model value.");
            }
        } else {
            if (value instanceof UnionValue) {
                UnionValue uv = (UnionValue) value;
                projected = writeUnionObject(target.union, uv.tag, uv.row, target.union.name);
            } else {
                throw new ScribeFormatException("serializeJson expects a union value.");
            }
        }
        return options.indented ? projected.toIndented() : projected.toCompact();
    }

    /** Deserializes JSON text into a model value. Literal {@code null} JSON
     *  yields null. Unknown properties are ignored; missing properties keep
     *
     * @param target the model type to deserialize as
     * @param json the JSON text
     * @return the decoded model instance
     *  type defaults. */
    public static Object deserializeJson(LayoutTarget target, String json) {
        JsonValue parsed = JsonValue.parse(json);
        if (parsed.kind == JsonValue.Kind.Null) {
            return null;
        }
        if (target.isModel()) {
            return readModelObject(target.model, parsed, target.model.name);
        }
        return readUnionObject(target.union, parsed, target.union.name);
    }

    /** {@link #serializeJson} for a union root.
     *
     * @param union the union definition
     * @param value the union value
     * @return the JSON text
     */
    public static String serializeJsonUnion(UnionDef union, Object value) {
        return serializeJson(LayoutTarget.ofUnion(union), value);
    }

    /** {@link #deserializeJson} for a union root.
     *
     * @param union the union definition
     * @param json the JSON text
     * @return the decoded union value
     */
    public static Object deserializeJsonUnion(UnionDef union, String json) {
        return deserializeJson(LayoutTarget.ofUnion(union), json);
    }
}
