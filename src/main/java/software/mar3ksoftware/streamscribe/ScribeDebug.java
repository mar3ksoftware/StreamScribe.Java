package software.mar3ksoftware.streamscribe;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Debug tooling mirroring .NET {@code ScribeDebug}: wire baselines
 *  ({@link #dumpBaseline}/{@link #verifyBaseline}/{@link #baselinesMatch})
 *  and {@link #inspect}, the annotated hex-dump that decodes bytes member by
 *  member with byte spans, plus its structured form {@link #inspectEntries}. */
public final class ScribeDebug {
    private ScribeDebug() {
    }

    private static final String BASELINE_HEADER_1 =
            "# StreamScribe wire baseline v1. Lines: 'Type.Member: Order' and 'Type#tag: Case'.";
    private static final String BASELINE_HEADER_2 =
            "# Regenerate with ScribeDebug.DumpBaseline() only for intentional protocol changes and review the diff.";

    private static final class BaselineCase {
        final long tag;
        final String name;

        BaselineCase(long tag, String name) {
            this.tag = tag;
            this.name = name;
        }
    }

    private static final class BaselineEntry {
        final TreeMap<String, Long> members = new TreeMap<String, Long>();
        final List<BaselineCase> cases = new ArrayList<BaselineCase>();
    }

    private static ScribeFormatException malformedBaseline(int lineNo, String line) {
        return new ScribeFormatException("Malformed baseline line " + lineNo + ": '" + line + "'.");
    }

    private static Map<String, BaselineEntry> parseBaseline(String text) {
        Map<String, BaselineEntry> result = new LinkedHashMap<String, BaselineEntry>();
        String[] rawLines = text.split("\n", -1);
        for (int i = 0; i < rawLines.length; i++) {
            String line = rawLines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int colon = line.lastIndexOf(':');
            if (colon < 0) {
                throw malformedBaseline(i + 1, line);
            }
            String left = line.substring(0, colon).trim();
            String right = line.substring(colon + 1).trim();
            int hash = left.indexOf('#');
            if (hash >= 0) {
                String unionName = left.substring(0, hash);
                long tag;
                try {
                    tag = Long.parseLong(left.substring(hash + 1).trim());
                } catch (NumberFormatException e) {
                    throw malformedBaseline(i + 1, line);
                }
                if (right.isEmpty()) {
                    throw malformedBaseline(i + 1, line);
                }
                BaselineEntry entry = result.get(unionName);
                if (entry == null) {
                    entry = new BaselineEntry();
                    result.put(unionName, entry);
                }
                entry.cases.add(new BaselineCase(tag, right));
            } else {
                int dot = left.lastIndexOf('.');
                if (dot < 0) {
                    throw malformedBaseline(i + 1, line);
                }
                long order;
                try {
                    order = Long.parseLong(right);
                } catch (NumberFormatException e) {
                    throw malformedBaseline(i + 1, line);
                }
                String typeName = left.substring(0, dot);
                String memberName = left.substring(dot + 1);
                BaselineEntry entry = result.get(typeName);
                if (entry == null) {
                    entry = new BaselineEntry();
                    result.put(typeName, entry);
                }
                entry.members.put(memberName, Long.valueOf(order));
            }
        }
        return result;
    }

    private static void nestedPlansOf(TypeOptions t, List<LayoutTarget> out) {
        switch (t.kind) {
            case Model:
                out.add(LayoutTarget.ofModel(t.modelDef));
                break;
            case Union:
                out.add(LayoutTarget.ofUnion(t.unionDef));
                break;
            case Array:
                nestedPlansOf(t.element, out);
                break;
            default:
                break;
        }
    }

    private static List<LayoutTarget> collectBaselinePlans(List<LayoutTarget> roots) {
        List<LayoutTarget> ordered = new ArrayList<LayoutTarget>();
        List<LayoutTarget> queue = new ArrayList<LayoutTarget>();
        Set<String> seen = new LinkedHashSet<String>();
        for (LayoutTarget root : roots) {
            if (seen.add(root.name())) {
                ordered.add(root);
                queue.add(root);
            }
        }
        int head = 0;
        while (head < queue.size()) {
            LayoutTarget current = queue.get(head++);
            if (!current.isModel()) {
                for (Map.Entry<Integer, ModelDef> e : current.union.cases.entrySet()) {
                    LayoutTarget plan = LayoutTarget.ofModel(e.getValue());
                    if (seen.add(plan.name())) {
                        ordered.add(plan);
                        queue.add(plan);
                    }
                }
            } else {
                for (FieldDef field : current.model.fields) {
                    List<LayoutTarget> nested = new ArrayList<LayoutTarget>();
                    nestedPlansOf(field.type, nested);
                    for (LayoutTarget plan : nested) {
                        if (seen.add(plan.name())) {
                            ordered.add(plan);
                            queue.add(plan);
                        }
                    }
                }
            }
        }
        return ordered;
    }

    /** Dumps the wire baseline for protocol entry points: one sorted line per
     *  member ({@code Type.Member: Order}) and per union case
     *  ({@code Type#tag: Case}), with nested and case types followed
     *
     * @param roots the layout targets to dump
     * @return the baseline text (LF endings, no trailing newline)
     *  transitively. LF endings, no trailing newline. */
    public static String dumpBaseline(List<LayoutTarget> roots) {
        List<LayoutTarget> ordered = collectBaselinePlans(roots);
        ordered.sort(new Comparator<LayoutTarget>() {
            @Override
            /**
             * Compares layout targets by name.
             *
             * @param a the first layout target
             * @param b the second layout target
             * @return a negative, zero, or positive value as a's name orders before, equal to, or after b's
             */
            public int compare(LayoutTarget a, LayoutTarget b) {
                return a.name().compareTo(b.name());
            }
        });
        List<String> lines = new ArrayList<String>();
        lines.add(BASELINE_HEADER_1);
        lines.add(BASELINE_HEADER_2);
        for (LayoutTarget plan : ordered) {
            if (!plan.isModel()) {
                for (Map.Entry<Integer, ModelDef> e : plan.union.cases.entrySet()) {
                    lines.add(plan.union.name + "#" + e.getKey().intValue() + ": " + e.getValue().name);
                }
            } else {
                List<FieldDef> members = ScribeModel.sortFields(plan.model.fields);
                members.sort(new Comparator<FieldDef>() {
                    @Override
                    /**
                     * Compares fields by (order, name).
                     *
                     * @param a the first field
                     * @param b the second field
                     * @return a negative, zero, or positive value as a orders before, equal to, or after b
                     */
                    public int compare(FieldDef a, FieldDef b) {
                        int c = Integer.compare(a.order, b.order);
                        return c != 0 ? c : a.name.compareTo(b.name);
                    }
                });
                for (FieldDef member : members) {
                    lines.add(plan.model.name + "." + member.name + ": " + member.order);
                }
            }
        }
        return String.join("\n", lines);
    }

    private static String formatCases(TreeMap<Long, String> cases) {
        List<String> parts = new ArrayList<String>();
        for (Map.Entry<Long, String> e : cases.entrySet()) {
            parts.add(e.getKey() + ":" + e.getValue());
        }
        return String.join(",", parts);
    }

    /** Verifies a checked-in baseline against the current models. Removing a
     *  type or member, renumbering, changing a union case set, or adding a
     *  required member throws; adding an optional member and new model types
     *
     * @param baselineText the baseline text to verify against
     * @param roots the layout targets to verify
     *  are allowed. */
    public static void verifyBaseline(String baselineText, List<LayoutTarget> roots) {
        Map<String, BaselineEntry> baseline = parseBaseline(baselineText);
        Map<String, LayoutTarget> current = new LinkedHashMap<String, LayoutTarget>();
        for (LayoutTarget plan : collectBaselinePlans(roots)) {
            current.put(plan.name(), plan);
        }
        List<String> problems = new ArrayList<String>();
        for (Map.Entry<String, BaselineEntry> e : baseline.entrySet()) {
            String typeName = e.getKey();
            BaselineEntry baseEntry = e.getValue();
            LayoutTarget plan = current.get(typeName);
            if (plan == null) {
                problems.add("Type '" + typeName
                        + "' is in the baseline but no longer reachable from the protocol roots.");
                continue;
            }
            List<FieldDef> fields = plan.isModel() ? plan.model.fields : new ArrayList<FieldDef>();
            for (Map.Entry<String, Long> m : baseEntry.members.entrySet()) {
                FieldDef found = null;
                for (FieldDef f : fields) {
                    if (f.name.equals(m.getKey())) {
                        found = f;
                        break;
                    }
                }
                if (found == null) {
                    problems.add("Member '" + typeName + "." + m.getKey()
                            + "' was removed (baseline order " + m.getValue() + ").");
                } else if ((long) found.order != m.getValue().longValue()) {
                    problems.add("Member '" + typeName + "." + m.getKey() + "' moved from order "
                            + m.getValue() + " to " + found.order
                            + ". Renumbering breaks the wire format.");
                }
            }
            for (FieldDef member : fields) {
                if (!baseEntry.members.containsKey(member.name) && !member.optional) {
                    problems.add("Member '" + typeName + "." + member.name + "' (order " + member.order
                            + ") is new and required. Only optional members may be added.");
                }
            }
            TreeMap<Long, String> baseCases = new TreeMap<Long, String>();
            for (BaselineCase c : baseEntry.cases) {
                baseCases.put(Long.valueOf(c.tag), c.name);
            }
            TreeMap<Long, String> currentCases = new TreeMap<Long, String>();
            if (!plan.isModel()) {
                for (Map.Entry<Integer, ModelDef> ce : plan.union.cases.entrySet()) {
                    currentCases.put(Long.valueOf(ce.getKey().longValue()), ce.getValue().name);
                }
            }
            if (!baseCases.equals(currentCases)) {
                problems.add("Union '" + typeName + "' changed case set (baseline ["
                        + formatCases(baseCases) + "], now [" + formatCases(currentCases)
                        + "]). Case changes break the wire format.");
            }
        }
        if (!problems.isEmpty()) {
            throw new ScribeFormatException("Wire baseline drift detected:\n- " + String.join("\n- ", problems));
        }
    }

    /** Checks whether two saved baselines record the same member orders and
 *
 * @param expected the expected baseline text
 * @param actual the actual baseline text
 * @return true if the baselines are identical
     *  union case sets (ignores line order and comments). */
    public static boolean baselinesMatch(String expected, String actual) {
        Map<String, BaselineEntry> left = parseBaseline(expected);
        Map<String, BaselineEntry> right = parseBaseline(actual);
        if (left.size() != right.size()) {
            return false;
        }
        for (Map.Entry<String, BaselineEntry> e : left.entrySet()) {
            BaselineEntry other = right.get(e.getKey());
            if (other == null) {
                return false;
            }
            if (!e.getValue().members.equals(other.members)) {
                return false;
            }
            List<String> aCases = caseStrings(e.getValue());
            List<String> bCases = caseStrings(other);
            Collections.sort(aCases);
            Collections.sort(bCases);
            if (!aCases.equals(bCases)) {
                return false;
            }
        }
        return true;
    }

    private static List<String> caseStrings(BaselineEntry entry) {
        List<String> out = new ArrayList<String>();
        for (BaselineCase c : entry.cases) {
            out.add(c.tag + ":" + c.name);
        }
        return out;
    }

    // ---------------------------------------------------------------------------
    // Inspect walk.
    // ---------------------------------------------------------------------------

    private static final int MAX_INSPECT_LINES = 20000;
    private static final int MAX_INSPECT_HEX_BYTES = 16;
    private static final int MAX_INSPECT_PREVIEW_CHARS = 48;

    private static String clrShort(ScalarType s) {
        switch (s) {
            case Bool: return "Boolean";
            case Byte: return "Byte";
            case SByte: return "SByte";
            case Int16: return "Int16";
            case UInt16: return "UInt16";
            case Char: return "Char";
            case Int32: return "Int32";
            case UInt32: return "UInt32";
            case Int64: return "Int64";
            case UInt64: return "UInt64";
            case Float16: return "Half";
            case Float32: return "Single";
            case Float64: return "Double";
            case Guid: return "Guid";
            case DateTime: return "DateTime";
            case TimeSpan: return "TimeSpan";
            case DateTimeOffset: return "DateTimeOffset";
            case Decimal: return "Decimal";
            default: return "Int32";
        }
    }

    private static String formatNameOf(IntFormat format) {
        switch (format) {
            case Default: return "Default";
            case UInt24: return "UInt24";
            case Int24: return "Int24";
            case UInt48: return "UInt48";
            case Int48: return "Int48";
            case VarUInt32: return "VarUInt32";
            case VarInt32: return "VarInt32";
            case SevenBit: return "SevenBit";
            default: return "Default";
        }
    }

    private static String prefixNameOf(ScribeLengthPrefix prefix) {
        switch (prefix) {
            case VarUInt32: return "VarUInt32";
            case U8: return "U8";
            case U16: return "U16";
            case U32: return "U32";
            case None: return "None";
            default: return "VarUInt32";
        }
    }

    private static String encodingNameOf(ScribeTextEncoding encoding) {
        switch (encoding) {
            case Utf8: return "Utf8";
            case Ascii: return "Ascii";
            case Latin1: return "Latin1";
            case Utf16Le: return "Utf16";
            case Utf16Be: return "Utf16BE";
            default: return "Utf8";
        }
    }

    private static String endianName(Endian endian) {
        return endian.isLittle() ? "Little" : "Big";
    }

    private static String truncatePreview(String text) {
        if (text.codePointCount(0, text.length()) > MAX_INSPECT_PREVIEW_CHARS) {
            int end = text.offsetByCodePoints(0, MAX_INSPECT_PREVIEW_CHARS);
            return text.substring(0, end) + "\u2026";
        }
        return text;
    }

    private static String hexPreview(byte[] bytes) {
        if (bytes.length == 0) {
            return "<empty>";
        }
        int shown = Math.min(bytes.length, 8);
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < shown; i++) {
            hex.append(String.format("%02x", Byte.valueOf(bytes[i])));
        }
        if (bytes.length > 8) {
            hex.append('\u2026');
        }
        return hex.toString();
    }

    private static String formatFloat(double f) {
        if (f == Math.floor(f) && !Double.isInfinite(f) && !Double.isNaN(f) && Math.abs(f) < 1e21) {
            return Long.toString((long) f);
        }
        return Double.toString(f);
    }

    private static String previewValue(Object value, ScalarType hint) {
        if (value == null) {
            return "null";
        }
        if (value instanceof byte[]) {
            byte[] b = (byte[]) value;
            return truncatePreview("byte[" + b.length + "] " + hexPreview(b));
        }
        if (value instanceof String) {
            String s = (String) value;
            if (hint == ScalarType.Decimal || hint == ScalarType.Guid || hint == ScalarType.Char) {
                return truncatePreview(s);
            }
            String escaped = s.replace("\\", "\\\\").replace("\"", "\\\"");
            return "\"" + truncatePreview(escaped) + "\"";
        }
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue() ? "True" : "False";
        }
        if (value instanceof Character) {
            return truncatePreview(value.toString());
        }
        if (value instanceof Number && !(value instanceof BigDecimal)) {
            if (value instanceof Float || value instanceof Double) {
                return truncatePreview(formatFloat(((Number) value).doubleValue()));
            }
            long lv = ((Number) value).longValue();
            if (value instanceof BigInteger) {
                return truncatePreview(value.toString());
            }
            if (hint == ScalarType.TimeSpan) {
                return truncatePreview(Times.formatTimespanTicks(lv));
            }
            if (hint == ScalarType.DateTime) {
                return truncatePreview(Times.formatDateTimeTicks(lv));
            }
            if (hint == ScalarType.Char) {
                if (lv >= 0 && lv <= 0x10ffff && !(lv >= 0xd800 && lv <= 0xdfff)) {
                    return truncatePreview(new String(Character.toChars((int) lv)));
                }
                return truncatePreview(Long.toString(lv));
            }
            return truncatePreview(Long.toString(lv));
        }
        if (value instanceof Float16) {
            return truncatePreview(formatFloat(((Float16) value).toDouble()));
        }
        if (value instanceof ScribeGuid) {
            return truncatePreview(value.toString());
        }
        if (value instanceof BigDecimal) {
            return truncatePreview(((BigDecimal) value).toPlainString());
        }
        if (value instanceof ScribeDateTimeOffset) {
            ScribeDateTimeOffset dto = (ScribeDateTimeOffset) value;
            String local = Times.formatDateTimeTicks(dto.clockTicks());
            char sign = dto.offsetMinutes < 0 ? '-' : '+';
            int abs = Math.abs(dto.offsetMinutes);
            return truncatePreview(local + sign + pad2(abs / 60) + ":" + pad2(abs % 60));
        }
        if (value instanceof Map) {
            return truncatePreview("<model>");
        }
        if (value instanceof List) {
            return truncatePreview("<list>");
        }
        if (value instanceof UnionValue) {
            return truncatePreview("<union>");
        }
        return truncatePreview("<custom>");
    }

    private static String pad2(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    /** Wraps a walk failure; the top-level handler unwraps and classifies it. */
    private static final class FatalInspect extends RuntimeException {
        final ScribeSerializationException cause;

        FatalInspect(ScribeSerializationException cause) {
            super(cause.getMessage(), cause);
            this.cause = cause;
        }
    }

    private static FatalInspect wrap(RuntimeException e) {
        return e instanceof FatalInspect ? (FatalInspect) e : new FatalInspect(asScribe(e));
    }

    private static ScribeSerializationException asScribe(RuntimeException e) {
        if (e instanceof ScribeSerializationException) {
            return (ScribeSerializationException) e;
        }
        return new ScribeFormatException(String.valueOf(e.getMessage()));
    }

    private static final class InspectWalk {
        final WireReader reader;
        final byte[] data;
        final ScribeOptions options;
        final StringBuilder output = new StringBuilder();
        final List<ScribeInspectEntry> entries = new ArrayList<ScribeInspectEntry>();
        int lines;
        boolean capped;

        InspectWalk(WireReader reader, byte[] data, ScribeOptions options) {
            this.reader = reader;
            this.data = data;
            this.options = options;
        }

        String hexSpan(int start, int end) {
            int from = Math.min(start, this.data.length);
            int to = Math.min(end, this.data.length);
            if (to <= from) {
                return "";
            }
            int shown = Math.min(to - from, MAX_INSPECT_HEX_BYTES);
            StringBuilder hex = new StringBuilder();
            for (int i = from; i < from + shown; i++) {
                hex.append(String.format("%02x", Byte.valueOf(this.data[i])));
            }
            if (to - from > MAX_INSPECT_HEX_BYTES) {
                hex.append('\u2026');
            }
            return hex.toString();
        }

        void cap() {
            this.capped = true;
            this.output.append("<... truncated: too many entries>\n");
            this.entries.add(new ScribeInspectEntry(-1, -1, "", "truncated: too many entries", null, true));
        }

        void line(int start, int end, String path, String description, String preview) {
            if (this.capped) {
                return;
            }
            if (this.lines >= MAX_INSPECT_LINES) {
                cap();
                return;
            }
            this.lines++;
            this.entries.add(new ScribeInspectEntry(start, end, path, description, preview, false));
            StringBuilder text = new StringBuilder();
            text.append(String.format("%04x..%04x  %s : %s", Integer.valueOf(start), Integer.valueOf(end), path, description));
            if (preview != null) {
                text.append(" = ").append(preview);
            }
            String hex = hexSpan(start, end);
            if (!hex.isEmpty()) {
                text.append("  | ").append(hex);
            }
            text.append('\n');
            this.output.append(text.toString());
        }

        void marker(String path, String note) {
            if (this.capped) {
                return;
            }
            if (this.lines >= MAX_INSPECT_LINES) {
                cap();
                return;
            }
            this.lines++;
            this.entries.add(new ScribeInspectEntry(-1, -1, path, note, null, true));
            this.output.append("----..----  ").append(path).append(" : <").append(note).append(">\n");
        }

        Map<String, Object> ownerRow(List<FieldDef> fields, List<Object> values) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            for (int i = 0; i < fields.size(); i++) {
                row.put(fields.get(i).name, values.get(i));
            }
            return row;
        }

        int countFromValue(FieldDef field, List<FieldDef> fields, List<Object> values) {
            Long raw = null;
            for (int i = 0; i < fields.size(); i++) {
                if (fields.get(i).name.equals(field.countFrom)) {
                    raw = Primitives.valueToLong(values.get(i));
                    break;
                }
            }
            if (raw != null && raw.longValue() >= 0) {
                return (int) raw.longValue();
            }
            throw new ScribeFormatException("CountFrom '" + (field.countFrom == null ? "" : field.countFrom)
                    + "' is not a valid count.");
        }

        String framingOf(FieldDef field, ModelDef model) {
            if (field.type.fixedLength != null) {
                return "fixed " + field.type.fixedLength.intValue();
            }
            if (field.countFrom != null) {
                return "count from " + field.countFrom;
            }
            return "prefix " + prefixNameOf(TypeResolution.resolvePrefix(field.type, model));
        }

        void plan(LayoutTarget target, String path, int depth) {
            if (depth > this.options.maxDepth) {
                throw new FatalInspect(new ScribeFormatException(
                        "Maximum deserialization depth " + this.options.maxDepth + " exceeded at '"
                                + path + "'. The data is nested deeper than allowed."));
            }
            if (!target.isModel()) {
                UnionDef union = target.union;
                int start = this.reader.position();
                long tag;
                try {
                    tag = this.reader.readVarUint32();
                } catch (FatalInspect f) {
                    throw f;
                } catch (RuntimeException e) {
                    throw wrap(e);
                }
                int end = this.reader.position();
                ModelDef caseModel = union.caseModel((int) tag);
                if (caseModel == null) {
                    throw new FatalInspect(new ScribeFormatException("Unknown union tag " + tag
                            + " for '" + union.name
                            + "'. The peer speaks a newer protocol version; update this end."));
                }
                line(start, end, path, "union tag", tag + " (" + caseModel.name + ")");
                plan(LayoutTarget.ofModel(caseModel), path, depth + 1);
                return;
            }
            ModelDef model = target.model;
            List<FieldDef> fields = ScribeModel.sortFields(model.fields);
            List<Object> values = new ArrayList<Object>();
            for (int i = 0; i < fields.size(); i++) {
                values.add(null);
            }
            int i = 0;
            while (i < fields.size()) {
                FieldDef field = fields.get(i);
                if (field.bitWidth != null) {
                    List<FieldDef> group = new ArrayList<FieldDef>();
                    for (FieldDef f : fields) {
                        if (f.order == field.order && f.bitWidth != null) {
                            group.add(f);
                        }
                    }
                    Endian endian = TypeResolution.resolveEndian(group.get(0).type, model);
                    int storage = bitStorage(group);
                    int start = this.reader.position();
                    long packed;
                    try {
                        packed = readUnit(storage, endian);
                    } catch (FatalInspect f) {
                        throw f;
                    } catch (RuntimeException e) {
                        throw wrap(e);
                    }
                    int end = this.reader.position();
                    for (int k = 0; k < group.size(); k++) {
                        FieldDef gf = group.get(k);
                        Object value = decodeBits(packed, gf);
                        values.set(i + k, value);
                        line(start, end, path + "." + gf.name,
                                "bits " + (gf.bitOffset == null ? 0 : gf.bitOffset.intValue())
                                        + "+" + (gf.bitWidth == null ? 0 : gf.bitWidth.intValue())
                                        + " of " + storage + " (" + endianName(endian) + ")",
                                previewValue(value, Bitfields.bitfieldScalar(gf)));
                    }
                    i += group.size();
                    continue;
                }
                if (field.optional && this.reader.remaining() == 0) {
                    marker(path + "." + field.name, "absent: end of input");
                    break;
                }
                if (field.when != null) {
                    WhenCondition.Condition condition;
                    try {
                        condition = WhenCondition.parseWhen(field, model);
                    } catch (FatalInspect f) {
                        throw f;
                    } catch (RuntimeException e) {
                        throw wrap(e);
                    }
                    Map<String, Object> owner = ownerRow(fields, values);
                    if (!WhenCondition.evaluateWhen(condition, owner)) {
                        String canonical;
                        try {
                            canonical = WhenCondition.canonicalWhen(field, model);
                        } catch (FatalInspect f) {
                            throw f;
                        } catch (RuntimeException e) {
                            throw wrap(e);
                        }
                        String note = condition.op == WhenCondition.Op.Truthy
                                ? "absent: When '" + canonical + "' was not true"
                                : "absent: condition '" + canonical + "' was not satisfied";
                        marker(path + "." + field.name, note);
                        i++;
                        continue;
                    }
                }
                try {
                    values.set(i, member(field, model, path, fields, values, depth));
                } catch (FatalInspect f) {
                    throw f;
                } catch (RuntimeException e) {
                    throw wrap(e);
                }
                if (field.padAfter > 0) {
                    int padStart = this.reader.position();
                    try {
                        this.reader.skip(field.padAfter);
                    } catch (FatalInspect f) {
                        throw f;
                    } catch (RuntimeException e) {
                        throw wrap(e);
                    }
                    int padEnd = this.reader.position();
                    line(padStart, padEnd, path + "." + field.name, "pad " + field.padAfter, null);
                }
                i++;
            }
        }

        long readUnit(int storage, Endian endian) {
            switch (storage) {
                case 8:
                    return this.reader.readU8();
                case 16:
                    return this.reader.readU16(endian);
                case 32:
                    return this.reader.readU32(endian);
                default:
                    return this.reader.readU64(endian);
            }
        }

        Object member(FieldDef field, ModelDef model, String path,
                      List<FieldDef> fields, List<Object> values, int depth) {
            String at = path + "." + field.name;
            Endian endian = TypeResolution.resolveEndian(field.type, model);
            ScalarType hint = null;
            if (field.type.kind == TypeKind.Enum) {
                hint = field.type.enumDef.underlying;
            } else if (field.type.kind == TypeKind.Scalar) {
                hint = field.type.scalar;
            }
            ConverterContext ctx = new ConverterContext(endian, this.options);

            if (field.type.converterName != null && field.type.converter == null) {
                int start = this.reader.position();
                ScribeConverter converter = ScribeConverters.resolveNamed(
                        field.type.converterName, typeNameOfField(field), field.name);
                Object value = converter.read(this.reader, ctx);
                int end = this.reader.position();
                line(start, end, at, "inline converter '" + field.type.converterName + "'",
                        previewValue(value, hint));
                return value;
            }
            if (field.type.converter != null) {
                int start = this.reader.position();
                Object value = field.type.converter.read(this.reader, ctx);
                int end = this.reader.position();
                line(start, end, at, "converter " + field.type.converter.name(),
                        previewValue(value, hint));
                return value;
            }

            switch (field.type.kind) {
                case Str: {
                    int start = this.reader.position();
                    ScribeTextEncoding encoding = field.type.textEncoding != null
                            ? field.type.textEncoding : ScribeTextEncoding.Utf8;
                    String text;
                    if (field.type.fixedLength != null) {
                        byte[] payload = this.reader.readBytes(field.type.fixedLength.intValue());
                        text = Typed.decodeFixedText(payload, encoding);
                    } else {
                        long count = field.countFrom != null
                                ? countFromValue(field, fields, values)
                                : this.reader.readLengthPrefix(
                                        TypeResolution.resolvePrefix(field.type, model), endian);
                        byte[] payload = this.reader.readBytes((int) count);
                        text = TextCodec.decodeString(payload, encoding, endian);
                    }
                    int end = this.reader.position();
                    line(start, end, at,
                            "string (" + encodingNameOf(encoding) + ", " + framingOf(field, model) + ")",
                            previewValue(text, null));
                    return text;
                }
                case Bytes: {
                    int start = this.reader.position();
                    byte[] bytes;
                    if (field.type.fixedLength != null) {
                        bytes = this.reader.readBytes(field.type.fixedLength.intValue());
                    } else {
                        long count = field.countFrom != null
                                ? countFromValue(field, fields, values)
                                : this.reader.readLengthPrefix(
                                        TypeResolution.resolvePrefix(field.type, model), endian);
                        bytes = this.reader.readBytes((int) count);
                    }
                    int end = this.reader.position();
                    line(start, end, at, "bytes (" + framingOf(field, model) + ")",
                            previewValue(bytes, null));
                    return bytes;
                }
                case Array: {
                    if (depth + 1 > this.options.maxDepth) {
                        throw new ScribeFormatException("Maximum deserialization depth "
                                + this.options.maxDepth + " exceeded at '" + at
                                + "'. The data is nested deeper than allowed.");
                    }
                    int countStart = this.reader.position();
                    long count;
                    if (field.type.fixedLength != null) {
                        count = field.type.fixedLength.longValue();
                    } else if (field.countFrom != null) {
                        count = countFromValue(field, fields, values);
                    } else {
                        count = this.reader.readLengthPrefix(
                                TypeResolution.resolvePrefix(field.type, model), endian);
                    }
                    String kindName = field.type.collection == CollectionKind.List ? "list" : "array";
                    int countEnd = this.reader.position();
                    line(countStart, countEnd, at,
                            kindName + " of " + describeElement(field, field.type.element)
                                    + " [" + count + "]", null);
                    for (long n = 0; n < count; n++) {
                        element(field, field.type.element, model, at + "[" + n + "]", depth + 1);
                    }
                    return null;
                }
                case Model: {
                    int pos = this.reader.position();
                    line(pos, pos, at, "nested " + field.type.modelDef.name, null);
                    try {
                        plan(LayoutTarget.ofModel(field.type.modelDef), at, depth + 1);
                    } catch (FatalInspect f) {
                        throw f.cause;
                    }
                    return null;
                }
                case Union: {
                    int pos = this.reader.position();
                    line(pos, pos, at, "nested " + field.type.unionDef.name, null);
                    try {
                        plan(LayoutTarget.ofUnion(field.type.unionDef), at, depth + 1);
                    } catch (FatalInspect f) {
                        throw f.cause;
                    }
                    return null;
                }
                case Scalar: {
                    int start = this.reader.position();
                    Object value = Primitives.readScalar(this.reader, field.type.scalar, field.type.format, endian);
                    int end = this.reader.position();
                    line(start, end, at, describePrimitive(field, model), previewValue(value, hint));
                    return value;
                }
                case Enum: {
                    int start = this.reader.position();
                    Object value = Primitives.readEnum(this.reader, field.type.enumDef.underlying, field.type.format, endian);
                    int end = this.reader.position();
                    line(start, end, at, describePrimitive(field, model), previewValue(value, hint));
                    return value;
                }
                case Custom:
                default:
                    throw new ScribeFormatException(
                            "member '" + field.name + "': type 'custom' needs a converter");
            }
        }

        void element(FieldDef field, TypeOptions element, ModelDef model, String path, int depth) {
            Endian endian = TypeResolution.resolveEndian(field.type, model);
            switch (element.kind) {
                case Model: {
                    int pos = this.reader.position();
                    line(pos, pos, path, "nested " + element.modelDef.name, null);
                    try {
                        plan(LayoutTarget.ofModel(element.modelDef), path, depth);
                    } catch (FatalInspect f) {
                        throw f.cause;
                    }
                    return;
                }
                case Union: {
                    int pos = this.reader.position();
                    line(pos, pos, path, "nested " + element.unionDef.name, null);
                    try {
                        plan(LayoutTarget.ofUnion(element.unionDef), path, depth);
                    } catch (FatalInspect f) {
                        throw f.cause;
                    }
                    return;
                }
                case Str: {
                    int start = this.reader.position();
                    ScribeTextEncoding encoding = element.textEncoding != null
                            ? element.textEncoding : ScribeTextEncoding.Utf8;
                    ScribeLengthPrefix prefix = TypeResolution.resolvePrefix(field.type, model);
                    long count = this.reader.readLengthPrefix(prefix, endian);
                    byte[] payload = this.reader.readBytes((int) count);
                    String text = TextCodec.decodeString(payload, encoding, endian);
                    int end = this.reader.position();
                    line(start, end, path, "string element", previewValue(text, null));
                    return;
                }
                case Scalar: {
                    int start = this.reader.position();
                    Object value = Primitives.readScalar(this.reader, element.scalar, element.format, endian);
                    int end = this.reader.position();
                    String formatSuffix = field.type.format != IntFormat.Default
                            ? ", " + formatNameOf(field.type.format) : "";
                    String description = describeElement(field, element)
                            + " (" + endianName(endian) + formatSuffix + ")";
                    line(start, end, path, description, previewValue(value, element.scalar));
                    return;
                }
                case Enum: {
                    int start = this.reader.position();
                    Object value = Primitives.readEnum(this.reader, element.enumDef.underlying, element.format, endian);
                    int end = this.reader.position();
                    String formatSuffix = field.type.format != IntFormat.Default
                            ? ", " + formatNameOf(field.type.format) : "";
                    String description = describeElement(field, element)
                            + " (" + endianName(endian) + formatSuffix + ")";
                    line(start, end, path, description, previewValue(value, element.enumDef.underlying));
                    return;
                }
                case Bytes: {
                    int start = this.reader.position();
                    ScribeLengthPrefix prefix = TypeResolution.resolvePrefix(field.type, model);
                    long count = this.reader.readLengthPrefix(prefix, endian);
                    byte[] bytes = this.reader.readBytes((int) count);
                    int end = this.reader.position();
                    line(start, end, path, "bytes element", previewValue(bytes, null));
                    return;
                }
                case Array:
                    throw new ScribeFormatException("nested arrays are not supported in inspect elements");
                case Custom:
                default:
                    throw new ScribeFormatException("custom elements need a converter");
            }
        }
    }

    private static int bitStorage(List<FieldDef> group) {
        int highest = 0;
        for (FieldDef f : group) {
            int off = f.bitOffset == null ? 0 : f.bitOffset.intValue();
            int w = f.bitWidth == null ? 0 : f.bitWidth.intValue();
            highest = Math.max(highest, off + w);
        }
        if (highest <= 8) {
            return 8;
        }
        if (highest <= 16) {
            return 16;
        }
        if (highest <= 32) {
            return 32;
        }
        return 64;
    }

    private static Object decodeBits(long unit, FieldDef field) {
        int width = field.bitWidth == null ? 0 : field.bitWidth.intValue();
        int offset = field.bitOffset == null ? 0 : field.bitOffset.intValue();
        long mask = width >= 64 ? -1L : ((1L << width) - 1L);
        BigInteger raw = BigInteger.valueOf((unit >>> offset) & mask);
        ScalarType scalar = Bitfields.bitfieldScalar(field);
        if (field.type.kind == TypeKind.Scalar && field.type.scalar == ScalarType.Bool) {
            return Boolean.valueOf(raw.signum() != 0);
        }
        if ((scalar == ScalarType.SByte || scalar == ScalarType.Int16
                || scalar == ScalarType.Int32 || scalar == ScalarType.Int64)
                && width >= 1
                && raw.compareTo(BigInteger.ONE.shiftLeft(width - 1)) >= 0) {
            raw = raw.subtract(BigInteger.ONE.shiftLeft(width));
        }
        switch (scalar) {
            case UInt64:
            case Byte:
            case UInt16:
            case UInt32:
                return raw;
            default:
                return Long.valueOf(raw.longValue());
        }
    }

    private static String shortName(String full) {
        int i = full.lastIndexOf('.');
        return i >= 0 ? full.substring(i + 1) : full;
    }

    private static String enumShortName(TypeOptions t) {
        if (t.kind == TypeKind.Enum) {
            if (t.enumDef.name == null || t.enumDef.name.isEmpty()) {
                return clrShort(t.enumDef.underlying);
            }
            return shortName(t.enumDef.name);
        }
        return clrShort(ScalarType.Int32);
    }

    private static String describePrimitive(FieldDef field, ModelDef model) {
        Endian endian = TypeResolution.resolveEndian(field.type, model);
        String codec = field.type.kind == TypeKind.Enum
                ? "enum " + enumShortName(field.type) + " as " + clrShort(field.type.enumDef.underlying)
                : clrShort(Bitfields.bitfieldScalar(field));
        String formatSuffix = field.type.format != IntFormat.Default
                ? ", " + formatNameOf(field.type.format) : "";
        return codec + " (" + endianName(endian) + formatSuffix + ")";
    }

    private static String describeElement(FieldDef field, TypeOptions element) {
        switch (element.kind) {
            case Model:
                return element.modelDef.name;
            case Union:
                return element.unionDef.name;
            case Str:
                return "string";
            case Enum:
                return "enum " + enumShortName(element) + " as " + clrShort(element.enumDef.underlying);
            case Scalar:
                return clrShort(element.scalar);
            case Bytes:
                return "Byte[]";
            case Array:
                return describeElement(field, element.element) + "[]";
            case Custom:
            default:
                return "Object";
        }
    }

    private static String typeNameOfField(FieldDef field) {
        switch (field.type.kind) {
            case Str:
                return "string";
            case Bytes:
                return "bytes";
            case Scalar:
                return field.type.scalar.wireName();
            default:
                return null;
        }
    }

    private static final class InspectResult {
        final String text;
        final List<ScribeInspectEntry> entries;

        InspectResult(String text, List<ScribeInspectEntry> entries) {
            this.text = text;
            this.entries = entries;
        }
    }

    private static InspectResult inspectCore(LayoutTarget target, byte[] bytes, ScribeOptions options) {
        WireReader reader = new WireReader(bytes, options.maxArrayLength);
        String label = target.name();
        InspectWalk walk = new InspectWalk(reader, bytes, options);
        boolean incomplete = false;
        try {
            walk.plan(target, label, 0);
        } catch (FatalInspect f) {
            ScribeSerializationException e = f.cause;
            String msg = e.getMessage();
            if (msg.contains("Maximum deserialization depth") || msg.contains("Unknown union tag")) {
                throw e;
            }
            if (e instanceof ScribeTruncatedInputException) {
                walk.marker(label, "truncated: " + msg);
                incomplete = true;
            } else if (e instanceof ScribeFormatException && !msg.contains("exceeds the maximum")) {
                walk.marker(label, "malformed: " + msg);
                incomplete = true;
            } else {
                throw e;
            }
        }
        if (!incomplete && !walk.capped && reader.remaining() > 0) {
            int start = reader.position();
            int remaining = reader.remaining();
            walk.line(start, bytes.length, label + ".<end>",
                    "trailing " + remaining + " byte(s) ignored", null);
        }
        String text = walk.output.toString();
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return new InspectResult(text.substring(0, end), walk.entries);
    }

    /** Decodes {@code bytes} as {@code target} and describes every member's
     *  byte span, encoding and decoded value (annotated hex-dump, LF endings).
     *  Absent Optional/WhenCondition members appear as {@code <absent: ...>} markers;
     *  truncated/malformed input ends the dump with a marker instead of
     *
     * @param target the model type to inspect
     * @param bytes the encoded bytes to inspect
     * @return the human-readable inspection text
     *  throwing. Unknown union tags and depth violations throw. */
    public static String inspect(LayoutTarget target, byte[] bytes) {
        return inspectCore(target, bytes, ScribeOptions.defaults()).text;
    }

    /** {@link #inspect} with explicit caps.
     *
     * @param target the model type to inspect
     * @param bytes the encoded bytes to inspect
     * @param options codec options
     * @return the human-readable inspection text
     */
    public static String inspectWithOptions(LayoutTarget target, byte[] bytes, ScribeOptions options) {
        return inspectCore(target, bytes, options).text;
    }

    /** The structured equivalent of {@link #inspect}: one {@link ScribeInspectEntry}
 *
 * @param target the model type to inspect
 * @param bytes the encoded bytes to inspect
 * @return one entry per member/field encountered
     *  per member, in stream order, with markers for absent/truncated data. */
    public static List<ScribeInspectEntry> inspectEntries(LayoutTarget target, byte[] bytes) {
        return inspectCore(target, bytes, ScribeOptions.defaults()).entries;
    }

    /** {@link #inspectEntries} with explicit caps.
     *
     * @param target the model type to inspect
     * @param bytes the encoded bytes to inspect
     * @param options codec options
     * @return one entry per member/field encountered
     */
    public static List<ScribeInspectEntry> inspectEntriesWithOptions(LayoutTarget target, byte[] bytes, ScribeOptions options) {
        return inspectCore(target, bytes, options).entries;
    }
}
