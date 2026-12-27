package software.mar3ksoftware.streamscribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Model definitions and the serialize/deserialize walk (WIRE-SPEC sections
 *  1, 6, 8, 10, 12): fields in ascending order, bit groups, WhenCondition-gated
 *  members, trailing Optionals, PadAfter, depth/length caps.
 *
 *  <p>A model instance ("row") is a {@code Map<String,Object>} keyed by member
 *  name; readers produce rows in field order.</p> */
public final class ScribeModel {
    private ScribeModel() {
    }

    /** Fields sorted by (order, bitOffset).
     *
     * @param fields the fields to sort
     * @return a new list sorted by (order, bitOffset)
     */
    public static List<FieldDef> sortFields(List<FieldDef> fields) {
        List<FieldDef> out = new ArrayList<FieldDef>(fields);
        out.sort(new Comparator<FieldDef>() {
            @Override
            /**
             * Compares fields by (order, bitOffset).
             *
             * @param a the first field
             * @param b the second field
             * @return a negative, zero, or positive value as a orders before, equal to, or after b
             */
            public int compare(FieldDef a, FieldDef b) {
                int c = Integer.compare(a.order, b.order);
                if (c != 0) {
                    return c;
                }
                int ao = a.bitOffset == null ? 0 : a.bitOffset.intValue();
                int bo = b.bitOffset == null ? 0 : b.bitOffset.intValue();
                return Integer.compare(ao, bo);
            }
        });
        return out;
    }

    /** Groups consecutive same-order bit fields (a group is a bit group when
 *
 * @param fields the sorted fields to group
 * @return the fields partitioned into consecutive same-order groups
     *  it has more than one member or its single member carries a bit width). */
    public static List<List<FieldDef>> groupFields(List<FieldDef> fields) {
        List<List<FieldDef>> groups = new ArrayList<List<FieldDef>>();
        for (FieldDef field : fields) {
            boolean joinsLast = !groups.isEmpty()
                    && groups.get(groups.size() - 1).get(0).order == field.order
                    && field.bitWidth != null;
            if (joinsLast) {
                groups.get(groups.size() - 1).add(field);
            } else {
                List<FieldDef> group = new ArrayList<FieldDef>();
                group.add(field);
                groups.add(group);
            }
        }
        return groups;
    }

    private static boolean isBitGroup(List<FieldDef> group) {
        return group.size() > 1 || group.get(0).bitWidth != null;
    }

    private static void validateTypeReady(TypeOptions t, String label) {
        switch (t.kind) {
            case Scalar:
            case Str:
            case Bytes:
            case Model:
            case Union:
            case Enum:
                return;
            case Array:
                validateTypeReady(t.element, label + "[]");
                return;
            case Custom:
                if (t.converter == null && t.converterName == null) {
                    throw new ScribeFormatException(label + ": type 'custom' needs a converter.");
                }
                return;
            default:
                return;
        }
    }

