package software.mar3ksoftware.streamscribe;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Schema exporters mirroring .NET {@code ScribeSchema} and the other ports:
 *  JSON Schema of the JSON projection, plain DTO types in
 *  TypeScript/Python/Go/Rust/Dart/Kotlin, annotated C# models, proto3, and
 *  annotated model definitions (TS defineModel, Python @scribe_model, Go
 *  scribe tags). These describe the <em>JSON projection / field layout</em>,
 *  not byte layout (except the annotated forms, which carry wire options).
 *
 *  <p>All functions take a {@link LayoutTarget} (model or union root) and
 *  emit nested types first collected transitively, in the same order as the
 *  other ports.</p> */
public final class ScribeSchema {
    private ScribeSchema() {
    }

    /** Short type name: the part after the last {@code .}. */
    public static String shortName(String fullName) {
        int i = fullName.lastIndexOf('.');
        return i >= 0 ? fullName.substring(i + 1) : fullName;
    }

    private static String jsonString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static List<Map.Entry<Integer, ModelDef>> sortedCases(UnionDef union) {
        List<Map.Entry<Integer, ModelDef>> cases =
                new ArrayList<Map.Entry<Integer, ModelDef>>(union.cases.entrySet());
        cases.sort(new Comparator<Map.Entry<Integer, ModelDef>>() {
            @Override
            public int compare(Map.Entry<Integer, ModelDef> a, Map.Entry<Integer, ModelDef> b) {
                return Integer.compare(a.getKey().intValue(), b.getKey().intValue());
            }
        });
        return cases;
    }

    private static ModelDef nestedModelOf(TypeOptions t) {
        if (t.kind == TypeKind.Model) {
            return t.modelDef;
        }
        if (t.kind == TypeKind.Array) {
            return nestedModelOf(t.element);
        }
        return null;
    }

    private static List<BigInteger> enumValues(EnumDef def) {
        List<BigInteger> values = new ArrayList<BigInteger>(def.values.values());
        values.sort(null);
        return values;
    }

    private static List<Map.Entry<String, BigInteger>> enumPairs(EnumDef def) {
        List<Map.Entry<String, BigInteger>> pairs =
                new ArrayList<Map.Entry<String, BigInteger>>(def.values.entrySet());
        pairs.sort(new Comparator<Map.Entry<String, BigInteger>>() {
            @Override
            public int compare(Map.Entry<String, BigInteger> a, Map.Entry<String, BigInteger> b) {
                return a.getKey().compareTo(b.getKey());
            }
        });
        pairs.sort(new Comparator<Map.Entry<String, BigInteger>>() {
            @Override
            public int compare(Map.Entry<String, BigInteger> a, Map.Entry<String, BigInteger> b) {
                return a.getValue().compareTo(b.getValue());
            }
        });
        return pairs;
    }

    private static String primitiveSchema(ScalarType scalar) {
        switch (scalar) {
            case Bool:
                return "{\"type\":\"boolean\"}";
            case Char:
                return "{\"type\":\"string\"}";
            case Guid:
                return "{\"type\":\"string\",\"format\":\"uuid\"}";
            case DateTime:
            case DateTimeOffset:
                return "{\"type\":\"string\",\"format\":\"date-time\"}";
            case TimeSpan:
                return "{\"type\":\"string\",\"format\":\"duration\"}";
            case Float16:
            case Float32:
            case Float64:
            case Decimal:
                return "{\"type\":\"number\"}";
            case Byte:
            case UInt16:
            case UInt32:
            case UInt64:
                return "{\"type\":\"integer\",\"minimum\":0}";
            default:
                return "{\"type\":\"integer\"}";
        }
    }

    private static String enumSchema(EnumDef def) {
        List<BigInteger> values = enumValues(def);
        if (values.isEmpty()) {
            return "{\"type\":\"integer\"}";
        }
        List<String> parts = new ArrayList<String>();
        for (BigInteger v : values) {
            parts.add(v.toString());
        }
        return "{\"type\":\"integer\",\"enum\":[" + String.join(",", parts) + "]}";
    }

