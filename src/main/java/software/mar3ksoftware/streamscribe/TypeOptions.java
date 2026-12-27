package software.mar3ksoftware.streamscribe;

/** Options shared by a field and by array elements: the wire type plus
 *  endian/format/prefix/encoding/converter choices. Build with the static
 *  factories, then layer options with the {@code withX} methods. */
public final class TypeOptions {
    /** The wire type kind. */
    public final TypeKind kind;
    /** Scalar type when {@code kind == Scalar} (null otherwise). */
    public final ScalarType scalar;
    /** Enum definition when {@code kind == Enum} (null otherwise). */
    public final EnumDef enumDef;
    /** Model definition when {@code kind == Model} (null otherwise). */
    public final ModelDef modelDef;
    /** Union definition when {@code kind == Union} (null otherwise). */
    public final UnionDef unionDef;
    /** Element type when {@code kind == Array} (null otherwise). */
    public final TypeOptions element;

    /** Member byte order (null = model default, then little). */
    public Endian endian;
    /** Integer encoding for integral scalars/enums. */
    public IntFormat format = IntFormat.Default;
    /** Length framing for strings/blobs/collections (null = model default). */
    public ScribeLengthPrefix lengthPrefix;
    /** Text encoding for strings (null = UTF-8). */
    public ScribeTextEncoding textEncoding;
    /** Exact byte/element count with no prefix (null = prefixed). */
    public Integer fixedLength;
    /** Custom converter (for {@code Custom} kind, and usable on other fields). */
    public ScribeConverter converter;
    /** Name of a converter registered via {@link ScribeConverters#register}. */
    public String converterName;
    /** Collection flavor for layout hashing. */
    public CollectionKind collection = CollectionKind.Array;

    private TypeOptions(TypeKind kind, ScalarType scalar, EnumDef enumDef,
                        ModelDef modelDef, UnionDef unionDef, TypeOptions element) {
        this.kind = kind;
        this.scalar = scalar;
        this.enumDef = enumDef;
        this.modelDef = modelDef;
        this.unionDef = unionDef;
        this.element = element;
    }

    /** A plain scalar field with default options.
     *
     * @param scalar the scalar kind
     * @return options describing a scalar member
     */
    public static TypeOptions scalar(ScalarType scalar) {
        return new TypeOptions(TypeKind.Scalar, scalar, null, null, null, null);
    }

    /** A string field with default options.
     *
     * @return options describing a string member
     */
    public static TypeOptions string() {
        return new TypeOptions(TypeKind.Str, null, null, null, null, null);
    }

    /** A byte-blob field with default options.
     *
     * @return options describing a bytes member
     */
    public static TypeOptions bytes() {
        return new TypeOptions(TypeKind.Bytes, null, null, null, null, null);
    }

    /** An enum field.
     *
     * @param def the enum definition
     * @return options describing an enum member
     */
    public static TypeOptions enumDef(EnumDef def) {
        return new TypeOptions(TypeKind.Enum, null, def, null, null, null);
    }

    /** A nested-model field.
     *
     * @param def the model definition
     * @return options describing a nested model member
     */
    public static TypeOptions model(ModelDef def) {
        return new TypeOptions(TypeKind.Model, null, null, def, null, null);
    }

    /** A union field.
     *
     * @param def the union definition
     * @return options describing a union member
     */
    public static TypeOptions union(UnionDef def) {
        return new TypeOptions(TypeKind.Union, null, null, null, def, null);
    }

    /** A counted collection of {@code element}.
     *
     * @param element the element type options
     * @return options describing an array member
     */
    public static TypeOptions array(TypeOptions element) {
        return new TypeOptions(TypeKind.Array, null, null, null, null, element);
    }

    /** A field owned by a custom converter.
     *
     * @param converter the member converter
     * @return options describing a custom-converted member
     */
    public static TypeOptions custom(ScribeConverter converter) {
        TypeOptions t = new TypeOptions(TypeKind.Custom, null, null, null, null, null);
        t.converter = converter;
        return t;
    }

    /** Sets the byte order.
     *
     * @param endian the byte order to use
     * @return these options with the byte order set
     */
    public TypeOptions withEndian(Endian endian) {
        this.endian = endian;
        return this;
    }

    /** Sets the integer format.
     *
     * @param format the integer format to use
     * @return these options with the integer format set
     */
    public TypeOptions withFormat(IntFormat format) {
        this.format = format;
        return this;
    }

    /** Sets the length prefix.
     *
     * @param prefix the length prefix to use
     * @return these options with the length prefix set
     */
    public TypeOptions withPrefix(ScribeLengthPrefix prefix) {
        this.lengthPrefix = prefix;
        return this;
    }

    /** Sets the length prefix, or clears it when {@code prefix} is null.
     *
     * @param prefix the length prefix to use, or null for the default
     * @return these options with the length prefix set (or cleared when null)
     */
    public TypeOptions withPrefixOrNull(ScribeLengthPrefix prefix) {
        this.lengthPrefix = prefix;
        return this;
    }

    /** Sets the text encoding.
     *
     * @param encoding the text encoding to use
     * @return these options with the text encoding set
     */
    public TypeOptions withEncoding(ScribeTextEncoding encoding) {
        this.textEncoding = encoding;
        return this;
    }

    /** Sets a fixed length.
     *
     * @param len the fixed length in bytes/elements
     * @return these options with the fixed length set
     */
    public TypeOptions withFixedLength(int len) {
        this.fixedLength = Integer.valueOf(len);
        return this;
    }

    /** Attaches a custom converter to this field.
     *
     * @param converter the member converter to use
     * @return these options with the converter set
     */
    public TypeOptions withConverter(ScribeConverter converter) {
        this.converter = converter;
        return this;
    }

    /** Names a registered converter for this field (mirrors {@code [ScribeConverter("name")]}).
     *
     * @param name the registered converter name
     * @return these options with the converter name set
     */
    public TypeOptions withConverterName(String name) {
        this.converterName = name;
        return this;
    }

    /** Sets the collection flavor (layout hashing only).
     *
     * @param collection the collection decoration (prefix/fixed/countFrom)
     * @return these options with the collection decoration applied
     */
    public TypeOptions withCollection(CollectionKind collection) {
        this.collection = collection;
        return this;
    }
}
