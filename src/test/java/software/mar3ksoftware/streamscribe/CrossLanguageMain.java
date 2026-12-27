package software.mar3ksoftware.streamscribe;

import java.io.File;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cross-language integration adapter (Java port), driven by
 * {@code tools/cross-language/run.py} in the StreamScribe (.NET) repo.
 * Lives in test sources so it never ships in the jar:
 * <pre>
 *   mvn -q test-compile
 *   java -cp target/classes:target/test-classes \
 *     software.mar3ksoftware.streamscribe.CrossLanguageMain \
 *     encode &lt;corpus.json&gt; &lt;out.json&gt;
 *   ... verify &lt;corpus.json&gt; &lt;exchangeDir&gt; &lt;out.json&gt;
 * </pre>
 *
 * encode: for every corpus case, encode the row and report the hex bytes,
 * plus decodeOk (decode corpus hex -&gt; re-encode == corpus hex) and shortOk
 * (decode shortHex -&gt; re-encode starts with shortHex; null when no short form).
 * verify: for every {@code <exchangeDir>/<sourcePort>/<case>.bin}, decode
 * with this port and re-encode; ok = re-encoded bytes == the file bytes.
 * This is the port-vs-port leg: bytes written by other ports must decode
 * and re-encode identically here.
 */
@SuppressWarnings("unchecked")
public final class CrossLanguageMain {

    private CrossLanguageMain() {
    }

    // ------------------------------------------------------------------ JSON

    /** Minimal JSON parser (the JDK has none): Map/List/String/Long/BigInteger/Double/Boolean/null. */
    static final class JsonParser {
        private final String s;
        private int pos;

        JsonParser(String s) {
            this.s = s;
        }

        Object parse() {
            Object v = value();
            ws();
            if (pos != s.length()) {
                throw new IllegalArgumentException("trailing characters at " + pos);
            }
            return v;
        }