    private static String appendTypeSchema(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "{\"type\":\"string\"}";
            case Bytes:
                return "{\"type\":\"string\",\"contentEncoding\":\"base64\"}";
            case Array:
                return "{\"type\":\"array\",\"items\":" + appendTypeSchema(t.element) + "}";
            case Model:
                return "{\"$ref\":\"#/$defs/" + shortName(t.modelDef.name) + "\"}";
            case Union:
                return "{\"$ref\":\"#/$defs/" + shortName(t.unionDef.name) + "\"}";
            case Enum:
                return enumSchema(t.enumDef);
            case Custom:
                return "{}";
            case Scalar:
            default:
                return primitiveSchema(t.scalar);
        }
    }

    private static String objectSchema(ModelDef model) {
        List<FieldDef> fields = ScribeModel.sortFields(model.fields);
        StringBuilder out = new StringBuilder("\"type\":\"object\",\"properties\":{");
        boolean first = true;
        for (FieldDef field : fields) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append(jsonString(field.name)).append(':').append(appendTypeSchema(field.type));
        }
        out.append('}');
        List<String> required = new ArrayList<String>();
        for (FieldDef f : fields) {
            if (!f.optional && f.when == null) {
                required.add(jsonString(f.name));
            }
        }
        if (!required.isEmpty()) {
            out.append(",\"required\":[").append(String.join(",", required)).append(']');
        }
        return out.toString();
    }

    private static void collectDefsVisitCase(ModelDef model, List<LayoutTarget> defs, List<String> seen) {
        if (!seen.contains(model.name)) {
            seen.add(model.name);
            defs.add(LayoutTarget.ofModel(model));
            for (FieldDef field : model.fields) {
                collectDefsVisitType(field.type, defs, seen);
            }
        }
    }

    private static void collectDefsVisitType(TypeOptions t, List<LayoutTarget> defs, List<String> seen) {
        if (t.kind == TypeKind.Union) {
            if (!seen.contains(t.unionDef.name)) {
                seen.add(t.unionDef.name);
                defs.add(LayoutTarget.ofUnion(t.unionDef));
            }
            for (Map.Entry<Integer, ModelDef> e : sortedCases(t.unionDef)) {
                collectDefsVisitCase(e.getValue(), defs, seen);
            }
            return;
        }
        ModelDef nested = nestedModelOf(t);
        if (nested != null) {
            collectDefsVisitCase(nested, defs, seen);
        }
    }

    private static List<LayoutTarget> collectDefs(LayoutTarget root) {
        List<LayoutTarget> defs = new ArrayList<LayoutTarget>();
        List<String> seen = new ArrayList<String>();
        if (!root.isModel()) {
            for (Map.Entry<Integer, ModelDef> e : sortedCases(root.union)) {
                collectDefsVisitCase(e.getValue(), defs, seen);
            }
        } else {
            for (FieldDef field : root.model.fields) {
                collectDefsVisitType(field.type, defs, seen);
            }
        }
        return defs;
    }

    /** JSON Schema (draft 2020-12) of the model's JSON projection, compact form.
     *  Nested models land in {@code $defs}; union roots export as {@code oneOf} $refs. */
    public static String toJsonSchema(LayoutTarget target) {
        List<LayoutTarget> defs = collectDefs(target);
        StringBuilder out = new StringBuilder();
        out.append("{\"$schema\":\"https://json-schema.org/draft/2020-12/schema\",\"$id\":\"https://streamscribe/")
                .append(target.name()).append("\",\"title\":").append(jsonString(shortName(target.name()))).append(';');
        if (!target.isModel()) {
            List<String> refs = new ArrayList<String>();
            for (Map.Entry<Integer, ModelDef> e : sortedCases(target.union)) {
                refs.add("{\"$ref\":\"#/$defs/" + shortName(e.getValue().name) + "\"}");
            }
            out.append("\"oneOf\":[").append(String.join(",", refs)).append(']');
        } else {
            out.append(objectSchema(target.model));
        }
        if (!defs.isEmpty()) {
            List<LayoutTarget> ordered = new ArrayList<LayoutTarget>(defs);
            ordered.sort(new Comparator<LayoutTarget>() {
                @Override
                public int compare(LayoutTarget a, LayoutTarget b) {
                    return a.name().compareTo(b.name());
                }
            });
            out.append(",\"$defs\":{");
            List<String> parts = new ArrayList<String>();
            for (LayoutTarget m : ordered) {
                String body = !m.isModel()
                        ? "\"type\":\"object\",\"properties\":{}"
                        : objectSchema(m.model);
                parts.add(jsonString(shortName(m.name())) + ":{" + body + "}");
            }
            out.append(String.join(",", parts));
            out.append('}');
        }
        out.append('}');
        return out.toString();
    }

    // ---------------------------------------------------------------------------
    // collectOrdered / collectEnums (shared by the text exporters)
    // ---------------------------------------------------------------------------

    private static void collectOrderedVisitCase(ModelDef model, List<LayoutTarget> ordered, List<String> seen) {
        if (!seen.contains(model.name)) {
            seen.add(model.name);
            ordered.add(LayoutTarget.ofModel(model));
            for (FieldDef field : ScribeModel.sortFields(model.fields)) {
                collectOrderedVisitType(field.type, ordered, seen);
            }
        }
    }

    private static void collectOrderedVisitType(TypeOptions t, List<LayoutTarget> ordered, List<String> seen) {
        if (t.kind == TypeKind.Union) {
            if (!seen.contains(t.unionDef.name)) {
                seen.add(t.unionDef.name);
                ordered.add(LayoutTarget.ofUnion(t.unionDef));
                for (Map.Entry<Integer, ModelDef> e : sortedCases(t.unionDef)) {
                    collectOrderedVisitCase(e.getValue(), ordered, seen);
                }
            }
            return;
        }
        ModelDef nested = nestedModelOf(t);
        if (nested != null) {
            collectOrderedVisitCase(nested, ordered, seen);
        }
    }

    private static List<LayoutTarget> collectOrdered(LayoutTarget root) {
        List<LayoutTarget> ordered = new ArrayList<LayoutTarget>();
        ordered.add(root);
        List<String> seen = new ArrayList<String>();
        seen.add(root.name());
        if (!root.isModel()) {
            for (Map.Entry<Integer, ModelDef> e : sortedCases(root.union)) {
                collectOrderedVisitCase(e.getValue(), ordered, seen);
            }
        } else {
            for (FieldDef field : ScribeModel.sortFields(root.model.fields)) {
                collectOrderedVisitType(field.type, ordered, seen);
            }
        }
        return ordered;
    }

    private static void collectEnumsVisitType(TypeOptions t, List<EnumDef> byName) {
        if (t.kind == TypeKind.Enum && t.enumDef.name != null && !t.enumDef.name.isEmpty()) {
            boolean present = false;
            for (EnumDef e : byName) {
                if (e.name.equals(t.enumDef.name)) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                byName.add(t.enumDef);
            }
        }
        if (t.kind == TypeKind.Array) {
            collectEnumsVisitType(t.element, byName);
        }
    }

    private static List<EnumDef> collectEnums(List<LayoutTarget> models) {
        List<EnumDef> byName = new ArrayList<EnumDef>();
        for (LayoutTarget model : models) {
            if (model.isModel()) {
                for (FieldDef field : model.model.fields) {
                    collectEnumsVisitType(field.type, byName);
                }
            }
        }
        byName.sort(new Comparator<EnumDef>() {
            @Override
            public int compare(EnumDef a, EnumDef b) {
                return a.name.compareTo(b.name);
            }
        });
        return byName;
    }

    private static boolean isOptionalField(FieldDef field) {
        return field.optional || field.when != null;
    }

    // ---------------------------------------------------------------------------
    // TypeScript interfaces
    // ---------------------------------------------------------------------------

    private static String primitiveTsType(ScalarType scalar) {
        switch (scalar) {
            case Bool:
                return "boolean";
            case Char:
            case Guid:
            case DateTime:
            case DateTimeOffset:
            case TimeSpan:
                return "string";
            case Int64:
            case UInt64:
                return "bigint";
            default:
                return "number";
        }
    }

    private static String tsTypeOf(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "string";
            case Bytes:
                return "Uint8Array";
            case Array:
                return tsTypeOf(t.element) + "[]";
            case Model:
                return shortName(t.modelDef.name);
            case Union:
                return shortName(t.unionDef.name);
            case Enum:
                return t.enumDef.name == null || t.enumDef.name.isEmpty()
                        ? "number" : shortName(t.enumDef.name);
            case Custom:
                return "unknown";
            case Scalar:
            default:
                return primitiveTsType(t.scalar);
        }
    }

    /** TypeScript source: one {@code export interface} per model, one
     *  {@code export type} per union root and per named enum. */
    public static String toTypeScript(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        StringBuilder out = new StringBuilder();
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append("export type ").append(shortName(entry.union.name)).append(" = ")
                        .append(String.join(" | ", names)).append(";\n");
            } else {
                out.append("export interface ").append(shortName(entry.model.name)).append(" {\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    out.append("  ").append(field.name).append(isOptionalField(field) ? "?" : "")
                            .append(": ").append(tsTypeOf(field.type)).append(";\n");
                }
                out.append("}\n");
            }
        }
        for (EnumDef def : collectEnums(ordered)) {
            List<BigInteger> values = enumValues(def);
            if (values.isEmpty()) {
                out.append("export type ").append(shortName(def.name)).append(" = number;\n");
            } else {
                List<String> parts = new ArrayList<String>();
                for (BigInteger v : values) {
                    parts.add(v.toString());
                }
                out.append("export type ").append(shortName(def.name)).append(" = ")
                        .append(String.join(" | ", parts)).append(";\n");
            }
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------------
    // Shared language type mapping (python/go/rust/dart/kotlin DTOs)
    // ---------------------------------------------------------------------------

    private enum Lang { Python, Go, Rust, Dart, Kotlin }

    private static String langPrimitive(Lang lang, ScalarType scalar, String enumName) {
        if (enumName != null) {
            return shortName(enumName);
        }
        String s = scalar.wireName();
        switch (lang) {
            case Python:
                switch (scalar) {
                    case Bool:
                        return "bool";
                    case Float16:
                    case Float32:
                    case Float64:
                    case Decimal:
                        return "float";
                    case Char:
                    case Guid:
                    case DateTime:
                    case DateTimeOffset:
                    case TimeSpan:
                        return "str";
                    default:
                        return "int";
                }
            case Go:
                switch (s) {
                    case "bool": return "bool";
                    case "char":
                    case "guid":
                    case "datetime":
                    case "datetimeoffset":
                    case "timespan":
                        return "string";
                    case "byte": return "uint8";
                    case "sbyte": return "int8";
                    case "int16": return "int16";
                    case "uint16": return "uint16";
                    case "uint32": return "uint32";
                    case "int64": return "int64";
                    case "uint64": return "uint64";
                    case "float16":
                    case "float32":
                        return "float32";
                    case "float64":
                    case "decimal":
                        return "float64";
                    default:
                        return "int32";
                }
            case Rust:
                switch (s) {
                    case "bool": return "bool";
                    case "char":
                    case "guid":
                    case "datetime":
                    case "datetimeoffset":
                    case "timespan":
                        return "String";
                    case "byte": return "u8";
                    case "sbyte": return "i8";
                    case "int16": return "i16";
                    case "uint16": return "u16";
                    case "uint32": return "u32";
                    case "int64": return "i64";
                    case "uint64": return "u64";
                    case "float16":
                    case "float32":
                        return "f32";
                    case "float64":
                    case "decimal":
                        return "f64";
                    default:
                        return "i32";
                }
            case Dart:
                switch (scalar) {
                    case Bool:
                        return "bool";
                    case Char:
                    case Guid:
                    case DateTime:
                    case DateTimeOffset:
                    case TimeSpan:
                        return "String";
                    case Float16:
                    case Float32:
                    case Float64:
                    case Decimal:
                        return "double";
                    default:
                        return "int";
                }
            case Kotlin:
            default:
                switch (s) {
                    case "bool": return "Boolean";
                    case "char":
                    case "guid":
                    case "datetime":
                    case "datetimeoffset":
                    case "timespan":
                        return "String";
                    case "byte": return "UByte";
                    case "sbyte": return "Byte";
                    case "int16": return "Short";
                    case "uint16": return "UShort";
                    case "uint32": return "UInt";
                    case "int64": return "Long";
                    case "uint64": return "ULong";
                    case "float16":
                    case "float32":
                        return "Float";
                    case "float64":
                    case "decimal":
                        return "Double";
                    default:
                        return "Int";
                }
        }
    }

    private static String langType(Lang lang, TypeOptions t) {
        switch (t.kind) {
            case Str:
                switch (lang) {
                    case Python: return "str";
                    case Go: return "string";
                    default: return "String";
                }
            case Bytes:
                switch (lang) {
                    case Python: return "bytes";
                    case Go: return "[]byte";
                    case Rust: return "Vec<u8>";
                    case Dart: return "Uint8List";
                    case Kotlin:
                    default: return "ByteArray";
                }
            case Array: {
                String el = langType(lang, t.element);
                switch (lang) {
                    case Python: return "list[" + el + "]";
                    case Go: return "[]" + el;
                    case Rust: return "Vec<" + el + ">";
                    default: return "List<" + el + ">";
                }
            }
            case Model:
                return shortName(t.modelDef.name);
            case Union:
                return shortName(t.unionDef.name);
            case Enum:
                return langPrimitive(lang, t.enumDef.underlying,
                        t.enumDef.name == null || t.enumDef.name.isEmpty() ? null : t.enumDef.name);
            case Custom:
                return langPrimitive(lang, ScalarType.Int32, null);
            case Scalar:
            default:
                return langPrimitive(lang, t.scalar, null);
        }
    }

    /** Python source: one {@code @dataclass} per model, one {@code IntEnum} per enum. */
    public static String toPython(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        boolean needsOptional = false;
        boolean needsUnion = false;
        boolean hasModel = false;
        for (LayoutTarget e : ordered) {
            if (e.isModel()) {
                hasModel = true;
                for (FieldDef f : ScribeModel.sortFields(e.model.fields)) {
                    if (isOptionalField(f)) {
                        needsOptional = true;
                    }
                }
            } else {
                needsUnion = true;
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("# Generated by ScribeSchema.ToPython \u2014 describes the JSON projection, not the wire bytes.\n");
        out.append("# Optional members (Optional / When) are Optional[...] with no default: pass None explicitly when constructing.\n");
        out.append("from __future__ import annotations\n\n");
        if (hasModel) {
            out.append("from dataclasses import dataclass\n");
        }
        if (!enums.isEmpty()) {
            out.append("from enum import IntEnum\n");
        }
        List<String> typing = new ArrayList<String>();
        if (needsOptional) {
            typing.add("Optional");
        }
        if (needsUnion) {
            typing.add("Union");
        }
        if (!typing.isEmpty()) {
            out.append("from typing import ").append(String.join(", ", typing)).append("\n");
        }
        out.append('\n');
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append(shortName(entry.union.name)).append(" = Union[")
                        .append(String.join(", ", names)).append("]\n\n");
            } else {
                out.append("@dataclass\n");
                out.append("class ").append(shortName(entry.model.name)).append(":\n");
                List<FieldDef> fields = ScribeModel.sortFields(entry.model.fields);
                if (fields.isEmpty()) {
                    out.append("    pass\n");
                }
                for (FieldDef field : fields) {
                    String ft = langType(Lang.Python, field.type);
                    if (isOptionalField(field)) {
                        ft = "Optional[" + ft + "]";
                    }
                    out.append("    ").append(field.name).append(": ").append(ft).append("\n");
                }
                out.append('\n');
            }
        }
        for (EnumDef def : enums) {
            out.append("class ").append(shortName(def.name)).append("(IntEnum):\n");
            List<Map.Entry<String, BigInteger>> pairs = enumPairs(def);
            if (pairs.isEmpty()) {
                out.append("    pass\n");
            }
            for (Map.Entry<String, BigInteger> p : pairs) {
                out.append("    ").append(p.getKey()).append(" = ").append(p.getValue().toString()).append("\n");
            }
            out.append('\n');
        }
        return out.toString();
    }

    /** Go source in package schema: one struct per model, typed constants per enum. */
    public static String toGo(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToGo \u2014 describes the JSON projection, not the wire bytes. DO NOT EDIT.\n");
        out.append("package schema\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append("// ").append(shortName(entry.union.name)).append(" is a union of: ")
                        .append(String.join(", ", names))
                        .append(". On the wire it is discriminated by tag; there is no single Go type.\n");
                out.append("type ").append(shortName(entry.union.name)).append(" interface{}\n\n");
            } else {
                out.append("type ").append(shortName(entry.model.name)).append(" struct {\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    boolean optional = isOptionalField(field);
                    String ft = langType(Lang.Go, field.type);
                    if (optional) {
                        ft = "*" + ft;
                    }
                    out.append("\t").append(field.name).append(' ').append(ft)
                            .append(" `json:\"").append(field.name)
                            .append(optional ? ",omitempty" : "").append("\"`\n");
                }
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            String en = shortName(def.name);
            out.append("type ").append(en).append(' ')
                    .append(langPrimitive(Lang.Go, def.underlying, null)).append("\n");
            out.append("const (\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("\t").append(en).append(p.getKey()).append(' ').append(en)
                        .append(" = ").append(p.getValue().toString()).append("\n");
            }
            out.append(")\n\n");
        }
        return out.toString();
    }

    /** Rust source: serde structs per model, repr enums per enum. */
    public static String toRust(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToRust \u2014 describes the JSON projection, not the wire bytes. DO NOT EDIT.\n");
        out.append("use serde::{Deserialize, Serialize};\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                out.append("#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]\n");
                out.append("#[serde(untagged)]\n");
                out.append("pub enum ").append(shortName(entry.union.name)).append(" {\n");
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    String cn = shortName(e.getValue().name);
                    out.append("    ").append(cn).append("(Box<").append(cn).append(">),\n");
                }
                out.append("}\n\n");
            } else {
                out.append("#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]\n");
                out.append("#[allow(non_snake_case)]\n");
                out.append("pub struct ").append(shortName(entry.model.name)).append(" {\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    String ft = langType(Lang.Rust, field.type);
                    if (isOptionalField(field)) {
                        ft = "Option<" + ft + ">";
                    }
                    out.append("    pub ").append(field.name).append(": ").append(ft).append(",\n");
                }
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            out.append("#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]\n");
            out.append("#[repr(").append(langPrimitive(Lang.Rust, def.underlying, null)).append(")]\n");
            out.append("pub enum ").append(shortName(def.name)).append(" {\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("    ").append(p.getKey()).append(" = ").append(p.getValue().toString()).append(",\n");
            }
            out.append("}\n\n");
        }
        return out.toString();
    }

    private static String dartFromJsonExpr(FieldDef field, String expr, boolean optional) {
        String core;
        switch (field.type.kind) {
            case Str:
                core = expr + " as String";
                break;
            case Bytes:
                core = "Uint8List.fromList((" + expr + " as List<dynamic>).cast<int>())";
                break;
            case Array: {
                TypeOptions element = field.type.element;
                if (element.kind == TypeKind.Model) {
                    core = "(" + expr + " as List<dynamic>).map((e) => "
                            + shortName(element.modelDef.name)
                            + ".fromJson(e as Map<String, dynamic>)).toList()";
                } else if (element.kind == TypeKind.Enum
                        && element.enumDef.name != null && !element.enumDef.name.isEmpty()) {
                    core = "(" + expr + " as List<dynamic>).map((e) => "
                            + shortName(element.enumDef.name)
                            + ".values.firstWhere((v) => v.value == e as int)).toList()";
                } else {
                    core = "(" + expr + " as List<dynamic>).cast<"
                            + langType(Lang.Dart, element) + ">().toList()";
                }
                break;
            }
            case Model:
                core = shortName(field.type.modelDef.name) + ".fromJson(" + expr + " as Map<String, dynamic>)";
                break;
            case Enum:
                if (field.type.enumDef.name != null && !field.type.enumDef.name.isEmpty()) {
                    core = shortName(field.type.enumDef.name)
                            + ".values.firstWhere((v) => v.value == " + expr + " as int)";
                } else {
                    core = expr + " as int";
                }
                break;
            case Scalar:
                switch (field.type.scalar) {
                    case Float16:
                    case Float32:
                    case Float64:
                    case Decimal:
                        core = "(" + expr + " as num).toDouble()";
                        break;
                    case Bool:
                        core = expr + " as bool";
                        break;
                    case Char:
                    case Guid:
                    case DateTime:
                    case DateTimeOffset:
                    case TimeSpan:
                        core = expr + " as String";
                        break;
                    default:
                        core = expr + " as int";
                        break;
                }
                break;
            default:
                core = expr + " as int";
                break;
        }
        return optional ? expr + " == null ? null : " + core : core;
    }

    /** Dart source: one class with fromJson/toJson per model. */
    public static String toDart(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToDart \u2014 describes the JSON projection, not the wire bytes. DO NOT EDIT.\n");
        boolean needsBytes = false;
        for (LayoutTarget e : ordered) {
            if (e.isModel()) {
                for (FieldDef f : ScribeModel.sortFields(e.model.fields)) {
                    if (f.type.kind == TypeKind.Bytes) {
                        needsBytes = true;
                    }
                }
            }
        }
        if (needsBytes) {
            out.append("import 'dart:typed_data';\n");
        }
        out.append('\n');
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append("// ").append(shortName(entry.union.name)).append(" is a union of: ")
                        .append(String.join(", ", names))
                        .append(". On the wire it is discriminated by tag; there is no single Dart type.\n");
                out.append("typedef ").append(shortName(entry.union.name)).append(" = Object;\n\n");
            } else {
                String name = shortName(entry.model.name);
                List<FieldDef> fields = ScribeModel.sortFields(entry.model.fields);
                out.append("class ").append(name).append(" {\n");
                for (FieldDef field : fields) {
                    String ft = langType(Lang.Dart, field.type);
                    if (isOptionalField(field)) {
                        ft = ft + "?";
                    }
                    out.append("  final ").append(ft).append(' ').append(field.name).append(";\n");
                }
                List<String> params = new ArrayList<String>();
                for (FieldDef f : fields) {
                    params.add(isOptionalField(f) ? "this." + f.name : "required this." + f.name);
                }
                out.append("  const ").append(name).append("({")
                        .append(String.join(", ", params)).append("});\n\n");
                out.append("  factory ").append(name).append(".fromJson(Map<String, dynamic> json) =>\n");
                List<String> args = new ArrayList<String>();
                for (FieldDef f : fields) {
                    args.add(f.name + ": " + dartFromJsonExpr(f, "json['" + f.name + "']", isOptionalField(f)));
                }
                out.append("      ").append(name).append('(')
                        .append(String.join(", ", args)).append(");\n\n");
                out.append("  Map<String, dynamic> toJson() => <String, dynamic>{\n");
                for (FieldDef field : fields) {
                    String v = field.type.kind == TypeKind.Enum
                            ? field.name + ".value" : field.name;
                    out.append("        '").append(field.name).append("': ").append(v).append(",\n");
                }
                out.append("      };\n");
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            String en = shortName(def.name);
            out.append("enum ").append(en).append(" {\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("  ").append(p.getKey()).append(",\n");
            }
            out.append("}\n");
            out.append("extension ").append(en).append("Value on ").append(en).append(" {\n");
            out.append("  int get value => switch (this) {\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("        ").append(en).append('.').append(p.getKey())
                        .append(" => ").append(p.getValue().toString()).append(",\n");
            }
            out.append("      };\n");
            out.append("}\n\n");
        }
        return out.toString();
    }

    /** Kotlin source: kotlinx.serialization data classes. */
    public static String toKotlin(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToKotlin \u2014 describes the JSON projection, not the wire bytes. DO NOT EDIT.\n");
        out.append("import kotlinx.serialization.Serializable\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append("// ").append(shortName(entry.union.name)).append(" is a union of: ")
                        .append(String.join(", ", names))
                        .append(". On the wire it is discriminated by tag; there is no single Kotlin type.\n");
                out.append("typealias ").append(shortName(entry.union.name)).append(" = Any\n\n");
            } else {
                out.append("@Serializable\n");
                out.append("data class ").append(shortName(entry.model.name)).append("(\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    boolean optional = isOptionalField(field);
                    String ft = langType(Lang.Kotlin, field.type);
                    String suffix;
                    if (optional) {
                        suffix = "? = null";
                    } else if (field.type.kind == TypeKind.Array) {
                        suffix = " = emptyList()";
                    } else {
                        suffix = "";
                    }
                    out.append("    val ").append(field.name).append(": ").append(ft).append(suffix).append(",\n");
                }
                out.append(")\n\n");
            }
        }
        for (EnumDef def : enums) {
            out.append("@Serializable\n");
            out.append("enum class ").append(shortName(def.name)).append("(val value: Int) {\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("    ").append(p.getKey()).append('(').append(p.getValue().toString()).append("),\n");
            }
            out.append("}\n\n");
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------------
    // C# annotated models + proto3
    // ---------------------------------------------------------------------------

    private static String csharpPrimitive(ScalarType scalar) {
        switch (scalar) {
            case Bool: return "bool";
            case Byte: return "byte";
            case SByte: return "sbyte";
            case Int16: return "short";
            case UInt16: return "ushort";
            case Int32: return "int";
            case UInt32: return "uint";
            case Int64: return "long";
            case UInt64: return "ulong";
            case Float16: return "Half";
            case Float32: return "float";
            case Float64: return "double";
            case Decimal: return "decimal";
            case Char: return "char";
            case Guid: return "Guid";
            case DateTime: return "DateTime";
            case DateTimeOffset: return "DateTimeOffset";
            case TimeSpan: return "TimeSpan";
            default: return "int";
        }
    }

    private static String csharpType(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "string";
            case Bytes:
                return "byte[]";
            case Array: {
                String el = csharpType(t.element);
                return t.collection == CollectionKind.List ? "List<" + el + ">" : el + "[]";
            }
            case Model:
                return shortName(t.modelDef.name);
            case Union:
                return shortName(t.unionDef.name);
            case Enum:
                return t.enumDef.name == null || t.enumDef.name.isEmpty()
                        ? csharpPrimitive(t.enumDef.underlying) : shortName(t.enumDef.name);
            case Custom:
                return "int";
            case Scalar:
            default:
                return csharpPrimitive(t.scalar);
        }
    }

    private static String formatNameOfCs(IntFormat format) {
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

    private static String csharpFieldAttr(FieldDef field) {
        List<String> parts = new ArrayList<String>();
        parts.add(Integer.toString(field.order));
        if (field.bitWidth != null) {
            if (field.bitOffset != null && field.bitOffset.intValue() != 0) {
                parts.add("BitOffset = " + field.bitOffset.intValue());
            }
            parts.add("BitWidth = " + field.bitWidth.intValue());
        }
        if (field.when != null) {
            String when = field.when;
            if (when.contains("==") || when.contains("!=")) {
                parts.add("When = \"" + when.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
            } else {
                parts.add("When = nameof(" + when + ")");
            }
        }
        if (field.countFrom != null) {
            parts.add("CountFrom = nameof(" + field.countFrom + ")");
        }
        if (field.optional) {
            parts.add("Optional = true");
        }
        if (field.padAfter != 0) {
            parts.add("PadAfter = " + field.padAfter);
        }
        if (field.type.fixedLength != null && field.type.fixedLength.intValue() != 0) {
            parts.add("FixedLength = " + field.type.fixedLength.intValue());
        }
        if (field.type.format != IntFormat.Default) {
            parts.add("Format = ScribeFormat." + formatNameOfCs(field.type.format));
        }
        if (field.type.lengthPrefix != null) {
            String pname;
            switch (field.type.lengthPrefix) {
                case None: pname = "None"; break;
                case U8: pname = "U8"; break;
                case U16: pname = "U16"; break;
                case U32: pname = "U32"; break;
                case VarUInt32:
                default: pname = "VarUInt32"; break;
            }
            parts.add("LengthPrefix = ScribeLengthPrefix." + pname);
        }
        if (field.type.textEncoding != null) {
            String ename = null;
            switch (field.type.textEncoding) {
                case Ascii: ename = "Ascii"; break;
                case Latin1: ename = "Latin1"; break;
                case Utf16Le: ename = "Utf16"; break;
                case Utf16Be: ename = "Utf16BE"; break;
                case Utf8:
                default: ename = null; break;
            }
            if (ename != null) {
                parts.add("TextEncoding = ScribeTextEncoding." + ename);
            }
        }
        return "[ScribeField(" + String.join(", ", parts) + ")]";
    }

    /** C# annotated model classes (mirrors {@code ScribeSchema.ToCSharp}). */
    public static String toCSharp(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToCSharp \u2014 annotated model classes mirroring the StreamScribe wire layout. DO NOT EDIT.\n");
        out.append("using System;\nusing System.Collections.Generic;\nusing StreamScribe.Serialization;\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                out.append("[ScribeSerializable]\n");
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    out.append("[ScribeUnionCase(").append(e.getKey()).append(", typeof(").append(shortName(e.getValue().name)).append("))]\n");
                }
                out.append("public abstract partial class ").append(shortName(entry.union.name)).append("\n{\n}\n\n");
            } else {
                out.append("[ScribeSerializable]\n");
                out.append("public sealed partial class ").append(shortName(entry.model.name)).append("\n{\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    String init;
                    switch (field.type.kind) {
                        case Str:
                            init = " = \"\";";
                            break;
                        case Bytes:
                            init = " = [];";
                            break;
                        case Model:
                            init = " = new();";
                            break;
                        case Array:
                            init = field.type.collection == CollectionKind.List ? " = new();" : " = [];";
                            break;
                        default:
                            init = "";
                            break;
                    }
                    out.append("    ").append(csharpFieldAttr(field)).append(" public ")
                            .append(csharpType(field.type)).append(' ').append(field.name)
                            .append(" { get; set; }").append(init).append("\n");
                }
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            out.append("public enum ").append(shortName(def.name)).append("\n{\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("    ").append(p.getKey()).append(" = ").append(p.getValue().toString()).append(",\n");
            }
            out.append("}\n\n");
        }
        return out.toString();
    }

    private static String protoPrimitive(ScalarType scalar) {
        switch (scalar) {
            case Bool:
                return "bool";
            case SByte:
            case Int16:
            case Int32:
                return "int32";
            case Byte:
            case UInt16:
            case UInt32:
            case Char:
                return "uint32";
            case Int64:
                return "int64";
            case UInt64:
                return "uint64";
            case Float16:
            case Float32:
                return "float";
            case Float64:
                return "double";
            default:
                return "string";
        }
    }

    private static String protoType(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "string";
            case Bytes:
                return "bytes";
            case Array:
                return protoType(t.element);
            case Model:
                return shortName(t.modelDef.name);
            case Union:
                return shortName(t.unionDef.name);
            case Enum:
                return t.enumDef.name == null || t.enumDef.name.isEmpty()
                        ? protoPrimitive(t.enumDef.underlying) : shortName(t.enumDef.name);
            case Custom:
                return "int32";
            case Scalar:
            default:
                return protoPrimitive(t.scalar);
        }
    }

    /** Proto3 schema (mirrors {@code ScribeSchema.ToProto}). */
    public static String toProto(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("syntax = \"proto3\";\n\n");
        out.append("// Code generated by ScribeSchema.ToProto \u2014 describes the field layout, not the StreamScribe wire bytes (which are not protobuf encoding). DO NOT EDIT.\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                String unionName = shortName(entry.union.name);
                List<Map.Entry<Integer, ModelDef>> cases = sortedCases(entry.union);
                for (Map.Entry<Integer, ModelDef> e : cases) {
                    String cn = shortName(e.getValue().name);
                    out.append("message ").append(unionName).append('_').append(cn)
                            .append(" {\n  ").append(cn).append(' ').append(cn).append(" = 1;\n}\n\n");
                }
                out.append("message ").append(unionName).append(" {\n  oneof value {\n");
                int idx = 0;
                for (Map.Entry<Integer, ModelDef> e : cases) {
                    String cn = shortName(e.getValue().name);
                    out.append("    ").append(unionName).append('_').append(cn).append(' ').append(cn)
                            .append(" = ").append(idx + 1).append(";\n");
                    idx++;
                }
                out.append("  }\n}\n\n");
            } else {
                out.append("message ").append(shortName(entry.model.name)).append(" {\n");
                List<FieldDef> fields = ScribeModel.sortFields(entry.model.fields);
                for (int i = 0; i < fields.size(); i++) {
                    FieldDef field = fields.get(i);
                    boolean repeated = field.type.kind == TypeKind.Array;
                    boolean optional = isOptionalField(field)
                            && field.type.kind != TypeKind.Array
                            && field.type.kind != TypeKind.Model
                            && field.type.kind != TypeKind.Union;
                    StringBuilder line = new StringBuilder("  ");
                    if (repeated) {
                        line.append("repeated ");
                    } else if (optional) {
                        line.append("optional ");
                    }
                    line.append(protoType(field.type)).append(' ').append(field.name)
                            .append(" = ").append(i + 1).append(';');
                    if (field.when != null) {
                        String when = field.when;
                        int cut = when.length();
                        int eq = when.indexOf('=');
                        int ne = when.indexOf('!');
                        if (eq >= 0) {
                            cut = Math.min(cut, eq);
                        }
                        if (ne >= 0) {
                            cut = Math.min(cut, ne);
                        }
                        line.append(" // present when ").append(when.substring(0, cut).trim());
                    } else if (field.bitWidth != null) {
                        line.append(" // bit field at offset ")
                                .append(field.bitOffset == null ? 0 : field.bitOffset.intValue())
                                .append(", width ").append(field.bitWidth.intValue())
                                .append(" (packed on the StreamScribe wire)");
                    }
                    out.append(line).append('\n');
                }
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            String en = shortName(def.name);
            List<Map.Entry<String, BigInteger>> pairs = enumPairs(def);
            out.append("enum ").append(en).append(" {\n");
            boolean hasZero = false;
            for (Map.Entry<String, BigInteger> p : pairs) {
                if (p.getValue().signum() == 0) {
                    hasZero = true;
                }
            }
            if (!hasZero) {
                out.append("  ").append(en).append("_UNSPECIFIED = 0;\n");
            }
            for (Map.Entry<String, BigInteger> p : pairs) {
                out.append("  ").append(p.getKey()).append(" = ").append(p.getValue().toString()).append(";\n");
            }
            out.append("}\n\n");
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------------
    // Annotated model definitions (TS defineModel / Python @scribe_model / Go tags)
    // ---------------------------------------------------------------------------

    private static String tsScalarName(TypeOptions t) {
        switch (t.kind) {
            case Scalar:
                return t.scalar.wireName();
            case Str:
                return "string";
            case Bytes:
                return "bytes";
            case Enum:
                return "enum";
            case Model:
                return "model";
            case Union:
                return "union";
            case Array:
                return "array";
            case Custom:
            default:
                return "custom";
        }
    }

    private static String tsModelEnumLiteral(EnumDef def) {
        List<String> parts = new ArrayList<String>();
        if (def.name != null && !def.name.isEmpty()) {
            parts.add("name: '" + shortName(def.name) + "'");
        }
        parts.add("underlying: '" + def.underlying.wireName() + "'");
        List<String> entries = new ArrayList<String>();
        for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
            entries.add(p.getKey() + ": " + p.getValue().toString());
        }
        parts.add("values: { " + String.join(", ", entries) + " }");
        return "{ " + String.join(", ", parts) + " }";
    }

    private static String tsModelElementOptions(TypeOptions t) {
        TypeOptions el = t == null ? TypeOptions.scalar(ScalarType.Int32) : t;
        switch (el.kind) {
            case Enum:
                return "{ type: 'enum', enumType: " + tsModelEnumLiteral(el.enumDef) + " }";
            case Model:
                return "{ type: 'model', model: " + shortName(el.modelDef.name) + " }";
            case Union:
                return "{ type: 'union', union: " + shortName(el.unionDef.name) + " }";
            case Array:
                return "{ type: 'array', element: " + tsModelElementOptions(el.element) + " }";
            default:
                return "{ type: '" + tsScalarName(el) + "' }";
        }
    }

    private static List<String> tsModelFieldParts(FieldDef field) {
        List<String> parts = new ArrayList<String>();
        parts.add("name: '" + field.name + "'");
        parts.add("order: " + field.order);
        switch (field.type.kind) {
            case Array:
                parts.add("type: 'array'");
                parts.add("element: " + tsModelElementOptions(field.type.element));
                if (field.type.collection == CollectionKind.List) {
                    parts.add("collection: 'list'");
                }
                break;
            case Model:
                parts.add("type: 'model'");
                parts.add("model: " + shortName(field.type.modelDef.name));
                break;
            case Union:
                parts.add("type: 'union'");
                parts.add("union: " + shortName(field.type.unionDef.name));
                break;
            case Enum:
                parts.add("type: 'enum'");
                parts.add("enumType: " + tsModelEnumLiteral(field.type.enumDef));
                break;
            default:
                parts.add("type: '" + tsScalarName(field.type) + "'");
                break;
        }
        if (field.type.endian == Endian.Big) {
            parts.add("endian: 'big'");
        }
        if (field.type.format != IntFormat.Default) {
            parts.add("format: '" + field.type.format.wireName() + "'");
        }
        if (field.type.lengthPrefix != null) {
            parts.add("lengthPrefix: '" + field.type.lengthPrefix.wireName() + "'");
        }
        if (field.type.textEncoding != null && field.type.textEncoding != ScribeTextEncoding.Utf8) {
            parts.add("textEncoding: '" + field.type.textEncoding.wireName() + "'");
        }
        if (field.type.fixedLength != null && field.type.fixedLength.intValue() != 0) {
            parts.add("fixedLength: " + field.type.fixedLength.intValue());
        }
        if (field.type.converterName != null) {
            parts.add("converterName: '" + field.type.converterName + "'");
        }
        if (field.bitWidth != null) {
            if (field.bitOffset != null && field.bitOffset.intValue() != 0) {
                parts.add("bitOffset: " + field.bitOffset.intValue());
            }
            parts.add("bitWidth: " + field.bitWidth.intValue());
        }
        if (field.countFrom != null) {
            parts.add("countFrom: '" + field.countFrom + "'");
        }
        if (field.when != null) {
            parts.add("when: '" + field.when.replace("\\", "\\\\").replace("'", "\\'") + "'");
        }
        if (field.optional) {
            parts.add("optional: true");
        }
        if (field.padAfter != 0) {
            parts.add("padAfter: " + field.padAfter);
        }
        return parts;
    }

    /** StreamScribe {@code defineModel} definitions mirroring the wire layout
     *  (mirrors {@code ScribeSchema.ToTypeScriptModel}). */
    public static String toTypeScriptModel(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToTypeScriptModel \u2014 StreamScribe defineModel definitions mirroring the wire layout. DO NOT EDIT.\n");
        out.append("import { defineModel } from '@mar3ksoftware/streamscribe';\n\n");
        for (int idx = ordered.size() - 1; idx >= 0; idx--) {
            LayoutTarget entry = ordered.get(idx);
            if (!entry.isModel()) {
                List<String> cases = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    cases.add(e.getKey().intValue() + ": " + shortName(e.getValue().name));
                }
                out.append("export const ").append(shortName(entry.union.name)).append(" = {\n")
                        .append("  name: '").append(shortName(entry.union.name)).append("',\n")
                        .append("  cases: { ").append(String.join(", ", cases)).append(" },\n")
                        .append("};\n\n");
            } else {
                out.append("export const ").append(shortName(entry.model.name)).append(" = defineModel({\n")
                        .append("  name: '").append(shortName(entry.model.name)).append("',\n")
                        .append("  fields: [\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    out.append("    { ").append(String.join(", ", tsModelFieldParts(field))).append(" },\n");
                }
                out.append("  ],\n});\n\n");
            }
        }
        return out.toString();
    }

    private static String pyModelAnnotation(TypeOptions t) {
        switch (t.kind) {
            case Str:
                return "str";
            case Bytes:
                return "bytes";
            case Array:
                return "list[" + pyModelAnnotation(t.element) + "]";
            case Model:
                return shortName(t.modelDef.name);
            case Union:
                return shortName(t.unionDef.name);
            case Enum:
                return t.enumDef.name == null || t.enumDef.name.isEmpty()
                        ? "int" : shortName(t.enumDef.name);
            case Custom:
                return "object";
            case Scalar:
                switch (t.scalar) {
                    case Char:
                        return "str";
                    case Bool:
                        return "bool";
                    case Guid:
                        return "UUID";
                    case Decimal:
                        return "Decimal";
                    case DateTime:
                    case DateTimeOffset:
                        return "datetime";
                    case Float16:
                    case Float32:
                    case Float64:
                        return "float";
                    default:
                        return "int";
                }
            default:
                return "object";
        }
    }

    private static boolean pyDefaultWire(TypeOptions t) {
        if (t.kind == TypeKind.Str || t.kind == TypeKind.Bytes) {
            return true;
        }
        if (t.kind != TypeKind.Scalar) {
            return false;
        }
        switch (t.scalar) {
            case Bool:
            case Int32:
            case Float64:
            case Decimal:
            case Guid:
            case DateTime:
                return true;
            default:
                return false;
        }
    }

    private static String pyTypeName(TypeOptions t) {
        switch (t.kind) {
            case Scalar:
                return t.scalar.wireName();
            case Str:
                return "string";
            case Bytes:
                return "bytes";
            default:
                return null;
        }
    }

    private static List<String> pyModelFieldOptions(FieldDef field) {
        List<String> options = new ArrayList<String>();
        options.add("order = " + field.order);
        switch (field.type.kind) {
            case Array: {
                TypeOptions element = field.type.element;
                boolean complex = element.kind == TypeKind.Model || element.kind == TypeKind.Union
                        || element.kind == TypeKind.Enum || element.kind == TypeKind.Array;
                if (!complex && !pyDefaultWire(element)) {
                    String ov = pyTypeName(element);
                    if (ov != null) {
                        options.add("element_metadata = {\"type\": \"" + ov + "\"}");
                    }
                }
                if (field.type.collection == CollectionKind.List) {
                    options.add("collection = \"list\"");
                }
                break;
            }
            case Union:
                options.add("type = \"union\"");
                options.add("union = " + shortName(field.type.unionDef.name));
                break;
            case Custom:
                options.add("type = \"custom\"");
                break;
            case Model:
            case Enum:
                break;
            default:
                if (!pyDefaultWire(field.type)) {
                    String ov = pyTypeName(field.type);
                    if (ov != null) {
                        options.add("type = \"" + ov + "\"");
                    }
                }
                break;
        }
        if (field.type.endian == Endian.Big) {
            options.add("endian = \"big\"");
        }
        if (field.type.format != IntFormat.Default) {
            options.add("format = \"" + field.type.format.wireName() + "\"");
        }
        if (field.type.lengthPrefix != null) {
            options.add("length_prefix = \"" + field.type.lengthPrefix.wireName() + "\"");
        }
        if (field.type.textEncoding != null && field.type.textEncoding != ScribeTextEncoding.Utf8) {
            options.add("text_encoding = \"" + field.type.textEncoding.wireName() + "\"");
        }
        if (field.type.fixedLength != null && field.type.fixedLength.intValue() != 0) {
            options.add("fixed_length = " + field.type.fixedLength.intValue());
        }
        if (field.bitWidth != null) {
            if (field.bitOffset != null && field.bitOffset.intValue() != 0) {
                options.add("bit_offset = " + field.bitOffset.intValue());
            }
            options.add("bit_width = " + field.bitWidth.intValue());
        }
        if (field.countFrom != null) {
            options.add("count_from = \"" + field.countFrom + "\"");
        }
        if (field.when != null) {
            options.add("when = \"" + field.when.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        }
        if (field.optional) {
            options.add("optional = True");
        }
        if (field.padAfter != 0) {
            options.add("pad_after = " + field.padAfter);
        }
        if (field.type.converterName != null) {
            options.add("converter_name = \"" + field.type.converterName + "\"");
        }
        return options;
    }

    /** Python {@code @scribe_model} dataclasses mirroring the wire layout
     *  (mirrors {@code ScribeSchema.ToPythonModel}). */
    public static String toPythonModel(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        List<TypeOptions> allTypes = new ArrayList<TypeOptions>();
        for (LayoutTarget entry : ordered) {
            if (entry.isModel()) {
                for (FieldDef f : ScribeModel.sortFields(entry.model.fields)) {
                    allTypes.add(f.type);
                    if (f.type.kind == TypeKind.Array) {
                        allTypes.add(f.type.element);
                    }
                }
            }
        }
        boolean needsOptional = false;
        boolean needsUnion = false;
        for (LayoutTarget e : ordered) {
            if (e.isModel()) {
                for (FieldDef f : ScribeModel.sortFields(e.model.fields)) {
                    if (isOptionalField(f)) {
                        needsOptional = true;
                    }
                }
            } else {
                needsUnion = true;
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("# Generated by ScribeSchema.ToPythonModel \u2014 StreamScribe @scribe_model dataclasses mirroring the wire layout. DO NOT EDIT.\n");
        out.append("from __future__ import annotations\n");
        out.append("from dataclasses import dataclass\n");
        if (hasType(allTypes, new Predicate<TypeOptions>() {
            @Override
            public boolean test(TypeOptions t) {
                return t.kind == TypeKind.Scalar && t.scalar == ScalarType.Decimal;
            }
        })) {
            out.append("from decimal import Decimal\n");
        }
        if (hasType(allTypes, new Predicate<TypeOptions>() {
            @Override
            public boolean test(TypeOptions t) {
                return t.kind == TypeKind.Scalar
                        && (t.scalar == ScalarType.DateTime || t.scalar == ScalarType.DateTimeOffset);
            }
        })) {
            out.append("from datetime import datetime\n");
        }
        if (!enums.isEmpty()) {
            out.append("from enum import IntEnum\n");
        }
        if (needsOptional) {
            out.append("from typing import Optional\n");
        }
        if (hasType(allTypes, new Predicate<TypeOptions>() {
            @Override
            public boolean test(TypeOptions t) {
                return t.kind == TypeKind.Scalar && t.scalar == ScalarType.Guid;
            }
        })) {
            out.append("from uuid import UUID\n");
        }
        out.append("from streamscribe import ")
                .append(needsUnion ? "define_union, scribe_field, scribe_model" : "scribe_field, scribe_model")
                .append("\n\n");
        for (EnumDef def : enums) {
            out.append("class ").append(shortName(def.name)).append("(IntEnum):\n");
            List<Map.Entry<String, BigInteger>> pairs = enumPairs(def);
            if (pairs.isEmpty()) {
                out.append("    pass\n");
            }
            for (Map.Entry<String, BigInteger> p : pairs) {
                out.append("    ").append(p.getKey()).append(" = ").append(p.getValue().toString()).append("\n");
            }
            out.append('\n');
        }
        for (int idx = ordered.size() - 1; idx >= 0; idx--) {
            LayoutTarget entry = ordered.get(idx);
            if (!entry.isModel()) {
                List<String> cases = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    cases.add(e.getKey().intValue() + ": " + shortName(e.getValue().name));
                }
                out.append(shortName(entry.union.name)).append(" = define_union(\"")
                        .append(shortName(entry.union.name)).append("\", {")
                        .append(String.join(", ", cases)).append("})\n\n");
            } else {
                out.append("@scribe_model\n@dataclass\n");
                out.append("class ").append(shortName(entry.model.name)).append(":\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    String ft = pyModelAnnotation(field.type);
                    if (isOptionalField(field)) {
                        ft = "Optional[" + ft + "]";
                    }
                    out.append("    ").append(field.name).append(": ").append(ft)
                            .append(" = scribe_field(")
                            .append(String.join(", ", pyModelFieldOptions(field))).append(")\n");
                }
                out.append('\n');
            }
        }
        return out.toString();
    }

    private static boolean hasType(List<TypeOptions> types, Predicate<TypeOptions> pred) {
        for (TypeOptions t : types) {
            if (pred.test(t)) {
                return true;
            }
        }
        return false;
    }

    private static String goModelTag(FieldDef field) {
        List<String> tokens = new ArrayList<String>();
        tokens.add(Integer.toString(field.order));
        if (field.bitWidth != null && field.bitWidth.intValue() != 0) {
            if (field.bitOffset != null && field.bitOffset.intValue() != 0) {
                tokens.add("bitoffset=" + field.bitOffset.intValue());
            }
            tokens.add("bitwidth=" + field.bitWidth.intValue());
        }
        if (field.when != null) {
            tokens.add("when=" + field.when);
        }
        if (field.countFrom != null) {
            tokens.add("countfrom=" + field.countFrom);
        }
        if (field.optional) {
            tokens.add("optional");
        }
        if (field.padAfter != 0) {
            tokens.add("pad=" + field.padAfter);
        }
        if (field.type.fixedLength != null && field.type.fixedLength.intValue() != 0) {
            tokens.add("fixed=" + field.type.fixedLength.intValue());
        }
        if (field.type.format != IntFormat.Default) {
            tokens.add("format=" + field.type.format.wireName());
        }
        if (field.type.lengthPrefix != null) {
            tokens.add("prefix=" + field.type.lengthPrefix.wireName());
        }
        if (field.type.textEncoding != null && field.type.textEncoding != ScribeTextEncoding.Utf8) {
            tokens.add("encoding=" + field.type.textEncoding.wireName());
        }
        if (field.type.endian == Endian.Big) {
            tokens.add("endian=big");
        }
        if (field.type.converterName != null) {
            tokens.add("converter=" + field.type.converterName);
        }
        if (field.type.kind == TypeKind.Union) {
            tokens.add("union=" + shortName(field.type.unionDef.name));
        }
        if (field.type.kind == TypeKind.Array && field.type.collection == CollectionKind.List) {
            tokens.add("collection=list");
        }
        if (field.type.kind == TypeKind.Scalar && field.type.scalar == ScalarType.Char) {
            tokens.add("kind=char");
        }
        return String.join(",", tokens);
    }

    /** Go structs with {@code scribe} tags mirroring the wire layout
     *  (mirrors {@code ScribeSchema.ToGoModel}). */
    public static String toGoModel(LayoutTarget target) {
        List<LayoutTarget> ordered = collectOrdered(target);
        List<EnumDef> enums = collectEnums(ordered);
        StringBuilder out = new StringBuilder();
        out.append("// Code generated by ScribeSchema.ToGoModel \u2014 StreamScribe structs with scribe tags mirroring the wire layout. DO NOT EDIT.\n");
        out.append("package schema\n\n");
        for (LayoutTarget entry : ordered) {
            if (!entry.isModel()) {
                List<String> names = new ArrayList<String>();
                for (Map.Entry<Integer, ModelDef> e : sortedCases(entry.union)) {
                    names.add(shortName(e.getValue().name));
                }
                out.append("// ").append(shortName(entry.union.name)).append(" is a union of: ")
                        .append(String.join(", ", names))
                        .append(". On the wire it is discriminated by tag; there is no single Go struct (register the case structs with the streamscribe package's union registry).\n\n");
            } else {
                out.append("type ").append(shortName(entry.model.name)).append(" struct {\n");
                for (FieldDef field : ScribeModel.sortFields(entry.model.fields)) {
                    String ft = langType(Lang.Go, field.type);
                    if (isOptionalField(field)) {
                        ft = "*" + ft;
                    }
                    out.append("\t").append(field.name).append(' ').append(ft)
                            .append(" `scribe:\"").append(goModelTag(field)).append("\"`\n");
                }
                out.append("}\n\n");
            }
        }
        for (EnumDef def : enums) {
            String en = shortName(def.name);
            out.append("type ").append(en).append(' ')
                    .append(langPrimitive(Lang.Go, def.underlying, null)).append("\n");
            out.append("const (\n");
            for (Map.Entry<String, BigInteger> p : enumPairs(def)) {
                out.append("\t").append(en).append(p.getKey()).append(' ').append(en)
                        .append(" = ").append(p.getValue().toString()).append("\n");
            }
            out.append(")\n\n");
        }
        return out.toString();
    }
}