    /** Validates a model definition (names, bit groups, WhenCondition sources), sorts
 *
 * @param def the model definition to validate and register
 * @return the registered model definition
     *  its fields, and returns the definition to pass to serialize/deserialize. */
    public static ModelDef defineModel(ModelDef def) {
        if (def.name == null || def.name.isEmpty()) {
            throw new ScribeFormatException("defineModel expects { name, fields: [...] }.");
        }
        List<FieldDef> fields = sortFields(def.fields);
        ModelDef sortedModel = new ModelDef(def.name, fields);
        sortedModel.defaultEndian = def.defaultEndian;
        sortedModel.defaultLengthPrefix = def.defaultLengthPrefix;

        Set<String> names = new HashSet<String>();
        for (FieldDef field : fields) {
            if (!names.add(field.name)) {
                throw new ScribeFormatException(
                        "Duplicate member name '" + field.name + "' in model '" + def.name + "'.");
            }
            validateTypeReady(field.type, field.name);
            if (field.when != null) {
                WhenCondition.Condition condition = WhenCondition.parseWhen(field, sortedModel);
                FieldDef source = sortedModel.field(condition.source);
                int sourceOrder = source == null ? 0 : source.order;
                if (sourceOrder >= field.order) {
                    throw new ScribeFormatException("When on member '" + field.name + "' refers to '"
                            + condition.source + "', which must have a lower order.");
                }
            }
        }
        for (List<FieldDef> group : groupFields(fields)) {
            int order = group.get(0).order;
            if (group.size() > 1) {
                for (FieldDef field : group) {
                    if (field.bitWidth == null) {
                        throw new ScribeFormatException("Order " + order + " in model '" + def.name
                                + "' mixes bit fields with whole members.");
                    }
                    Bitfields.validateBitField(field, def.name);
                }
                Endian endian0 = TypeResolution.resolveEndian(group.get(0).type, def);
                for (FieldDef field : group) {
                    if (TypeResolution.resolveEndian(field.type, def) != endian0) {
                        throw new ScribeFormatException("Bit group at order " + order + " in model '"
                                + def.name + "' mixes endiannesses.");
                    }
                }
            } else if (group.get(0).bitWidth != null) {
                Bitfields.validateBitField(group.get(0), def.name);
            }
        }
        // Mixed bit/whole at one order (e.g. [whole@5, bit@5]).
        {
            int i = 0;
            while (i < fields.size()) {
                int order = fields.get(i).order;
                int j = i + 1;
                while (j < fields.size() && fields.get(j).order == order) {
                    j++;
                }
                if (j - i > 1) {
                    boolean anyBit = false;
                    boolean anyWhole = false;
                    for (int k = i; k < j; k++) {
                        if (fields.get(k).bitWidth != null) {
                            anyBit = true;
                        } else {
                            anyWhole = true;
                        }
                    }
                    if (anyBit && anyWhole) {
                        throw new ScribeFormatException("Order " + order + " in model '" + def.name
                                + "' mixes bit fields with whole members.");
                    }
                }
                i = j;
            }
        }
        // Duplicate whole-member orders.
        Set<Integer> seen = new HashSet<Integer>();
        for (List<FieldDef> group : groupFields(fields)) {
            if (isBitGroup(group)) {
                continue;
            }
            if (!seen.add(Integer.valueOf(group.get(0).order))) {
                throw new ScribeFormatException(
                        "Duplicate order " + group.get(0).order + " in model '" + def.name + "'.");
            }
        }
        ModelDef result = new ModelDef(def.name, fields);
        result.defaultEndian = def.defaultEndian;
        result.defaultLengthPrefix = def.defaultLengthPrefix;
        return result;
    }

    private static void writeField(WireWriter writer, FieldDef field, Map<String, Object> row,
                                   ModelDef model, CodecContext ctx) {
        if (field.when != null) {
            WhenCondition.Condition condition = WhenCondition.parseWhen(field, model);
            if (!WhenCondition.evaluateWhen(condition, row)) {
                return;
            }
        }
        Typed.Env env = new Typed.Env(
                TypeResolution.resolveEndian(field.type, model),
                TypeResolution.resolvePrefix(field.type, model));
        Object value = row == null ? null : row.get(field.name);
        Typed.writeTyped(writer, field.type, value, env, ctx, row, field);
        if (field.padAfter > 0) {
            writer.writePadding(field.padAfter);
        }
    }

    /** Writes a whole model value to a writer (depth-checked).
     *
     * @param writer the writer to write to
     * @param model the model definition
     * @param row the model row to write
     * @param ctx the codec context
     */
    public static void writeModel(WireWriter writer, ModelDef model, Map<String, Object> row, CodecContext ctx) {
        if (ctx.depth > ctx.options.maxDepth) {
            throw new ScribeFormatException("Model '" + model.name
                    + "' exceeds the maximum nesting depth of " + ctx.options.maxDepth + ".");
        }
        for (List<FieldDef> group : groupFields(sortFields(model.fields))) {
            if (isBitGroup(group)) {
                Bitfields.writeBitGroup(writer, group, row, model);
            } else {
                writeField(writer, group.get(0), row, model, ctx);
            }
        }
    }

    /** Serializes a row against a model definition to wire bytes.
     *
     * @param model the model definition
     * @param row the model row to serialize
     * @return the encoded model bytes
     */
    public static byte[] serialize(ModelDef model, Map<String, Object> row) {
        return serializeWithOptions(model, row, ScribeOptions.defaults());
    }

    /** Serializes with explicit caps.
     *
     * @param model the model definition
     * @param row the model row to serialize
     * @param options codec options
     * @return the encoded model bytes
     */
    public static byte[] serializeWithOptions(ModelDef model, Map<String, Object> row, ScribeOptions options) {
        WireWriter writer = new WireWriter();
        writeModel(writer, model, row, CodecContext.withOptions(options));
        return writer.toBytes();
    }

