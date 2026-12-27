package software.mar3ksoftware.streamscribe;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Schema IDL parser (mirrors .NET {@code ScribeIdl.Parse}): a small text grammar —
 *  <pre>
 *  enum Name : underlying { A = 1, B = 2 }
 *  model Name { order: type name (options); ... }
 *  union Name { tag: CaseModel; ... }
 *  </pre>
 *  Semicolons are optional and {@code #} starts a line comment. Field types are
 *  the scalar names ({@code bool}, {@code byte}, …, {@code float}, {@code double},
 *  {@code half}, {@code char}, {@code string}, {@code bytes}, {@code guid},
 *  {@code datetime}, {@code timespan}, {@code datetimeoffset}, {@code decimal};
 *  int32-style aliases accepted), a declared enum/model/union name, {@code T[]}
 *  for arrays or {@code list<T>} for lists ({@code bytes} may not be a collection
 *  element). Options mirror {@link FieldDef}: {@code format}, {@code endian},
 *  {@code prefix}, {@code encoding}, {@code fixedLength}, {@code countFrom},
 *  {@code when} (quoted), {@code optional}, {@code padAfter}, {@code bitOffset},
 *  {@code bitWidth}. All failures are format errors carrying the line number.
 *
 *  <p>Model/union cross-references are resolved by iterating generations until
 *  the object graph is stable (bounded iteration), covering forward references
 *  and ordinary recursive models.</p> */
public final class ScribeIdl {
    private ScribeIdl() {
    }

    /** A parsed IDL document: model, enum and union definitions in source order
     *  per kind. */
    public static final class Document {
        /** Model definitions. */
        public final List<ModelDef> models;
        /** Enum definitions (each carries its declared name). */
        public final List<EnumDef> enums;
        /** Union definitions whose cases reference the parsed models by tag. */
        public final List<UnionDef> unions;

        Document(List<ModelDef> models, List<EnumDef> enums, List<UnionDef> unions) {
            this.models = models;
            this.enums = enums;
            this.unions = unions;
        }
    }

    private static ScribeFormatException idlFail(int line, String message) {
        return new ScribeFormatException("IDL line " + line + ": " + message);
    }

    private enum TokKind { Ident, Number, Str, Punct, Eof }

    private static final class Token {
        final TokKind kind;
        final String text;
        final int line;

        Token(TokKind kind, String text, int line) {
            this.kind = kind;
            this.text = text;
            this.line = line;
        }
    }

    private static List<Token> tokenizeIdl(String text) {
        char[] chars = text.toCharArray();
        List<Token> tokens = new ArrayList<Token>();
        int i = 0;
        int line = 1;
        while (i < chars.length) {
            char ch = chars[i];
            if (ch == '\n') {
                line++;
                i++;
                continue;
            }
            if (ch == ' ' || ch == '\t' || ch == '\r') {
                i++;
                continue;
            }
            if (ch == '#') {
                while (i < chars.length && chars[i] != '\n') {
                    i++;
                }
                continue;
            }
            if (ch == '"') {
                int startLine = line;
                i++;
                StringBuilder value = new StringBuilder();
                boolean closed = false;
                while (i < chars.length) {
                    char c = chars[i];
                    if (c == '"') {
                        closed = true;
                        i++;
                        break;
                    }
                    if (c == '\n') {
                        line++;
                    }
                    if (c == '\\' && i + 1 < chars.length) {
                        char next = chars[i + 1];
                        value.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
                        i += 2;
                        continue;
                    }
                    value.append(c);
                    i++;
                }
                if (!closed) {
                    throw idlFail(startLine, "unterminated string literal.");
                }
                tokens.add(new Token(TokKind.Str, value.toString(), startLine));
                continue;
            }
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || ch == '_') {
                int start = i;
                while (i < chars.length) {
                    char c = chars[i];
                    if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                            || (c >= '0' && c <= '9') || c == '_') {
                        i++;
                    } else {
                        break;
                    }
                }
                tokens.add(new Token(TokKind.Ident, new String(chars, start, i - start), line));
                continue;
            }
            if (ch >= '0' && ch <= '9') {
                int start = i;
                while (i < chars.length && chars[i] >= '0' && chars[i] <= '9') {
                    i++;
                }
                tokens.add(new Token(TokKind.Number, new String(chars, start, i - start), line));
                continue;
            }
            tokens.add(new Token(TokKind.Punct, String.valueOf(ch), line));
            i++;
        }
        tokens.add(new Token(TokKind.Eof, "", line));
        return tokens;
    }

    private static final class RawField {
        int order;
        String typeText;
        boolean isList;
        boolean isArray;
        String name;
        final List<String[]> options = new ArrayList<String[]>();
        int line;
    }

    private static final class RawModel {
        String name;
        final List<RawField> fields = new ArrayList<RawField>();
        int line;
    }

    private static final class RawEnumMember {
        final String name;
        final BigInteger value;
        final int line;

        RawEnumMember(String name, BigInteger value, int line) {
            this.name = name;
            this.value = value;
            this.line = line;
        }
    }

    private static final class RawEnum {
        String name;
        String underlying;
        final List<RawEnumMember> members = new ArrayList<RawEnumMember>();
        int line;
    }

    private static final class RawUnionCase {
        final int tag;
        final String typeName;
        final int line;

        RawUnionCase(int tag, String typeName, int line) {
            this.tag = tag;
            this.typeName = typeName;
            this.line = line;
        }
    }

    private static final class RawUnion {
        String name;
        final List<RawUnionCase> cases = new ArrayList<RawUnionCase>();
        int line;
    }

    private static final class Parser {
        final List<Token> tokens;
        int pos;

        Parser(List<Token> tokens) {
            this.tokens = tokens;
        }

        Token peek() {
            return this.tokens.get(this.pos);
        }

        Token next() {
            return this.tokens.get(this.pos++);
        }

        ScribeFormatException fail(Token token, String message) {
            return idlFail(token.line, message);
        }

        static String foundDesc(Token token) {
            return token.kind == TokKind.Eof ? "end of input" : "'" + token.text + "'";
        }

        Token expectPunct(String p) {
            Token token = next();
            if (token.kind != TokKind.Punct || !token.text.equals(p)) {
                throw fail(token, "expected '" + p + "' but found " + foundDesc(token) + ".");
            }
            return token;
        }

        Token expectIdent(String what) {
            Token token = next();
            if (token.kind != TokKind.Ident) {
                throw fail(token, "expected " + what + " but found " + foundDesc(token) + ".");
            }
            return token;
        }

        Token expectNumber(String what) {
            Token token = next();
            if (token.kind != TokKind.Number) {
                throw fail(token, "expected " + what + " but found " + foundDesc(token) + ".");
            }
            return token;
        }

        void skipSep() {
            while (peek().kind == TokKind.Punct
                    && (peek().text.equals(";") || peek().text.equals(","))) {
                this.pos++;
            }
        }

        boolean atPunct(String p) {
            return peek().kind == TokKind.Punct && peek().text.equals(p);
        }
    }

    private static ScalarType idlScalarType(String name) {
        switch (name) {
            case "bool": return ScalarType.Bool;
            case "byte": return ScalarType.Byte;
            case "sbyte": return ScalarType.SByte;
            case "short":
            case "int16": return ScalarType.Int16;
            case "ushort":
            case "uint16": return ScalarType.UInt16;
            case "int":
            case "int32": return ScalarType.Int32;
            case "uint":
            case "uint32": return ScalarType.UInt32;
            case "long":
            case "int64": return ScalarType.Int64;
            case "ulong":
            case "uint64": return ScalarType.UInt64;
            case "float": return ScalarType.Float32;
            case "double": return ScalarType.Float64;
            case "half": return ScalarType.Float16;
            case "char": return ScalarType.Char;
            case "guid": return ScalarType.Guid;
            case "datetime": return ScalarType.DateTime;
            case "timespan": return ScalarType.TimeSpan;
            case "datetimeoffset": return ScalarType.DateTimeOffset;
            case "decimal": return ScalarType.Decimal;
            default: return null;
        }
    }

    private static boolean isIdlIntegral(String name) {
        switch (name) {
            case "byte":
            case "sbyte":
            case "short":
            case "int16":
            case "ushort":
            case "uint16":
            case "int":
            case "int32":
            case "uint":
            case "uint32":
            case "long":
            case "int64":
            case "ulong":
            case "uint64":
                return true;
            default:
                return false;
        }
    }

    private static int parseIntOrZero(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Parses IDL text into model/enum/union definitions.
     *
     * @param text the IDL text to parse
     * @return the parsed IDL document
     */
    public static Document parseIdl(String text) {
        List<Token> tokens = tokenizeIdl(text);
        Parser p = new Parser(tokens);
        List<RawModel> rawModels = new ArrayList<RawModel>();
        List<RawEnum> rawEnums = new ArrayList<RawEnum>();
        List<RawUnion> rawUnions = new ArrayList<RawUnion>();

        while (p.peek().kind != TokKind.Eof) {
            Token keyword = p.expectIdent("a declaration ('enum', 'model' or 'union')");
            switch (keyword.text) {
                case "enum": {
                    Token nameTok = p.expectIdent("an enum name");
                    p.expectPunct(":");
                    Token underlyingTok = p.expectIdent("an enum underlying type");
                    p.expectPunct("{");
                    RawEnum raw = new RawEnum();
                    raw.name = nameTok.text;
                    raw.underlying = underlyingTok.text;
                    raw.line = keyword.line;
                    while (!p.atPunct("}")) {
                        if (p.peek().kind == TokKind.Eof) {
                            throw p.fail(p.peek(), "enum '" + nameTok.text + "' is missing its closing '}'.");
                        }
                        Token memberTok = p.expectIdent("an enum member name");
                        p.expectPunct("=");
                        boolean negative = p.atPunct("-");
                        if (negative) {
                            p.pos++;
                        }
                        Token valueTok = p.expectNumber("an enum member value");
                        BigInteger v;
                        try {
                            v = new BigInteger(valueTok.text);
                        } catch (NumberFormatException e) {
                            v = BigInteger.ZERO;
                        }
                        if (negative) {
                            v = v.negate();
                        }
                        raw.members.add(new RawEnumMember(memberTok.text, v, memberTok.line));
                        p.skipSep();
                    }
                    p.expectPunct("}");
                    rawEnums.add(raw);
                    break;
                }
                case "model": {
                    Token nameTok = p.expectIdent("a model name");
                    p.expectPunct("{");
                    RawModel raw = new RawModel();
                    raw.name = nameTok.text;
                    raw.line = keyword.line;
                    while (!p.atPunct("}")) {
                        if (p.peek().kind == TokKind.Eof) {
                            throw p.fail(p.peek(), "model '" + nameTok.text + "' is missing its closing '}'.");
                        }
                        Token orderTok = p.expectNumber("a field order");
                        p.expectPunct(":");
                        Token typeTok = p.expectIdent("a field type");
                        String typeText = typeTok.text;
                        boolean isList = false;
                        boolean isArray = false;
                        if (typeText.equals("list") && p.atPunct("<")) {
                            p.pos++;
                            Token inner = p.expectIdent("a list element type");
                            typeText = inner.text;
                            p.expectPunct(">");
                            isList = true;
                        }
                        if (p.atPunct("[")) {
                            p.pos++;
                            p.expectPunct("]");
                            isArray = true;
                        }
                        Token fieldNameTok = p.expectIdent("a field name");
                        RawField field = new RawField();
                        field.order = parseIntOrZero(orderTok.text);
                        field.typeText = typeText;
                        field.isList = isList;
                        field.isArray = isArray;
                        field.name = fieldNameTok.text;
                        field.line = orderTok.line;
                        if (p.atPunct("(")) {
                            p.pos++;
                            while (true) {
                                Token optTok = p.expectIdent("an option name");
                                if (p.atPunct("=")) {
                                    p.pos++;
                                    Token valueTok = p.next();
                                    if (valueTok.kind != TokKind.Ident
                                            && valueTok.kind != TokKind.Str
                                            && valueTok.kind != TokKind.Number) {
                                        throw p.fail(valueTok, "expected a value for option '" + optTok.text + "'.");
                                    }
                                    field.options.add(new String[] { optTok.text, valueTok.text });
                                } else {
                                    field.options.add(new String[] { optTok.text, "true" });
                                }
                                if (p.atPunct(",")) {
                                    p.pos++;
                                    continue;
                                }
                                break;
                            }
                            p.expectPunct(")");
                        }
                        raw.fields.add(field);
                        p.skipSep();
                    }
                    p.expectPunct("}");
                    rawModels.add(raw);
                    break;
                }
                case "union": {
                    Token nameTok = p.expectIdent("a union name");
                    p.expectPunct("{");
                    RawUnion raw = new RawUnion();
                    raw.name = nameTok.text;
                    raw.line = keyword.line;
                    while (!p.atPunct("}")) {
                        if (p.peek().kind == TokKind.Eof) {
                            throw p.fail(p.peek(), "union '" + nameTok.text + "' is missing its closing '}'.");
                        }
                        Token tagTok = p.expectNumber("a union tag");
                        p.expectPunct(":");
                        Token caseTok = p.expectIdent("a union case model name");
                        raw.cases.add(new RawUnionCase(parseIntOrZero(tagTok.text), caseTok.text, tagTok.line));
                        p.skipSep();
                    }
                    p.expectPunct("}");
                    rawUnions.add(raw);
                    break;
                }
                default:
                    throw p.fail(keyword, "expected 'enum', 'model' or 'union' but found '" + keyword.text + "'.");
            }
        }

        // ---- validation ---------------------------------------------------------
        Set<String> declared = new HashSet<String>();
        for (RawEnum e : rawEnums) {
            declare(e.name, e.line, declared);
        }
        for (RawModel m : rawModels) {
            declare(m.name, m.line, declared);
        }
        for (RawUnion u : rawUnions) {
            declare(u.name, u.line, declared);
        }

        // ---- enums --------------------------------------------------------------
        List<EnumDef> enums = new ArrayList<EnumDef>();
        Map<String, EnumDef> enumByName = new HashMap<String, EnumDef>();
        for (RawEnum raw : rawEnums) {
            if (!isIdlIntegral(raw.underlying)) {
                throw idlFail(raw.line, "enum '" + raw.name + "' underlying type '" + raw.underlying
                        + "' is not an integral type.");
            }
            EnumDef def = new EnumDef(raw.name, idlScalarType(raw.underlying));
            Map<BigInteger, String> seenValues = new HashMap<BigInteger, String>();
            for (RawEnumMember member : raw.members) {
                if (def.values.containsKey(member.name)) {
                    throw idlFail(member.line, "duplicate member '" + member.name + "' in enum '" + raw.name + "'.");
                }
                String other = seenValues.get(member.value);
                if (other != null) {
                    throw idlFail(member.line, "duplicate value " + member.value + " in enum '"
                            + raw.name + "' ('" + other + "' and '" + member.name + "').");
                }
                def.values.put(member.name, member.value);
                seenValues.put(member.value, member.name);
            }
            enums.add(def);
            enumByName.put(raw.name, def);
        }

        // ---- union shape validation (cases + single-owner rule) -----------------
        Set<String> modelNames = new HashSet<String>();
        for (RawModel m : rawModels) {
            modelNames.add(m.name);
        }
        Map<String, String> caseOwner = new HashMap<String, String>();
        for (RawUnion raw : rawUnions) {
            Set<Integer> tags = new HashSet<Integer>();
            for (RawUnionCase c : raw.cases) {
                if (!modelNames.contains(c.typeName)) {
                    throw idlFail(c.line, "union '" + raw.name + "' case '" + c.typeName
                            + "' is not a declared model.");
                }
                if (!tags.add(Integer.valueOf(c.tag))) {
                    throw idlFail(c.line, "duplicate tag " + c.tag + " in union '" + raw.name + "'.");
                }
                String owner = caseOwner.get(c.typeName);
                if (owner != null && !owner.equals(raw.name)) {
                    throw idlFail(c.line, "model '" + c.typeName + "' is a case of both '"
                            + owner + "' and '" + raw.name + "'.");
                }
                caseOwner.put(c.typeName, raw.name);
            }
        }

        // ---- per-model field validation (names, orders) -------------------------
        for (RawModel raw : rawModels) {
            Set<String> names = new HashSet<String>();
            Map<Integer, List<RawField>> groups = new HashMap<Integer, List<RawField>>();
            for (RawField field : raw.fields) {
                if (!names.add(field.name)) {
                    throw idlFail(field.line, "duplicate field name '" + field.name
                            + "' in model '" + raw.name + "'.");
                }
                List<RawField> group = groups.get(Integer.valueOf(field.order));
                if (group == null) {
                    group = new ArrayList<RawField>();
                    groups.put(Integer.valueOf(field.order), group);
                }
                group.add(field);
            }
            for (Map.Entry<Integer, List<RawField>> e : groups.entrySet()) {
                List<RawField> group = e.getValue();
                if (group.size() > 1 && !allBitWidth(group)) {
                    throw idlFail(group.get(1).line, "duplicate order " + e.getKey().intValue()
                            + " in model '" + raw.name + "' (only bit fields may share an order).");
                }
            }
        }

        // ---- build with iterative generations ------------------------------------
        Set<String> knownNames = new HashSet<String>(declared);
        Map<String, ModelDef> modelGen = new HashMap<String, ModelDef>();
        for (RawModel m : rawModels) {
            modelGen.put(m.name, new ModelDef(m.name, new ArrayList<FieldDef>()));
        }
        Map<String, UnionDef> unionGen = new HashMap<String, UnionDef>();
        for (RawUnion u : rawUnions) {
            unionGen.put(u.name, new UnionDef(u.name));
        }

        IdlBuilder builder = new IdlBuilder(enumByName, knownNames);

        // Iterate generations until the object graph is stable (cap 130 passes —
        // far beyond the codec depth cap of 64 for cyclic schemas).
        for (int pass = 0; pass < 130; pass++) {
            Map<String, ModelDef> newModels = new HashMap<String, ModelDef>();
            for (RawModel raw : rawModels) {
                List<FieldDef> fields = builder.buildFields(raw, modelGen, unionGen);
                newModels.put(raw.name, new ModelDef(raw.name, fields));
            }
            Map<String, UnionDef> newUnions = new HashMap<String, UnionDef>();
            for (RawUnion raw : rawUnions) {
                UnionDef union = new UnionDef(raw.name);
                for (RawUnionCase c : raw.cases) {
                    union.addCase(c.tag, newModels.get(c.typeName));
                }
                newUnions.put(raw.name, union);
            }
            boolean stable = true;
            for (ModelDef m : newModels.values()) {
                for (FieldDef f : m.fields) {
                    if (!fieldStable(f, newModels, newUnions)) {
                        stable = false;
                        break;
                    }
                }
                if (!stable) {
                    break;
                }
            }
            modelGen = newModels;
            unionGen = newUnions;
            if (stable) {
                break;
            }
        }

        List<ModelDef> models = new ArrayList<ModelDef>();
        for (RawModel m : rawModels) {
            models.add(modelGen.get(m.name));
        }
        List<UnionDef> unions = new ArrayList<UnionDef>();
        for (RawUnion u : rawUnions) {
            unions.add(unionGen.get(u.name));
        }
        return new Document(models, enums, unions);
    }

    private static boolean allBitWidth(List<RawField> group) {
        for (RawField f : group) {
            boolean has = false;
            for (String[] opt : f.options) {
                if (opt[0].equals("bitWidth")) {
                    has = true;
                    break;
                }
            }
            if (!has) {
                return false;
            }
        }
        return true;
    }

    private static void declare(String name, int line, Set<String> declared) {
        if (!declared.add(name)) {
            throw idlFail(line, "duplicate declaration '" + name + "'.");
        }
    }

    private static boolean fieldStable(FieldDef f, Map<String, ModelDef> models, Map<String, UnionDef> unions) {
        switch (f.type.kind) {
            case Model:
                return models.get(f.type.modelDef.name) == f.type.modelDef;
            case Union:
                return unions.get(f.type.unionDef.name) == f.type.unionDef;
            case Array:
                if (f.type.element.kind == TypeKind.Model) {
                    return models.get(f.type.element.modelDef.name) == f.type.element.modelDef;
                }
                if (f.type.element.kind == TypeKind.Union) {
                    return unions.get(f.type.element.unionDef.name) == f.type.element.unionDef;
                }
                return true;
            default:
                return true;
        }
    }

    private static final class IdlBuilder {
        private final Map<String, EnumDef> enumByName;
        private final Set<String> knownNames;

        IdlBuilder(Map<String, EnumDef> enumByName, Set<String> knownNames) {
            this.enumByName = enumByName;
            this.knownNames = knownNames;
        }

        TypeOptions resolveElement(String typeText, int line, boolean asElement,
                                   Map<String, ModelDef> models, Map<String, UnionDef> unions) {
            if (typeText.equals("bytes")) {
                if (asElement) {
                    throw idlFail(line, "'bytes' cannot be a collection element type.");
                }
                return TypeOptions.bytes();
            }
            if (typeText.equals("string")) {
                return TypeOptions.string();
            }
            ScalarType scalar = idlScalarType(typeText);
            if (scalar != null) {
                return TypeOptions.scalar(scalar);
            }
            EnumDef enumDef = this.enumByName.get(typeText);
            if (enumDef != null) {
                return TypeOptions.enumDef(enumDef);
            }
            ModelDef modelDef = models.get(typeText);
            if (modelDef != null) {
                return TypeOptions.model(modelDef);
            }
            UnionDef unionDef = unions.get(typeText);
            if (unionDef != null) {
                return TypeOptions.union(unionDef);
            }
            // Declared later in a kind not yet generated, or simply unknown:
            // resolution happens on a later generation; unknown stays unknown.
            throw idlFail(line, "unknown type '" + typeText + "'.");
        }

        long intOption(String value, String optName, int line) {
            String body = value.startsWith("-") ? value.substring(1) : value;
            boolean ok = !body.isEmpty();
            for (int i = 0; ok && i < body.length(); i++) {
                char c = body.charAt(i);
                if (c < '0' || c > '9') {
                    ok = false;
                }
            }
            if (!ok) {
                throw idlFail(line, "option '" + optName + "' expects an integer but found '" + value + "'.");
            }
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw idlFail(line, "option '" + optName + "' expects an integer but found '" + value + "'.");
            }
        }

        List<FieldDef> buildFields(RawModel raw, Map<String, ModelDef> models, Map<String, UnionDef> unions) {
            List<FieldDef> out = new ArrayList<FieldDef>();
            for (RawField field : raw.fields) {
                TypeOptions element = resolveElement(field.typeText, field.line,
                        field.isList || field.isArray, models, unions);
                TypeOptions ty;
                if (field.isArray || field.isList) {
                    ty = TypeOptions.array(element);
                    if (field.isList) {
                        ty.collection = CollectionKind.List;
                    }
                } else {
                    ty = element;
                }
                FieldDef def = new FieldDef(field.name, field.order, ty);
                // endian first (encoding=utf16 depends on it); last occurrence wins
                String endianOpt = null;
                for (String[] opt : field.options) {
                    if (opt[0].equals("endian")) {
                        endianOpt = opt[1];
                    }
                }
                if (endianOpt != null) {
                    if (!endianOpt.equals("little") && !endianOpt.equals("big")) {
                        throw idlFail(field.line, "option 'endian' on member '" + field.name
                                + "' must be 'little' or 'big'.");
                    }
                    def.type.endian = endianOpt.equals("big") ? Endian.Big : Endian.Little;
                }
                for (String[] opt : field.options) {
                    String optName = opt[0];
                    String optValue = opt[1];
                    switch (optName) {
                        case "format": {
                            String key = optValue.toLowerCase();
                            IntFormat fmt;
                            switch (key) {
                                case "default": fmt = IntFormat.Default; break;
                                case "uint24": fmt = IntFormat.UInt24; break;
                                case "int24": fmt = IntFormat.Int24; break;
                                case "uint48": fmt = IntFormat.UInt48; break;
                                case "int48": fmt = IntFormat.Int48; break;
                                case "varuint32": fmt = IntFormat.VarUInt32; break;
                                case "varint32": fmt = IntFormat.VarInt32; break;
                                case "sevenbit":
                                case "sevenbitencodedint":
                                    fmt = IntFormat.SevenBit;
                                    break;
                                default:
                                    throw idlFail(field.line, "unknown format '" + optValue
                                            + "' on member '" + field.name + "'.");
                            }
                            if (fmt != IntFormat.Default) {
                                def.type.format = fmt;
                            }
                            break;
                        }
                        case "endian":
                            // handled above; validated there
                            break;
                        case "prefix": {
                            String key = optValue.toLowerCase();
                            ScribeLengthPrefix pfx;
                            switch (key) {
                                case "varuint32": pfx = ScribeLengthPrefix.VarUInt32; break;
                                case "u8": pfx = ScribeLengthPrefix.U8; break;
                                case "u16": pfx = ScribeLengthPrefix.U16; break;
                                case "u32": pfx = ScribeLengthPrefix.U32; break;
                                case "none": pfx = ScribeLengthPrefix.None; break;
                                default:
                                    throw idlFail(field.line, "unknown prefix '" + optValue
                                            + "' on member '" + field.name + "'.");
                            }
                            def.type.lengthPrefix = pfx;
                            break;
                        }
                        case "encoding": {
                            String key = optValue.toLowerCase().replace("-", "");
                            ScribeTextEncoding enc;
                            switch (key) {
                                case "utf8":
                                    enc = ScribeTextEncoding.Utf8;
                                    break;
                                case "ascii":
                                    enc = ScribeTextEncoding.Ascii;
                                    break;
                                case "latin1":
                                    enc = ScribeTextEncoding.Latin1;
                                    break;
                                case "utf16":
                                    enc = def.type.endian == Endian.Big
                                            ? ScribeTextEncoding.Utf16Be : ScribeTextEncoding.Utf16Le;
                                    break;
                                default:
                                    throw idlFail(field.line, "unknown encoding '" + optValue
                                            + "' on member '" + field.name + "'.");
                            }
                            def.type.textEncoding = enc;
                            break;
                        }
                        case "fixedLength": {
                            long v = intOption(optValue, optName, field.line);
                            if (v < 0) {
                                throw idlFail(field.line, "option 'fixedLength' on member '" + field.name
                                        + "' must not be negative.");
                            }
                            def.type.fixedLength = Integer.valueOf((int) v);
                            break;
                        }
                        case "padAfter": {
                            long v = intOption(optValue, optName, field.line);
                            if (v < 0) {
                                throw idlFail(field.line, "option 'padAfter' on member '" + field.name
                                        + "' must not be negative.");
                            }
                            def.padAfter = (int) v;
                            break;
                        }
                        case "bitOffset": {
                            long v = intOption(optValue, optName, field.line);
                            def.bitOffset = Integer.valueOf((int) v);
                            break;
                        }
                        case "bitWidth": {
                            long v = intOption(optValue, optName, field.line);
                            def.bitWidth = Integer.valueOf((int) v);
                            break;
                        }
                        case "countFrom":
                            def.countFrom = optValue;
                            break;
                        case "when":
                            def.when = optValue;
                            break;
                        case "optional":
                            if (optValue.equals("true")) {
                                def.optional = true;
                            } else if (optValue.equals("false")) {
                                def.optional = false;
                            } else {
                                throw idlFail(field.line, "option 'optional' on member '" + field.name
                                        + "' must be true or false.");
                            }
                            break;
                        default:
                            throw idlFail(field.line, "unknown option '" + optName
                                    + "' on member '" + field.name + "'.");
                    }
                }
                out.add(def);
            }
            return out;
        }
    }
}
