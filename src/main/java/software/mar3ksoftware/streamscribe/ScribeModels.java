package software.mar3ksoftware.streamscribe;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Language-level model API over annotated POJOs (the
 *  {@code [ScribeSerializable]} analogue for Java).
 *
 *  <p>Classes annotated with {@link ScribeSerializable} and fields
 *  annotated with {@link ScribeField} are registered once (the derived
 *  {@link ModelDef} is validated by {@link ScribeModel#defineModel} and
 *  cached), then converted to and from row maps by this class.
 *  Serialization funnels through the same codec as the schema-row API,
 *  so bytes are identical to the equivalent hand-built
 *  {@code defineModel} schema. Deserialization constructs records via
 *  their canonical constructor; other classes need a parameterless
 *  constructor (any visibility).</p>
 *
 *  <pre>{@code
 *  @ScribeSerializable("Player")
 *  class Player {
 *      @ScribeField(order = 0) int id;
 *      @ScribeField(order = 1) String name;
 *      @ScribeField(order = 2) List<Integer> scores;
 *  }
 *  byte[] bytes = ScribeModels.serialize(player);
 *  Player back = ScribeModels.deserialize(Player.class, bytes);
 *  }</pre> */
public final class ScribeModels {
    private ScribeModels() {
    }

    private static final ConcurrentHashMap<Class<?>, RegisteredModel> CACHE =
            new ConcurrentHashMap<Class<?>, RegisteredModel>();
    private static final ConcurrentHashMap<Class<?>, Map<Integer, Class<?>>> UNION_CASES =
            new ConcurrentHashMap<Class<?>, Map<Integer, Class<?>>>();
    private static final Object BUILD_LOCK = new Object();

    // ------------------------------------------------------------------ API

    /** The validated {@link ModelDef} derived from an annotated class.
     *
     * @param type the annotated model class
     * @return the validated model definition for type
     */
    public static ModelDef modelDefFor(Class<?> type) {
        return registered(type).modelDef;
    }

    /** The {@link UnionDef} derived from an abstract root class carrying
 *
 * @param rootType the annotated union root class
 * @return the validated union definition for rootType
     *  {@link ScribeUnionCase} declarations. */
    public static UnionDef unionDefFor(Class<?> rootType) {
        synchronized (BUILD_LOCK) {
            BuildCtx ctx = new BuildCtx();
            UnionDef def = unionDefForInternal(rootType, ctx);
            for (Map.Entry<Class<?>, RegisteredModel> e : ctx.built.entrySet()) {
                CACHE.put(e.getKey(), e.getValue());
            }
            return def;
        }
    }

    /** Serializes an annotated instance to wire bytes.
     *
     * @param instance the model instance (POJO) to serialize
     * @return the encoded model bytes
     */
    public static byte[] serialize(Object instance) {
        if (instance == null) {
            throw new ScribeFormatException(
                    "ScribeModels.serialize expects a non-null @ScribeSerializable instance.");
        }
        RegisteredModel reg = registered(instance.getClass());
        return ScribeModel.serialize(reg.modelDef, toRow(reg, instance));
    }

    /** Serializes with explicit caps.
     *
     * @param instance the model instance (POJO) to serialize
     * @param options codec options
     * @return the encoded model bytes
     */
    public static byte[] serializeWithOptions(Object instance, ScribeOptions options) {
        if (instance == null) {
            throw new ScribeFormatException(
                    "ScribeModels.serialize expects a non-null @ScribeSerializable instance.");
        }
        RegisteredModel reg = registered(instance.getClass());
        return ScribeModel.serializeWithOptions(reg.modelDef, toRow(reg, instance), options);
    }

    /** Deserializes wire bytes into a new annotated instance.
     *
     * @param type the annotated model class to deserialize as
     * @param bytes the encoded model bytes
     * @return the decoded model instance
     */
    public static <T> T deserialize(Class<T> type, byte[] bytes) {
        if (bytes == null) {
            throw new ScribeFormatException("ScribeModels.deserialize expects non-null bytes.");
        }
        RegisteredModel reg = registered(type);
        Map<String, Object> row = ScribeModel.deserialize(reg.modelDef, bytes);
        return type.cast(fromRow(reg, row));
    }

    /** Deserializes with explicit caps.
     *
     * @param type the annotated model class to deserialize as
     * @param bytes the encoded model bytes
     * @param options codec options
     * @return the decoded model instance
     */
    public static <T> T deserializeWithOptions(Class<T> type, byte[] bytes, ScribeOptions options) {
        if (bytes == null) {
            throw new ScribeFormatException("ScribeModels.deserialize expects non-null bytes.");
        }
        RegisteredModel reg = registered(type);
        Map<String, Object> row = ScribeModel.deserializeWithOptions(reg.modelDef, bytes, options);
        return type.cast(fromRow(reg, row));
    }

    /** Converts an annotated instance to its row map (field order).
     *
     * @param instance the model instance (POJO) to convert
     * @return the model row (member name to value)
     */
    public static Map<String, Object> toRow(Object instance) {
        if (instance == null) {
            throw new ScribeFormatException("ScribeModels.toRow expects a non-null instance.");
        }
        return toRow(registered(instance.getClass()), instance);
    }

    /** Builds an annotated instance from a row map.
     *
     * @param type the annotated model class to construct
     * @param row the model row to convert from
     * @return the constructed model instance
     */
    public static <T> T fromRow(Class<T> type, Map<String, Object> row) {
        if (row == null) {
            throw new ScribeFormatException("ScribeModels.fromRow expects a non-null row.");
        }
        return type.cast(fromRow(registered(type), row));
    }

    // ------------------------------------------------------------ registry

    private static final class RegisteredField {
        Field field;
        FieldDef def;
        Class<?> rawType;
        Type genericType;
        Class<?> elemRaw;
        Type elemGeneric;
        boolean optionalWrapper;
    }

    private static final class RegisteredModel {
        final Class<?> type;
        final ModelDef modelDef;
        final List<RegisteredField> fields;
        final boolean record;
        final Constructor<?> canonicalCtor;
        final RecordComponent[] components;
        final Map<String, RegisteredField> fieldsByName;
        Constructor<?> ctor;
        boolean ctorResolved;

        RegisteredModel(Class<?> type, ModelDef modelDef, List<RegisteredField> fields) {
            this.type = type;
            this.modelDef = modelDef;
            this.fields = fields;
            this.record = type.isRecord();
            Map<String, RegisteredField> byName = new LinkedHashMap<String, RegisteredField>();
            for (RegisteredField rf : fields) {
                byName.put(rf.def.name, rf);
            }
            this.fieldsByName = byName;
            if (this.record) {
                this.components = type.getRecordComponents();
                Class<?>[] paramTypes = new Class<?>[components.length];
                for (int i = 0; i < components.length; i++) {
                    paramTypes[i] = components[i].getType();
                }
                try {
                    this.canonicalCtor = type.getDeclaredConstructor(paramTypes);
                } catch (NoSuchMethodException ex) {
                    throw new ScribeFormatException(type.getName()
                            + ": record has no canonical constructor (" + ex.getMessage() + ").");
                }
                this.canonicalCtor.setAccessible(true);
            } else {
                this.components = null;
                this.canonicalCtor = null;
            }
        }
    }

    private static final class BuildCtx {
        final Map<Class<?>, ModelDef> inProgress = new HashMap<Class<?>, ModelDef>();
        final Map<Class<?>, RegisteredModel> built = new HashMap<Class<?>, RegisteredModel>();
    }

    private static RegisteredModel registered(Class<?> type) {
        RegisteredModel reg = CACHE.get(type);
        if (reg != null) {
            return reg;
        }
        synchronized (BUILD_LOCK) {
            reg = CACHE.get(type);
            if (reg != null) {
                return reg;
            }
            BuildCtx ctx = new BuildCtx();
            reg = buildRegistered(type, ctx);
            for (Map.Entry<Class<?>, RegisteredModel> e : ctx.built.entrySet()) {
                CACHE.put(e.getKey(), e.getValue());
            }
            return reg;
        }
    }

    private static ModelDef modelDefInternal(Class<?> type, BuildCtx ctx) {
        ModelDef placeholder = ctx.inProgress.get(type);
        if (placeholder != null) {
            return placeholder;
        }
        RegisteredModel cached = CACHE.get(type);
        if (cached != null) {
            return cached.modelDef;
        }
        return buildRegistered(type, ctx).modelDef;
    }

    private static RegisteredModel buildRegistered(Class<?> type, BuildCtx ctx) {
        RegisteredModel done = ctx.built.get(type);
        if (done != null) {
            return done;
        }
        ScribeSerializable ann = type.getAnnotation(ScribeSerializable.class);
        if (ann == null) {
            throw new ScribeFormatException(type.getName()
                    + " is not annotated with @ScribeSerializable (ScribeModels needs annotated"
                    + " model classes; use ScribeModel.defineModel for schema rows).");
        }
        String name = ann.value().isEmpty() ? type.getSimpleName() : ann.value();
        ModelDef placeholder = new ModelDef(name, new ArrayList<FieldDef>());
        ctx.inProgress.put(type, placeholder);

        List<RegisteredField> fields = new ArrayList<RegisteredField>();
        Set<String> seen = new HashSet<String>();
        for (Field f : collectFields(type)) {
            if (!seen.add(f.getName())) {
                throw new ScribeFormatException("Duplicate field name '" + f.getName()
                        + "' in model class " + type.getName() + ".");
            }
            if (f.isAnnotationPresent(ScribeIgnore.class)) {
                continue;
            }
            ScribeField sf = f.getAnnotation(ScribeField.class);
            if (sf == null) {
                continue;
            }
            RegisteredField rf = buildRegisteredField(type, f, sf, ctx);
            fields.add(rf);
            placeholder.fields.add(rf.def);
        }
        placeholder.defaultEndian = ann.defaultEndian();
        placeholder.defaultLengthPrefix = ann.defaultLengthPrefix();
        ModelDef validated = ScribeModel.defineModel(placeholder);
        // Recursive references captured the placeholder directly; sync its
        // field list with the validated (sorted) one so nested/codec walks
        // through the placeholder see the same member order.
        placeholder.fields.clear();
        placeholder.fields.addAll(validated.fields);

        fields.sort(new Comparator<RegisteredField>() {
            @Override
            /**
             * Compares registered fields by (order, bitOffset).
             *
             * @param a the first registered field
             * @param b the second registered field
             * @return a negative, zero, or positive value as a orders before, equal to, or after b
             */
            public int compare(RegisteredField a, RegisteredField b) {
                int c = Integer.compare(a.def.order, b.def.order);
                if (c != 0) {
                    return c;
                }
                int ao = a.def.bitOffset == null ? 0 : a.def.bitOffset.intValue();
                int bo = b.def.bitOffset == null ? 0 : b.def.bitOffset.intValue();
                return Integer.compare(ao, bo);
            }
        });
        RegisteredModel reg = new RegisteredModel(type, validated, fields);
        ctx.built.put(type, reg);
        return reg;
    }

    private static List<Field> collectFields(Class<?> type) {
        List<Class<?>> chain = new ArrayList<Class<?>>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            chain.add(c);
        }
        List<Field> out = new ArrayList<Field>();
        for (int i = chain.size() - 1; i >= 0; i--) {
            for (Field f : chain.get(i).getDeclaredFields()) {
                if (f.isSynthetic() || Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                f.setAccessible(true);
                out.add(f);
            }
        }
        return out;
    }

    private static RegisteredField buildRegisteredField(
            Class<?> owner, Field f, ScribeField ann, BuildCtx ctx) {
        String label = owner.getSimpleName() + "." + f.getName();
        Class<?> raw = f.getType();
        Type generic = f.getGenericType();
        boolean optWrapper = raw == Optional.class;
        Class<?> elemRaw = raw;
        Type elemGeneric = generic;
        if (optWrapper) {
            Elem e = elementOf(label, raw, generic);
            elemRaw = e.raw;
            elemGeneric = e.generic;
        }
        TypeOptions base = buildTypeOptions(elemRaw, elemGeneric, annType(ann), ctx, label);
        applyConverter(f, ann, base, label);
        applyScalarOptions(base, ann, label);
        applyCollectionOptions(base, ann, label);

        FieldDef def = new FieldDef(f.getName(), ann.order(), base);
        if (ann.bitWidth() > 0) {
            def.withBits(ann.bitOffset(), ann.bitWidth());
        }
        if (!ann.when().isEmpty()) {
            def.withWhen(ann.when());
        }
        if (!ann.countFrom().isEmpty()) {
            def.withCountFrom(ann.countFrom());
        }
        if (ann.optional() || optWrapper) {
            def.withOptional(true);
        }
        if (ann.padAfter() > 0) {
            def.withPadAfter(ann.padAfter());
        }

        RegisteredField rf = new RegisteredField();
        rf.field = f;
        rf.def = def;
        rf.rawType = raw;
        rf.genericType = generic;
        rf.elemRaw = elemRaw;
        rf.elemGeneric = elemGeneric;
        rf.optionalWrapper = optWrapper;
        return rf;
    }

    private static String annType(ScribeField ann) {
        return ann.type().isEmpty() ? null : ann.type();
    }

    private static void applyConverter(Field f, ScribeField ann, TypeOptions t, String label) {
        ScribeConverterAttribute ca = f.getAnnotation(ScribeConverterAttribute.class);
        if (ca == null) {
            return;
        }
        boolean hasName = !ca.value().isEmpty();
        boolean hasType = ca.type() != Void.class;
        if (hasName == hasType) {
            throw new ScribeFormatException(label
                    + ": @ScribeConverterAttribute needs exactly one of value (registered name)"
                    + " or type (converter class).");
        }
        if (hasName) {
            t.withConverterName(ca.value());
            return;
        }
        try {
            Constructor<?> ctor = ca.type().getDeclaredConstructor();
            ctor.setAccessible(true);
            Object inst = ctor.newInstance();
            if (!(inst instanceof ScribeConverter)) {
                throw new ScribeFormatException(label + ": " + ca.type().getName()
                        + " does not implement ScribeConverter.");
            }
            t.withConverter((ScribeConverter) inst);
        } catch (ReflectiveOperationException ex) {
            throw new ScribeFormatException(label + ": cannot instantiate converter "
                    + ca.type().getName() + " (needs a parameterless constructor): " + ex);
        }
    }

    private static void applyScalarOptions(TypeOptions t, ScribeField ann, String label) {
        if (t.kind == TypeKind.Array && t.element != null) {
            applyScalarOptions(t.element, ann, label);
            return;
        }
        if (!ann.endian().isEmpty()) {
            Endian e = Endian.parse(ann.endian());
            if (e == null) {
                throw new ScribeFormatException(label + ": unknown endian '" + ann.endian() + "'.");
            }
            t.withEndian(e);
        }
        if (ann.format() != IntFormat.Default) {
            t.withFormat(ann.format());
        }
        if (!ann.textEncoding().isEmpty()) {
            ScribeTextEncoding te = ScribeTextEncoding.parse(ann.textEncoding());
            if (te == null) {
                throw new ScribeFormatException(
                        label + ": unknown textEncoding '" + ann.textEncoding() + "'.");
            }
            t.withEncoding(te);
        }
    }

    private static void applyCollectionOptions(TypeOptions t, ScribeField ann, String label) {
        if (!ann.lengthPrefix().isEmpty()) {
            ScribeLengthPrefix lp = ScribeLengthPrefix.parse(ann.lengthPrefix());
            if (lp == null) {
                throw new ScribeFormatException(
                        label + ": unknown lengthPrefix '" + ann.lengthPrefix() + "'.");
            }
            t.withPrefix(lp);
        }
        if (ann.fixedLength() > 0) {
            t.withFixedLength(ann.fixedLength());
        } else if (ann.fixedLength() < 0) {
            throw new ScribeFormatException(label + ": fixedLength must be >= 0.");
        }
    }

    // -------------------------------------------------------- type building

    private static TypeOptions buildTypeOptions(
            Class<?> raw, Type generic, String override, BuildCtx ctx, String label) {
        if (override != null) {
            switch (override) {
                case "enum":
                    return TypeOptions.enumDef(enumDefFor(raw, label));
                case "array": {
                    Elem e = elementOf(label, raw, generic);
                    return TypeOptions.array(buildTypeOptions(e.raw, e.generic, null, ctx, label));
                }
                case "string":
                    return TypeOptions.string();
                case "bytes":
                    return TypeOptions.bytes();
                case "model":
                    return TypeOptions.model(modelDefInternal(raw, ctx));
                case "custom":
                    return TypeOptions.custom(null);
                default: {
                    ScalarType st = ScalarType.parse(override);
                    if (st == null) {
                        throw new ScribeFormatException(
                                label + ": unknown @ScribeField type override '" + override + "'.");
                    }
                    return TypeOptions.scalar(st);
                }
            }
        }
        if (raw.isEnum()) {
            return TypeOptions.enumDef(enumDefFor(raw, label));
        }
        if (!unionCasesOf(raw).isEmpty()) {
            return TypeOptions.union(unionDefForInternal(raw, ctx));
        }
        if (raw.isAnnotationPresent(ScribeSerializable.class)) {
            return TypeOptions.model(modelDefInternal(raw, ctx));
        }
        if (raw == String.class) {
            return TypeOptions.string();
        }
        if (raw == byte[].class) {
            return TypeOptions.bytes();
        }
        if (raw == BigDecimal.class || raw == ScribeDecimal.class) {
            return TypeOptions.scalar(ScalarType.Decimal);
        }
        if (raw == ScribeGuid.class) {
            return TypeOptions.scalar(ScalarType.Guid);
        }
        if (raw == Float16.class) {
            return TypeOptions.scalar(ScalarType.Float16);
        }
        if (raw == ScribeDateTimeOffset.class) {
            return TypeOptions.scalar(ScalarType.DateTimeOffset);
        }
        if (raw == boolean.class || raw == Boolean.class) {
            return TypeOptions.scalar(ScalarType.Bool);
        }
        if (raw == byte.class || raw == Byte.class) {
            return TypeOptions.scalar(ScalarType.SByte);
        }
        if (raw == short.class || raw == Short.class) {
            return TypeOptions.scalar(ScalarType.Int16);
        }
        if (raw == int.class || raw == Integer.class) {
            return TypeOptions.scalar(ScalarType.Int32);
        }
        if (raw == long.class || raw == Long.class) {
            return TypeOptions.scalar(ScalarType.Int64);
        }
        if (raw == float.class || raw == Float.class) {
            return TypeOptions.scalar(ScalarType.Float32);
        }
        if (raw == double.class || raw == Double.class) {
            return TypeOptions.scalar(ScalarType.Float64);
        }
        if (raw == char.class || raw == Character.class) {
            return TypeOptions.scalar(ScalarType.Char);
        }
        if (raw == BigInteger.class) {
            return TypeOptions.scalar(ScalarType.UInt64);
        }
        if (raw.isArray()) {
            Class<?> comp = raw.getComponentType();
            return TypeOptions.array(buildTypeOptions(comp, comp, null, ctx, label));
        }
        if (Collection.class.isAssignableFrom(raw)) {
            Elem e = elementOf(label, raw, generic);
            return TypeOptions.array(buildTypeOptions(e.raw, e.generic, null, ctx, label));
        }
        throw new ScribeFormatException(label + ": unsupported field type " + raw.getName()
                + " (annotate nested types with @ScribeSerializable, or override with"
                + " @ScribeField(type = ...)).");
    }

    private static UnionDef unionDefForInternal(Class<?> raw, BuildCtx ctx) {
        ScribeSerializable ann = raw.getAnnotation(ScribeSerializable.class);
        String name = ann != null && !ann.value().isEmpty() ? ann.value() : raw.getSimpleName();
        UnionDef def = new UnionDef(name);
        for (Map.Entry<Integer, Class<?>> e : unionCasesOf(raw).entrySet()) {
            def.addCase(e.getKey().intValue(), modelDefInternal(e.getValue(), ctx));
        }
        return def;
    }

    private static Map<Integer, Class<?>> unionCasesOf(Class<?> raw) {
        Map<Integer, Class<?>> cached = UNION_CASES.get(raw);
        if (cached != null) {
            return cached;
        }
        Map<Integer, Class<?>> out = new HashMap<Integer, Class<?>>();
        for (ScribeUnionCase c : raw.getAnnotationsByType(ScribeUnionCase.class)) {
            if (c.type() == Void.class) {
                throw new ScribeFormatException("@ScribeUnionCase on union root " + raw.getName()
                        + " must name its case type (the Void default is only for sealed subtypes).");
            }
            if (out.put(Integer.valueOf(c.value()), c.type()) != null) {
                throw new ScribeFormatException(
                        "Duplicate @ScribeUnionCase tag " + c.value() + " on " + raw.getName() + ".");
            }
        }
        if (raw.isSealed()) {
            // Permitted subtypes may carry @ScribeUnionCase themselves
            // (type defaulting to the subtype); sealed intermediates are
            // walked through. Explicit root cases must be permitted.
            Set<Class<?>> permitted = new HashSet<Class<?>>();
            collectPermitted(raw, permitted, new HashSet<Class<?>>());
            for (Class<?> caseType : out.values()) {
                if (!permitted.contains(caseType)) {
                    throw new ScribeFormatException("@ScribeUnionCase type " + caseType.getName()
                            + " is not a permitted subtype of sealed union " + raw.getName() + ".");
                }
            }
            collectSealedCases(raw, out, new HashSet<Class<?>>());
            if (out.isEmpty()) {
                throw new ScribeFormatException("Sealed union " + raw.getName()
                        + " declares no @ScribeUnionCase cases (on the root or its permitted subtypes).");
            }
        }
        Map<Integer, Class<?>> prev = UNION_CASES.putIfAbsent(raw, out);
        return prev == null ? out : prev;
    }

    private static void collectPermitted(Class<?> current, Set<Class<?>> into, Set<Class<?>> seen) {
        Class<?>[] permitted = current.getPermittedSubclasses();
        if (permitted == null) {
            return;
        }
        for (Class<?> sub : permitted) {
            if (!seen.add(sub)) {
                continue;
            }
            into.add(sub);
            if (sub.isSealed()) {
                collectPermitted(sub, into, seen);
            }
        }
    }

    private static void collectSealedCases(Class<?> current, Map<Integer, Class<?>> out, Set<Class<?>> seen) {
        Class<?>[] permitted = current.getPermittedSubclasses();
        if (permitted == null) {
            return;
        }
        for (Class<?> sub : permitted) {
            if (!seen.add(sub)) {
                continue;
            }
            ScribeUnionCase[] anns = sub.getAnnotationsByType(ScribeUnionCase.class);
            if (anns.length > 0) {
                if (anns.length > 1) {
                    throw new ScribeFormatException("Permitted subtype " + sub.getName()
                            + " carries multiple @ScribeUnionCase annotations; one class is one case.");
                }
                ScribeUnionCase c = anns[0];
                Class<?> caseType = c.type() == Void.class ? sub : c.type();
                if (caseType != sub) {
                    throw new ScribeFormatException("@ScribeUnionCase on permitted subtype "
                            + sub.getName() + " names a different type (" + caseType.getName() + ").");
                }
                if (out.put(Integer.valueOf(c.value()), sub) != null) {
                    throw new ScribeFormatException(
                            "Duplicate @ScribeUnionCase tag " + c.value() + " in sealed union.");
                }
            } else if (sub.isSealed()) {
                collectSealedCases(sub, out, seen);
            } else {
                throw new ScribeFormatException("Permitted subtype " + sub.getName()
                        + " of a sealed union carries no @ScribeUnionCase and is not sealed itself;"
                        + " every leaf case must declare its tag.");
            }
        }
    }

    private static EnumDef enumDefFor(Class<?> raw, String label) {
        if (!raw.isEnum()) {
            throw new ScribeFormatException(
                    label + ": type '" + raw.getName() + "' is not an enum class.");
        }
        ScribeEnum ann = raw.getAnnotation(ScribeEnum.class);
        String underlyingName = ann == null ? "int32" : ann.underlying();
        ScalarType underlying = ScalarType.parse(underlyingName);
        if (underlying == null) {
            throw new ScribeFormatException(
                    label + ": unknown enum underlying type '" + underlyingName + "'.");
        }
        EnumDef def = new EnumDef(raw.getSimpleName(), underlying);
        for (Object constant : raw.getEnumConstants()) {
            Enum<?> e = (Enum<?>) constant;
            def.values.put(e.name(), BigInteger.valueOf(enumWireValue(raw, e.name())));
        }
        return def;
    }

    private static long enumWireValue(Class<?> enumClass, String constantName) {
        try {
            ScribeEnumValue v = enumClass.getField(constantName)
                    .getAnnotation(ScribeEnumValue.class);
            if (v != null) {
                return v.value();
            }
        } catch (NoSuchFieldException ex) {
            throw new ScribeFormatException(
                    "Enum constant '" + constantName + "' not found on " + enumClass.getName() + ".");
        }
        Object[] constants = enumClass.getEnumConstants();
        for (int i = 0; i < constants.length; i++) {
            if (((Enum<?>) constants[i]).name().equals(constantName)) {
                return i;
            }
        }
        throw new ScribeFormatException(
                "Enum constant '" + constantName + "' not found on " + enumClass.getName() + ".");
    }

    private static final class Elem {
        Class<?> raw;
        Type generic;
    }

    private static Elem elementOf(String label, Class<?> raw, Type generic) {
        Elem e = new Elem();
        if (raw.isArray()) {
            e.raw = raw.getComponentType();
            e.generic = e.raw;
            return e;
        }
        if (generic instanceof ParameterizedType) {
            Type arg = ((ParameterizedType) generic).getActualTypeArguments()[0];
            e.raw = rawClassOf(arg, label);
            e.generic = arg;
            return e;
        }
        throw new ScribeFormatException(label + ": raw " + raw.getSimpleName()
                + " needs an element type (declare List<T> or T[]).");
    }

    private static Class<?> rawClassOf(Type t, String label) {
        if (t instanceof Class) {
            return (Class<?>) t;
        }
        if (t instanceof ParameterizedType) {
            return (Class<?>) ((ParameterizedType) t).getRawType();
        }
        if (t instanceof WildcardType) {
            Type[] upper = ((WildcardType) t).getUpperBounds();
            return upper.length == 0 ? Object.class : rawClassOf(upper[0], label);
        }
        if (t instanceof java.lang.reflect.GenericArrayType) {
            Class<?> comp = rawClassOf(
                    ((java.lang.reflect.GenericArrayType) t).getGenericComponentType(), label);
            return Array.newInstance(comp, 0).getClass();
        }
        if (t instanceof TypeVariable) {
            throw new ScribeFormatException(label + ": type variable " + t
                    + " is not supported (declare a concrete field type).");
        }
        return Object.class;
    }

    // ------------------------------------------------------------ conversion

    private static Map<String, Object> toRow(RegisteredModel reg, Object instance) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        for (RegisteredField rf : reg.fields) {
            Object v;
            try {
                v = rf.field.get(instance);
            } catch (IllegalAccessException ex) {
                throw new ScribeFormatException("Cannot read field '" + rf.def.name + "' of "
                        + reg.type.getName() + ": " + ex);
            }
            if (rf.optionalWrapper) {
                Object unwrapped = v instanceof Optional && ((Optional<?>) v).isPresent()
                        ? ((Optional<?>) v).get()
                        : null;
                row.put(rf.def.name,
                        unwrapped == null
                                // Empty Optional serializes as the member's
                                // type default (writers always write trailing
                                // members; scalar/enum writers reject null).
                                ? TypeResolution.defaultValueFor(rf.def.type)
                                : toRowValue(rf.def.type, rf.elemRaw, rf.elemGeneric, unwrapped));
            } else {
                row.put(rf.def.name, toRowValue(rf.def.type, rf.rawType, rf.genericType, v));
            }
        }
        return row;
    }

    private static Object instantiate(RegisteredModel reg) {
        synchronized (reg) {
            if (!reg.ctorResolved) {
                reg.ctorResolved = true;
                try {
                    reg.ctor = reg.type.getDeclaredConstructor();
                    reg.ctor.setAccessible(true);
                } catch (NoSuchMethodException ex) {
                    reg.ctor = null;
                }
            }
            if (reg.ctor == null) {
                throw new ScribeFormatException(reg.type.getName()
                        + ": deserialization needs a parameterless constructor (or a record,"
                        + " which uses its canonical constructor).");
            }
            try {
                return reg.ctor.newInstance();
            } catch (ReflectiveOperationException ex) {
                Throwable cause = ex instanceof InvocationTargetException
                        ? ((InvocationTargetException) ex).getTargetException()
                        : ex;
                throw new ScribeFormatException(
                        "Cannot instantiate " + reg.type.getName() + ": " + cause);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object fromRow(RegisteredModel reg, Map<String, Object> row) {
        if (reg.record) {
            return fromRowRecord(reg, row);
        }
        Object instance = instantiate(reg);
        for (RegisteredField rf : reg.fields) {
            try {
                if (!row.containsKey(rf.def.name)) {
                    if (rf.optionalWrapper) {
                        rf.field.set(instance, Optional.empty());
                    }
                    continue;
                }
                Object v = row.get(rf.def.name);
                if (rf.optionalWrapper) {
                    rf.field.set(instance, v == null
                            ? Optional.empty()
                            : Optional.ofNullable(
                                    fromRowValue(rf.def.type, rf.elemRaw, rf.elemGeneric, v)));
                } else if (v == null) {
                    if (!rf.rawType.isPrimitive()) {
                        rf.field.set(instance, null);
                    }
                } else {
                    rf.field.set(instance,
                            fromRowValue(rf.def.type, rf.rawType, rf.genericType, v));
                }
            } catch (IllegalAccessException ex) {
                throw new ScribeFormatException("Cannot write field '" + rf.def.name + "' of "
                        + reg.type.getName() + ": " + ex);
            }
        }
        return instance;
    }

    /** Record deserialization: components are constructor arguments
     *  (canonical constructor), in declaration order. Skipped/absent
     *  components take type defaults (empty Optional for Optional). */
    private static Object fromRowRecord(RegisteredModel reg, Map<String, Object> row) {
        Object[] args = new Object[reg.components.length];
        for (int i = 0; i < reg.components.length; i++) {
            RecordComponent comp = reg.components[i];
            RegisteredField rf = reg.fieldsByName.get(comp.getName());
            if (rf == null || !row.containsKey(rf.def.name)) {
                args[i] = rf != null && rf.optionalWrapper
                        ? Optional.empty()
                        : componentDefault(comp);
                continue;
            }
            Object v = row.get(rf.def.name);
            if (rf.optionalWrapper) {
                args[i] = v == null
                        ? Optional.empty()
                        : Optional.ofNullable(
                                fromRowValue(rf.def.type, rf.elemRaw, rf.elemGeneric, v));
            } else if (v == null) {
                args[i] = componentDefault(comp);
            } else {
                args[i] = fromRowValue(rf.def.type, rf.rawType, rf.genericType, v);
            }
        }
        try {
            return reg.canonicalCtor.newInstance(args);
        } catch (ReflectiveOperationException ex) {
            Throwable cause = ex instanceof InvocationTargetException
                    ? ((InvocationTargetException) ex).getTargetException()
                    : ex;
            throw new ScribeFormatException(
                    "Cannot instantiate record " + reg.type.getName() + ": " + cause);
        }
    }

    private static Object componentDefault(RecordComponent comp) {
        Class<?> raw = comp.getType();
        if (raw == Optional.class) {
            return Optional.empty();
        }
        if (!raw.isPrimitive()) {
            return null;
        }
        if (raw == boolean.class) {
            return Boolean.FALSE;
        }
        if (raw == char.class) {
            return Character.valueOf((char) 0);
        }
        if (raw == byte.class) {
            return Byte.valueOf((byte) 0);
        }
        if (raw == short.class) {
            return Short.valueOf((short) 0);
        }
        if (raw == int.class) {
            return Integer.valueOf(0);
        }
        if (raw == long.class) {
            return Long.valueOf(0L);
        }
        if (raw == float.class) {
            return Float.valueOf(0f);
        }
        return Double.valueOf(0d);
    }

    private static Object toRowValue(TypeOptions t, Class<?> raw, Type generic, Object v) {
        if (v == null) {
            return null;
        }
        if (raw == Optional.class) {
            if (!(v instanceof Optional) || !((Optional<?>) v).isPresent()) {
                return t != null ? TypeResolution.defaultValueFor(t) : null;
            }
            Elem e = elementOf("Optional value", raw, generic);
            return toRowValue(t, e.raw, e.generic, ((Optional<?>) v).get());
        }
        if (t != null && t.kind == TypeKind.Union) {
            Map<Integer, Class<?>> cases = unionCasesOf(raw);
            Integer tag = null;
            for (Class<?> c = v.getClass(); c != null && tag == null; c = c.getSuperclass()) {
                for (Map.Entry<Integer, Class<?>> e : cases.entrySet()) {
                    if (e.getValue() == c) {
                        tag = e.getKey();
                        break;
                    }
                }
            }
            if (tag == null) {
                throw new ScribeFormatException("Class " + v.getClass().getName()
                        + " is not a registered @ScribeUnionCase of " + raw.getName() + ".");
            }
            return new UnionValue(tag.intValue(), toRow(registered(v.getClass()), v));
        }
        if (raw.isEnum()) {
            BigInteger wire;
            if (t != null && t.kind == TypeKind.Enum && t.enumDef != null) {
                wire = t.enumDef.values.get(((Enum<?>) v).name());
            } else {
                wire = BigInteger.valueOf(enumWireValue(raw, ((Enum<?>) v).name()));
            }
            return canonicalScalar(effectiveScalar(t), wire);
        }
        if (raw.isAnnotationPresent(ScribeSerializable.class)) {
            return toRow(registered(raw), v);
        }
        if (raw.isArray() && raw != byte[].class) {
            Class<?> comp = raw.getComponentType();
            TypeOptions elemT = t != null && t.kind == TypeKind.Array ? t.element : null;
            int n = Array.getLength(v);
            List<Object> out = new ArrayList<Object>(n);
            for (int i = 0; i < n; i++) {
                out.add(toRowValue(elemT, comp, comp, Array.get(v, i)));
            }
            return out;
        }
        if (v instanceof Collection) {
            Elem e = elementOf("collection value", raw, generic);
            TypeOptions elemT = t != null && t.kind == TypeKind.Array ? t.element : null;
            List<Object> out = new ArrayList<Object>();
            for (Object elem : (Collection<?>) v) {
                out.add(toRowValue(elemT, e.raw, e.generic, elem));
            }
            return out;
        }
        return canonicalScalar(effectiveScalar(t), v);
    }

    @SuppressWarnings("unchecked")
    private static Object fromRowValue(TypeOptions t, Class<?> raw, Type generic, Object v) {
        if (raw == Optional.class) {
            if (v == null) {
                return Optional.empty();
            }
            Elem e = elementOf("Optional value", raw, generic);
            return Optional.ofNullable(fromRowValue(t, e.raw, e.generic, v));
        }
        if (v == null) {
            return null;
        }
        if (t != null && t.kind == TypeKind.Union) {
            if (!(v instanceof UnionValue)) {
                throw new ScribeFormatException(
                        "Expected a UnionValue row for union " + raw.getName() + ".");
            }
            UnionValue uv = (UnionValue) v;
            Class<?> caseClass = unionCasesOf(raw).get(Integer.valueOf(uv.tag));
            if (caseClass == null) {
                throw new ScribeFormatException(
                        "Unknown union tag " + uv.tag + " for " + raw.getName() + ".");
            }
            return fromRow(registered(caseClass), uv.row);
        }
        if (raw.isEnum()) {
            BigInteger want = v instanceof BigInteger
                    ? (BigInteger) v
                    : BigInteger.valueOf(((Number) v).longValue());
            for (Object constant : raw.getEnumConstants()) {
                Enum<?> e = (Enum<?>) constant;
                if (BigInteger.valueOf(enumWireValue(raw, e.name())).equals(want)) {
                    return e;
                }
            }
            throw new ScribeFormatException(
                    "Unknown enum value " + want + " for " + raw.getName() + ".");
        }
        if (raw.isAnnotationPresent(ScribeSerializable.class)) {
            if (!(v instanceof Map)) {
                throw new ScribeFormatException(
                        "Expected a nested row Map for " + raw.getName() + ".");
            }
            return fromRow(registered(raw), (Map<String, Object>) v);
        }
        if (raw.isArray() && raw != byte[].class) {
            Class<?> comp = raw.getComponentType();
            TypeOptions elemT = t != null && t.kind == TypeKind.Array ? t.element : null;
            List<Object> items = asItemList(v);
            Object arr = Array.newInstance(comp, items.size());
            for (int i = 0; i < items.size(); i++) {
                Array.set(arr, i, fromRowValue(elemT, comp, comp, items.get(i)));
            }
            return arr;
        }
        if (Collection.class.isAssignableFrom(raw)) {
            Elem e = elementOf("collection value", raw, generic);
            TypeOptions elemT = t != null && t.kind == TypeKind.Array ? t.element : null;
            Collection<Object> out = newCollectionInstance(raw);
            for (Object elem : asItemList(v)) {
                out.add(fromRowValue(elemT, e.raw, e.generic, elem));
            }
            return out;
        }
        return nativeConvert(raw, v);
    }

    private static List<Object> asItemList(Object v) {
        if (v instanceof List) {
            return (List<Object>) v;
        }
        if (v instanceof Object[]) {
            List<Object> out = new ArrayList<Object>();
            for (Object o : (Object[]) v) {
                out.add(o);
            }
            return out;
        }
        if (v != null && v.getClass().isArray()) {
            int n = Array.getLength(v);
            List<Object> out = new ArrayList<Object>(n);
            for (int i = 0; i < n; i++) {
                out.add(Array.get(v, i));
            }
            return out;
        }
        throw new ScribeFormatException("Expected a collection row value, got "
                + (v == null ? "null" : v.getClass().getName()) + ".");
    }

    @SuppressWarnings("unchecked")
    private static Collection<Object> newCollectionInstance(Class<?> raw) {
        if (!raw.isInterface() && !Modifier.isAbstract(raw.getModifiers())) {
            try {
                Constructor<?> ctor = raw.getDeclaredConstructor();
                ctor.setAccessible(true);
                return (Collection<Object>) ctor.newInstance();
            } catch (ReflectiveOperationException ex) {
                // Fall through to ArrayList.
            }
        }
        return new ArrayList<Object>();
    }

    private static ScalarType effectiveScalar(TypeOptions t) {
        if (t == null) {
            return null;
        }
        if (t.scalar != null) {
            return t.scalar;
        }
        if (t.kind == TypeKind.Enum && t.enumDef != null) {
            return t.enumDef.underlying;
        }
        return null;
    }

    private static Object canonicalScalar(ScalarType scalar, Object v) {
        if (scalar == null || v == null) {
            return v;
        }
        switch (scalar) {
            case Byte:
                // Canonical form is Integer 0..255. A Java byte field
                // holding 0xFF arrives as Byte(-1); mask that (only
                // that) case back to unsigned so the writer's range
                // check passes. Other Number types keep their value
                // and are range-checked by the writer.
                if (v instanceof Number) {
                    int n = ((Number) v).intValue();
                    return Integer.valueOf(v instanceof Byte ? n & 0xff : n);
                }
                break;
            case SByte:
                if (v instanceof Number) {
                    return Byte.valueOf(((Number) v).byteValue());
                }
                break;
            case Int16:
                if (v instanceof Number) {
                    return Short.valueOf(((Number) v).shortValue());
                }
                break;
            case UInt16:
                if (v instanceof Number) {
                    return Integer.valueOf(((Number) v).intValue());
                }
                break;
            case Char:
                if (v instanceof Number) {
                    return Character.valueOf((char) ((Number) v).intValue());
                }
                break;
            case Int32:
                if (v instanceof Number) {
                    return Integer.valueOf(((Number) v).intValue());
                }
                break;
            case UInt32:
                if (v instanceof Number) {
                    return Long.valueOf(((Number) v).longValue());
                }
                break;
            case Int64:
            case DateTime:
            case TimeSpan:
                if (v instanceof Number) {
                    return Long.valueOf(((Number) v).longValue());
                }
                break;
            case UInt64:
                if (v instanceof BigInteger) {
                    return v;
                }
                if (v instanceof Number) {
                    return BigInteger.valueOf(((Number) v).longValue());
                }
                break;
            case Float32:
                if (v instanceof Number) {
                    return Float.valueOf(((Number) v).floatValue());
                }
                break;
            case Float64:
                if (v instanceof Number) {
                    return Double.valueOf(((Number) v).doubleValue());
                }
                break;
            default:
                break;
        }
        return v;
    }

    private static Object nativeConvert(Class<?> raw, Object v) {
        if (raw == boolean.class || raw == Boolean.class) {
            if (v instanceof Boolean) {
                return v;
            }
            if (v instanceof Number) {
                return Boolean.valueOf(((Number) v).longValue() != 0);
            }
        } else if (raw == byte.class || raw == Byte.class) {
            if (v instanceof Number) {
                return Byte.valueOf(((Number) v).byteValue());
            }
        } else if (raw == short.class || raw == Short.class) {
            if (v instanceof Number) {
                return Short.valueOf(((Number) v).shortValue());
            }
        } else if (raw == int.class || raw == Integer.class) {
            if (v instanceof Number) {
                return Integer.valueOf(((Number) v).intValue());
            }
        } else if (raw == long.class || raw == Long.class) {
            if (v instanceof Number) {
                return Long.valueOf(((Number) v).longValue());
            }
        } else if (raw == float.class || raw == Float.class) {
            if (v instanceof Number) {
                return Float.valueOf(((Number) v).floatValue());
            }
        } else if (raw == double.class || raw == Double.class) {
            if (v instanceof Number) {
                return Double.valueOf(((Number) v).doubleValue());
            }
        } else if (raw == char.class || raw == Character.class) {
            if (v instanceof Character) {
                return v;
            }
            if (v instanceof Number) {
                return Character.valueOf((char) ((Number) v).intValue());
            }
        } else if (raw == BigInteger.class) {
            if (v instanceof BigInteger) {
                return v;
            }
            if (v instanceof Number) {
                return BigInteger.valueOf(((Number) v).longValue());
            }
        } else if (raw == BigDecimal.class) {
            if (v instanceof BigDecimal) {
                return v;
            }
            if (v instanceof BigInteger) {
                return new BigDecimal((BigInteger) v);
            }
            if (v instanceof Float || v instanceof Double) {
                return BigDecimal.valueOf(((Number) v).doubleValue());
            }
            if (v instanceof Number) {
                return BigDecimal.valueOf(((Number) v).longValue());
            }
        } else if (raw == ScribeGuid.class) {
            if (v instanceof ScribeGuid) {
                return v;
            }
            if (v instanceof String) {
                return ScribeGuid.parse((String) v);
            }
        } else if (raw.isInstance(v)) {
            return v;
        }
        if (raw == Object.class) {
            return v;
        }
        throw new ScribeFormatException("Cannot convert row value of type "
                + v.getClass().getName() + " to field type " + raw.getName() + ".");
    }
}