    /** Serializes into an existing {@link WireWriter} at its current end.
     *
     * @param writer the writer (WireWriter or MutableStream) to write to
     * @param model the model definition
     * @param row the model row to write
     * @param options codec options
     */
    public static void writeObject(WireWriter writer, ModelDef model, Map<String, Object> row, ScribeOptions options) {
        writeModel(writer, model, row, CodecContext.withOptions(options));
    }

    /** Serializes into an existing {@link WireWriter} with default caps.
     *
     * @param writer the writer (WireWriter or MutableStream) to write to
     * @param model the model definition
     * @param row the model row to write
     */
    public static void writeObject(WireWriter writer, ModelDef model, Map<String, Object> row) {
        writeObject(writer, model, row, ScribeOptions.defaults());
    }

    /** Exact wire size (serializes into a scratch buffer and measures).
     *
     * @param model the model definition
     * @param row the model row
     * @return the exact wire size in bytes
     */
    public static int serializedSize(ModelDef model, Map<String, Object> row) {
        return serialize(model, row).length;
    }

    /** Reads a whole model value from a reader (depth-checked).
     *
     * @param reader the reader to read from
     * @param model the model definition
     * @param ctx the codec context
     * @return the decoded model row
     */
    public static Map<String, Object> readModel(WireReader reader, ModelDef model, CodecContext ctx) {
        if (ctx.depth > ctx.options.maxDepth) {
            throw new ScribeFormatException("Model '" + model.name
                    + "' exceeds the maximum nesting depth of " + ctx.options.maxDepth + ".");
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        List<List<FieldDef>> groups = groupFields(sortFields(model.fields));
        int gi = 0;
        while (gi < groups.size()) {
            List<FieldDef> group = groups.get(gi);
            if (isBitGroup(group)) {
                Bitfields.readBitGroup(reader, group, model, row);
                gi++;
                continue;
            }
            FieldDef field = group.get(0);
            if (field.when != null) {
                WhenCondition.Condition condition = WhenCondition.parseWhen(field, model);
                if (!WhenCondition.evaluateWhen(condition, row)) {
                    row.put(field.name, TypeResolution.defaultValueFor(field.type));
                    gi++;
                    continue;
                }
            }
            if (field.optional && reader.atEnd()) {
                for (int r = gi; r < groups.size(); r++) {
                    for (FieldDef rest : groups.get(r)) {
                        row.put(rest.name, TypeResolution.defaultValueFor(rest.type));
                    }
                }
                break;
            }
            Typed.Env env = new Typed.Env(
                    TypeResolution.resolveEndian(field.type, model),
                    TypeResolution.resolvePrefix(field.type, model));
            Object value = Typed.readTyped(reader, field.type, env, ctx, row, field);
            row.put(field.name, value);
            if (field.padAfter > 0) {
                reader.skip(field.padAfter);
            }
            gi++;
        }
        return row;
    }

    /** Deserializes wire bytes against a model definition.
     *
     * @param model the model definition
     * @param bytes the encoded model bytes
     * @return the decoded model row
     */
    public static Map<String, Object> deserialize(ModelDef model, byte[] bytes) {
        return deserializeWithOptions(model, bytes, ScribeOptions.defaults());
    }

    /** Deserializes with explicit caps (the reader cap comes from {@code options}).
     *
     * @param model the model definition
     * @param bytes the encoded model bytes
     * @param options codec options
     * @return the decoded model row
     */
    public static Map<String, Object> deserializeWithOptions(ModelDef model, byte[] bytes, ScribeOptions options) {
        WireReader reader = new WireReader(bytes, options.maxArrayLength);
        return readObject(reader, model, options);
    }

    /** Deserializes from an existing reader at its current cursor.
     *
     * @param reader the reader (WireReader or ImmutableStream) to read from
     * @param model the model definition
     * @param options codec options
     * @return the decoded model row
     */
    public static Map<String, Object> readObject(WireReader reader, ModelDef model, ScribeOptions options) {
        return readModel(reader, model, CodecContext.withOptions(options));
    }

    /** Deserializes from an existing reader with default caps.
     *
     * @param reader the reader (WireReader or ImmutableStream) to read from
     * @param model the model definition
     * @return the decoded model row
     */
    public static Map<String, Object> readObject(WireReader reader, ModelDef model) {
        return readObject(reader, model, ScribeOptions.defaults());
    }
}