        private void ws() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
                pos++;
            }
        }

        private Object value() {
            ws();
            if (pos >= s.length()) {
                throw new IllegalArgumentException("unexpected end of JSON");
            }
            char c = s.charAt(pos);
            switch (c) {
                case '{':
                    return object();
                case '[':
                    return array();
                case '"':
                    return string();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return number();
            }
        }

        private void expect(String lit) {
            if (!s.startsWith(lit, pos)) {
                throw new IllegalArgumentException("expected " + lit + " at " + pos);
            }
            pos += lit.length();
        }

        private Map<String, Object> object() {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            pos++; // {
            ws();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return out;
            }
            while (true) {
                ws();
                String key = string();
                ws();
                if (s.charAt(pos) != ':') {
                    throw new IllegalArgumentException("expected ':' at " + pos);
                }
                pos++;
                out.put(key, value());
                ws();
                char c = s.charAt(pos);
                if (c == '}') {
                    pos++;
                    return out;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected ',' at " + pos);
                }
                pos++;
            }
        }

        private List<Object> array() {
            List<Object> out = new ArrayList<Object>();
            pos++; // [
            ws();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return out;
            }
            while (true) {
                out.add(value());
                ws();
                char c = s.charAt(pos);
                if (c == ']') {
                    pos++;
                    return out;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("expected ',' at " + pos);
                }
                pos++;
            }
        }

        private String string() {
            if (s.charAt(pos) != '"') {
                throw new IllegalArgumentException("expected string at " + pos);
            }
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = s.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default:
                            throw new IllegalArgumentException("bad escape \\" + e);
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Object number() {
            int start = pos;
            while (pos < s.length() && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
            String tok = s.substring(start, pos);
            if (tok.indexOf('.') >= 0 || tok.indexOf('e') >= 0 || tok.indexOf('E') >= 0) {
                return Double.valueOf(tok);
            }
            try {
                return Long.valueOf(tok);
            } catch (NumberFormatException ex) {
                return new BigInteger(tok);
            }
        }
    }

    static void writeJson(Object v, StringBuilder sb) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String) {
            sb.append('"');
            for (char c : ((String) v).toCharArray()) {
                if (c == '"' || c == '\\') {
                    sb.append('\\').append(c);
                } else if (c < 0x20) {
                    sb.append(String.format("\\u%04x", (int) c));
                } else {
                    sb.append(c);
                }
            }
            sb.append('"');
        } else if (v instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeJson(e.getKey(), sb);
                sb.append(':');
                writeJson(e.getValue(), sb);
            }
            sb.append('}');
        } else if (v instanceof List) {
            sb.append('[');
            boolean first = true;
            for (Object item : (List<Object>) v) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeJson(item, sb);
            }
            sb.append(']');
        } else {
            sb.append(v.toString());
        }
    }

    static void writeJsonFile(File out, Object v) throws Exception {
        StringBuilder sb = new StringBuilder();
        writeJson(v, sb);
        sb.append('\n');
        Files.write(out.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------- corpus

    private Map<String, Object> corpus;
    private final Map<String, ModelDef> models = new LinkedHashMap<String, ModelDef>();
    private final Map<String, UnionDef> unions = new LinkedHashMap<String, UnionDef>();

    private Map<String, Object> modelsSpec() {
        return (Map<String, Object>) corpus.get("models");
    }

    private Map<String, Object> unionsSpec() {
        return (Map<String, Object>) corpus.get("unions");
    }

    private static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v instanceof String ? (String) v : null;
    }

    private static long numLong(Object v) {
        if (v instanceof Number) {
            return ((Number) v).longValue();
        }
        return Long.parseLong(String.valueOf(v));
    }

    private static ScalarType scalarType(String name) {
        switch (name) {
            case "bool": return ScalarType.Bool;
            case "byte": return ScalarType.Byte;
            case "sbyte": return ScalarType.SByte;
            case "int16": return ScalarType.Int16;
            case "uint16": return ScalarType.UInt16;
            case "char": return ScalarType.Char;
            case "int32": return ScalarType.Int32;
            case "uint32": return ScalarType.UInt32;
            case "int64": return ScalarType.Int64;
            case "uint64": return ScalarType.UInt64;
            case "float16": return ScalarType.Float16;
            case "float32": return ScalarType.Float32;
            case "float64": return ScalarType.Float64;
            case "guid": return ScalarType.Guid;
            case "datetime": return ScalarType.DateTime;
            case "timespan": return ScalarType.TimeSpan;
            case "datetimeoffset": return ScalarType.DateTimeOffset;
            case "decimal": return ScalarType.Decimal;
            default: throw new IllegalArgumentException("unknown scalar type " + name);
        }
    }

    private UnionDef buildUnion(String name) {
        UnionDef existing = unions.get(name);
        if (existing != null) {
            return existing;
        }
        Map<String, Object> spec = (Map<String, Object>) unionsSpec().get(name);
        UnionDef union = new UnionDef(str(spec, "name"));
        unions.put(name, union);
        Map<String, Object> cases = (Map<String, Object>) spec.get("cases");
        for (Map.Entry<String, Object> e : cases.entrySet()) {
            union.addCase(Integer.parseInt(e.getKey()), buildModel((String) e.getValue()));
        }
        return union;
    }

    private TypeOptions buildTypeOptions(Map<String, Object> spec) {
        String type = str(spec, "type");
        TypeOptions t;
        switch (type) {
            case "string":
                t = TypeOptions.string();
                break;
            case "bytes":
                t = TypeOptions.bytes();
                break;
            case "enum": {
                Map<String, Object> raw = (Map<String, Object>) spec.get("enumType");
                EnumDef def = new EnumDef(str(raw, "name"), scalarType(str(raw, "underlying")));
                Map<String, Object> values = (Map<String, Object>) raw.get("values");
                if (values != null) {
                    for (Map.Entry<String, Object> e : values.entrySet()) {
                        def.withValue(e.getKey(), numLong(e.getValue()));
                    }
                }
                t = TypeOptions.enumDef(def);
                break;
            }
            case "model":
                t = TypeOptions.model(buildModel(str(spec, "model")));
                break;
            case "union":
                t = TypeOptions.union(buildUnion(str(spec, "union")));
                break;
            case "array":
                t = TypeOptions.array(buildTypeOptions((Map<String, Object>) spec.get("element")));
                break;
            default:
                t = TypeOptions.scalar(scalarType(type));
                break;
        }
        if ("big".equals(str(spec, "endian"))) {
            t.withEndian(Endian.Big);
        }
        String format = str(spec, "format");
        if (format != null) {
            switch (format) {
                case "varUInt32": t.withFormat(IntFormat.VarUInt32); break;
                case "varInt32": t.withFormat(IntFormat.VarInt32); break;
                case "sevenBit": t.withFormat(IntFormat.SevenBit); break;
                case "int24": t.withFormat(IntFormat.Int24); break;
                case "uint24": t.withFormat(IntFormat.UInt24); break;
                case "uint48": t.withFormat(IntFormat.UInt48); break;
                case "int48": t.withFormat(IntFormat.Int48); break;
                default: throw new IllegalArgumentException("unknown format " + format);
            }
        }
        String prefix = str(spec, "lengthPrefix");
        if (prefix != null) {
            switch (prefix) {
                case "varUInt32": t.withPrefix(ScribeLengthPrefix.VarUInt32); break;
                case "u8": t.withPrefix(ScribeLengthPrefix.U8); break;
                case "u16": t.withPrefix(ScribeLengthPrefix.U16); break;
                case "u32": t.withPrefix(ScribeLengthPrefix.U32); break;
                case "none": t.withPrefix(ScribeLengthPrefix.None); break;
                default: throw new IllegalArgumentException("unknown lengthPrefix " + prefix);
            }
        }
        String enc = str(spec, "textEncoding");
        if (enc != null) {
            t.withEncoding(ScribeTextEncoding.parse(enc));
        }
        Object fixed = spec.get("fixedLength");
        if (fixed instanceof Number) {
            t.withFixedLength(((Number) fixed).intValue());
        }
        if ("crc32".equals(str(spec, "converter"))) {
            t.withConverter(ScribeConverters.crc32Converter());
        }
        return t;
    }

    private ModelDef buildModel(String name) {
        ModelDef existing = models.get(name);
        if (existing != null) {
            return existing;
        }
        Map<String, Object> spec = (Map<String, Object>) modelsSpec().get(name);
        List<FieldDef> fields = new ArrayList<FieldDef>();
        for (Object fo : (List<Object>) spec.get("fields")) {
            Map<String, Object> f = (Map<String, Object>) fo;
            FieldDef field = new FieldDef(str(f, "name"),
                    (int) numLong(f.get("order")), buildTypeOptions(f));
            if (f.get("bitWidth") != null) {
                field.withBits((int) numLong(f.get("bitOffset")), (int) numLong(f.get("bitWidth")));
            }
            if (str(f, "countFrom") != null) {
                field.withCountFrom(str(f, "countFrom"));
            }
            if (str(f, "when") != null) {
                field.withWhen(str(f, "when"));
            }
            if (Boolean.TRUE.equals(f.get("optional"))) {
                field.withOptional(true);
            }
            if (f.get("padAfter") != null) {
                field.withPadAfter((int) numLong(f.get("padAfter")));
            }
            fields.add(field);
        }
        ModelDef defined = ScribeModel.defineModel(new ModelDef(str(spec, "name"), fields));
        models.put(name, defined);
        return defined;
    }

    private void buildAll() {
        for (String name : new ArrayList<String>(modelsSpec().keySet())) {
            buildModel(name);
        }
        for (String name : new ArrayList<String>(unionsSpec().keySet())) {
            buildUnion(name);
        }
    }

    // -------------------------------------------------------- row conversion

    private static byte[] hexDecode(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static double floatSpecial(String s) {
        switch (s) {
            case "NaN": return Double.NaN;
            case "Infinity": return Double.POSITIVE_INFINITY;
            case "-Infinity": return Double.NEGATIVE_INFINITY;
            case "-0": return -0.0d;
            default: return Double.parseDouble(s);
        }
    }

    private Map<String, Object> fieldByName(String modelName) {
        Map<String, Object> spec = (Map<String, Object>) modelsSpec().get(modelName);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        for (Object fo : (List<Object>) spec.get("fields")) {
            Map<String, Object> f = (Map<String, Object>) fo;
            out.put(str(f, "name"), f);
        }
        return out;
    }

    private Map<String, Object> convertModel(String modelName, Object v) {
        Map<String, Object> obj = (Map<String, Object>) v;
        Map<String, Object> fields = fieldByName(modelName);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> e : obj.entrySet()) {
            Map<String, Object> fspec = (Map<String, Object>) fields.get(e.getKey());
            if (fspec == null) {
                throw new IllegalArgumentException("model " + modelName + " has no field " + e.getKey());
            }
            row.put(e.getKey(), convertValue(fspec, e.getValue()));
        }
        return row;
    }

    private UnionValue convertUnion(String unionName, Object v) {
        Map<String, Object> obj = (Map<String, Object>) v;
        int tag = (int) numLong(obj.get("tag"));
        Map<String, Object> uspec = (Map<String, Object>) unionsSpec().get(unionName);
        Map<String, Object> cases = (Map<String, Object>) uspec.get("cases");
        String modelName = (String) cases.get(String.valueOf(tag));
        return new UnionValue(tag, convertModel(modelName, obj.get("value")));
    }

    @SuppressWarnings("unchecked")
    private Object convertValue(Map<String, Object> spec, Object v) {
        String type = str(spec, "type");
        if (v instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) v;
            if (m.size() == 1) {
                String key = m.keySet().iterator().next();
                if (key.startsWith("$")) {
                    Object val = m.get(key);
                    switch (key) {
                        case "$i64": {
                            String s = (String) val;
                            if ("uint64".equals(type)) {
                                return new BigInteger(s);
                            }
                            return Long.valueOf(Long.parseLong(s));
                        }
                        case "$bytes":
                            return hexDecode((String) val);
                        case "$guid":
                            return ScribeGuid.parse((String) val);
                        case "$decimal":
                            return ScribeDecimal.parse((String) val);
                        case "$datetime":
                            // Canonical DateTime form is wire Unix
                            // milliseconds (written raw by Primitives).
                            return Long.valueOf(Instant.parse((String) val).toEpochMilli());
                        case "$dto": {
                            Map<String, Object> dto = (Map<String, Object>) val;
                            // Corpus ticks are clock ticks (local time).
                            return ScribeDateTimeOffset.fromClock(
                                    Long.parseLong((String) dto.get("ticks")),
                                    (int) numLong(dto.get("offsetMinutes")));
                        }
                        case "$float":
                            return Double.valueOf(floatSpecial((String) val));
                        case "$union":
                            return convertUnion(str(spec, "union"), val);
                        default:
                            throw new IllegalArgumentException("unknown corpus tag " + key);
                    }
                }
            }
        }
        if (v instanceof Boolean || v instanceof String) {
            return v;
        }
        if (v instanceof Number) {
            Number n = (Number) v;
            switch (type) {
                case "float16":
                case "float32":
                case "float64":
                    return Double.valueOf(n.doubleValue());
                case "uint64":
                    return new BigInteger(n.toString());
                default:
                    return Long.valueOf(n.longValue());
            }
        }
        if (v instanceof List) {
            Map<String, Object> elem = (Map<String, Object>) spec.get("element");
            List<Object> out = new ArrayList<Object>();
            for (Object item : (List<Object>) v) {
                out.add(convertValue(elem, item));
            }
            return out;
        }
        if (v instanceof Map) {
            if ("model".equals(type)) {
                return convertModel(str(spec, "model"), v);
            }
            if ("union".equals(type)) {
                return convertUnion(str(spec, "union"), v);
            }
        }
        if (v == null) {
            return null;
        }
        throw new IllegalArgumentException("unsupported corpus value for type " + type);
    }

    // --------------------------------------------------------- encode/decode

    private Object rowForCase(Map<String, Object> cs) {
        String union = str(cs, "union");
        if (union != null) {
            Map<String, Object> row = (Map<String, Object>) cs.get("row");
            return convertUnion(union, row.get("$union"));
        }
        return convertModel(str(cs, "model"), cs.get("row"));
    }

    private byte[] encodeCase(Map<String, Object> cs, Object row) {
        String union = str(cs, "union");
        if (union != null) {
            Typed.Env env = new Typed.Env(Endian.Little, ScribeLengthPrefix.VarUInt32);
            CodecContext ctx = CodecContext.create();
            WireWriter w = new WireWriter();
            Typed.writeTyped(w, TypeOptions.union(unions.get(union)), row, env, ctx, null, null);
            return w.toBytes();
        }
        return ScribeModel.serialize(models.get(str(cs, "model")),
                (Map<String, Object>) row);
    }

    private Object decodeCase(Map<String, Object> cs, byte[] bytes) {
        String union = str(cs, "union");
        if (union != null) {
            Typed.Env env = new Typed.Env(Endian.Little, ScribeLengthPrefix.VarUInt32);
            CodecContext ctx = CodecContext.create();
            return Typed.readTyped(new WireReader(bytes),
                    TypeOptions.union(unions.get(union)), env, ctx, null, null);
        }
        return ScribeModel.deserialize(models.get(str(cs, "model")), bytes);
    }

    // ---------------------------------------------------------------- modes

    private static List<Map<String, Object>> corpusCases(Map<String, Object> corpus) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Object o : (List<Object>) corpus.get("cases")) {
            out.add((Map<String, Object>) o);
        }
        return out;
    }

    private void runEncode(File outFile) throws Exception {
        List<Object> results = new ArrayList<Object>();
        for (Map<String, Object> cs : corpusCases(corpus)) {
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("name", cs.get("name"));
            entry.put("hex", null);
            entry.put("decodeOk", Boolean.FALSE);
            entry.put("shortOk", null);
            entry.put("error", null);
            byte[] encoded;
            try {
                encoded = encodeCase(cs, rowForCase(cs));
            } catch (Exception ex) {
                entry.put("error", "encode: " + ex);
                results.add(entry);
                continue;
            }
            entry.put("hex", bytesToHex(encoded));
            try {
                Object decoded = decodeCase(cs, hexDecode(str(cs, "hex")));
                entry.put("decodeOk",
                        Boolean.valueOf(bytesToHex(encodeCase(cs, decoded)).equals(str(cs, "hex"))));
            } catch (Exception ex) {
                entry.put("decodeOk", Boolean.FALSE);
            }
            String shortHex = str(cs, "shortHex");
            if (shortHex != null) {
                boolean ok = false;
                try {
                    Object decoded = decodeCase(cs, hexDecode(shortHex));
                    // Short forms cannot re-encode to the full bytes
                    // (trailing optionals decode to defaults), so the
                    // canonical check is a prefix check.
                    ok = bytesToHex(encodeCase(cs, decoded)).startsWith(shortHex);
                } catch (Exception ex) {
                    ok = false;
                }
                entry.put("shortOk", Boolean.valueOf(ok));
            }
            results.add(entry);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("port", "java");
        out.put("cases", results);
        writeJsonFile(outFile, out);
    }

    private void runVerify(File exchangeDir, File outFile) throws Exception {
        Map<String, Map<String, Object>> byName = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> cs : corpusCases(corpus)) {
            byName.put(str(cs, "name"), cs);
        }
        List<Object> results = new ArrayList<Object>();
        File[] sources = exchangeDir.listFiles((d, n) -> new File(d, n).isDirectory());
        if (sources == null) {
            sources = new File[0];
        }
        Arrays.sort(sources, Comparator.comparing(File::getName));
        for (File sourceDir : sources) {
            String source = sourceDir.getName();
            File[] files = sourceDir.listFiles((d, n) -> n.endsWith(".bin"));
            if (files == null) {
                continue;
            }
            Arrays.sort(files, Comparator.comparing(File::getName));
            for (File file : files) {
                String caseName = file.getName().substring(0, file.getName().length() - 4);
                Map<String, Object> entry = new LinkedHashMap<String, Object>();
                entry.put("case", caseName);
                entry.put("source", source);
                entry.put("ok", Boolean.FALSE);
                entry.put("rehex", null);
                entry.put("error", null);
                Map<String, Object> cs = byName.get(caseName);
                if (cs == null) {
                    entry.put("error", "unknown case for this corpus");
                    results.add(entry);
                    continue;
                }
                try {
                    byte[] bytes = Files.readAllBytes(file.toPath());
                    Object decoded = decodeCase(cs, bytes);
                    byte[] re = encodeCase(cs, decoded);
                    entry.put("rehex", bytesToHex(re));
                    entry.put("ok", Boolean.valueOf(Arrays.equals(re, bytes)));
                } catch (Exception ex) {
                    entry.put("error", String.valueOf(ex));
                }
                results.add(entry);
            }
        }
        // Results are already sorted by (source, case) from the walk above.
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("port", "java");
        out.put("results", results);
        writeJsonFile(outFile, out);
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || (!"encode".equals(args[0]) && !"verify".equals(args[0]))) {
            System.err.println("usage: CrossLanguageMain encode <corpus.json> <out.json>"
                    + " | verify <corpus.json> <exchangeDir> <out.json>");
            System.exit(2);
        }
        CrossLanguageMain adapter = new CrossLanguageMain();
        String text = new String(Files.readAllBytes(new File(args[1]).toPath()),
                StandardCharsets.UTF_8);
        adapter.corpus = (Map<String, Object>) new JsonParser(text).parse();
        adapter.buildAll();
        if ("encode".equals(args[0])) {
            adapter.runEncode(new File(args[2]));
        } else {
            adapter.runVerify(new File(args[2]), new File(args[3]));
        }
    }
}
