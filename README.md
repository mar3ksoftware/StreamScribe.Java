# StreamScribe for Java

[![CI](https://github.com/mar3ksoftware/StreamScribe.Java/actions/workflows/test.yml/badge.svg)](https://github.com/mar3ksoftware/StreamScribe.Java/actions/workflows/test.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.mar3ksoftware/streamscribe)](https://central.sonatype.com/artifact/io.github.mar3ksoftware/streamscribe)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE.txt)

**Schema-driven binary serialization for Java — byte-compatible with the
.NET implementation.** Define a model once (`ModelDef`/`FieldDef`), then
serialize plain `Map<String, Object>` rows to compact bytes and back. The
wire format is shared with [StreamScribe](https://github.com/mar3ksoftware/StreamScribe)
(.NET): a Java service and a .NET service speaking the same model exchange
identical bytes in either direction. The format contract is
[WIRE-SPEC](https://github.com/mar3ksoftware/StreamScribe/blob/master/docs/WIRE-SPEC.md),
locked by frozen golden vectors (`src/test/resources/golden/`) that this
jar decodes and re-encodes byte-identically.

```xml
<dependency>
    <groupId>io.github.mar3ksoftware</groupId>
    <artifactId>streamscribe</artifactId>
    <version>3.3.1</version>
</dependency>
```

Requires Java 17+ (compiled with `maven.compiler.release=17`). The jar is
**dependency-free at runtime**: the wire codec, CRC-32/CRC-32C, float16,
.NET `decimal`, the LZ4 block codec, the JSON projection and the schema
IDL are all implemented here on the JDK alone. Brotli is supplied through
the pluggable `Brotli.Codec` interface (see
[Custom converters](#custom-converters)). JUnit 5 is a test-only
dependency. Published to Maven Central as
`io.github.mar3ksoftware:streamscribe:3.3.1` (GitHub-verified
namespace; the Java package name remains
`software.mar3ksoftware.streamscribe`).

## Contents

- [Quick start](#quick-start)
- [Defining models with your classes](#defining-models-with-your-classes)
  - [Annotating the class and its fields](#annotating-the-class-and-its-fields)
  - [Type inference](#type-inference)
  - [Enums](#enums)
  - [Records are first-class models](#records-are-first-class-models)
  - [Unions](#unions)
  - [Construction, defaults and absent members](#construction-defaults-and-absent-members)
  - [Evolving a protocol safely](#evolving-a-protocol-safely)
  - [Entry points](#entry-points)
  - [GraalVM native-image](#graalvm-native-image)
- [Advanced: schema/row API](#advanced-schemarow-api)
- [Member encoding details](#member-encoding-details)
  - [Supported member types](#supported-member-types)
  - [Member options](#member-options)
  - [Integer formats](#integer-formats)
  - [Length framing, fixed size and padding](#length-framing-fixed-size-and-padding)
  - [Bit fields](#bit-fields)
  - [Counts from another field](#counts-from-another-field)
  - [Conditional members with `when`](#conditional-members-with-when)
  - [Protocol versioning with `optional`](#protocol-versioning-with-optional)
  - [Polymorphism with unions](#polymorphism-with-unions)
  - [Protocol handshake with layouts](#protocol-handshake-with-layouts)
  - [String encodings](#string-encodings)
  - [Custom converters](#custom-converters)
  - [Serializing into existing streams](#serializing-into-existing-streams)
  - [ScribeFraming a message stream](#framing-a-message-stream)
  - [Tagged envelopes (opt-in)](#tagged-envelopes-opt-in)
  - [Safety limits](#safety-limits)
  - [Diagnostics: baselines and inspection](#diagnostics-baselines-and-inspection)
  - [JSON projection](#json-projection)
  - [Schema IDL](#schema-idl)
  - [Exporting schemas](#exporting-schemas)
  - [Error handling](#error-handling)
- [Runtime values](#runtime-values)
- [Direct stream operations (no models)](#direct-stream-operations-no-models)
  - [Two-object style: `WireWriter` / `WireReader`](#two-object-style-wirewriter--wirereader)
  - [One-object style: `MutableStream` / `ImmutableStream` / `StreamBuilder`](#one-object-style-mutablestream--immutablestream--streambuilder)
  - [Endianness](#endianness)
  - [Checksums](#checksums)
  - [Bit packing and bitwise helpers](#bit-packing-and-bitwise-helpers)
  - [Chunking buffers](#chunking-buffers)
  - [The interactive pointer](#the-interactive-pointer)
  - [Name mapping from .NET](#name-mapping-from-net)
- [Parity with the .NET implementation](#parity-with-the-net-implementation)
- [API summary](#api-summary)
- [3.3.0 additions](#330-additions)
- [Build and test](#build-and-test)
- [Project layout](#project-layout)
- [Part of the StreamScribe family](#part-of-the-streamscribe-family)
- [License](#license)

## Quick start

Models are plain annotated classes — or records — and `ScribeModels` derives and validates
the wire schema from the annotations (cached per class) and converts instances to and from
rows over the same codec, so the bytes are identical to the equivalent `defineModel`
schema:

```Java
import java.util.Arrays;
import java.util.List;

import software.mar3ksoftware.streamscribe.ScribeField;
import software.mar3ksoftware.streamscribe.ScribeModels;
import software.mar3ksoftware.streamscribe.ScribeSerializable;

@ScribeSerializable
class Player {
    @ScribeField(order = 0)
    int id;

    @ScribeField(order = 1)
    String name;

    @ScribeField(order = 2)
    List<Integer> scores;
}

Player player = new Player();
player.id = 42;
player.name = "Nova";
player.scores = Arrays.asList(7, 9);

byte[] bytes = ScribeModels.serialize(player);
Player back = ScribeModels.deserialize(Player.class, bytes);
// back.id == 42, back.name == "Nova", back.scores == [7, 9]
```

In .NET the same model is a `[ScribeSerializable]` class — the bytes are interchangeable.
Wire names are the Java field names exactly as declared, and members serialize in ascending
`order` regardless of declaration order.

## Defining models with your classes

### Annotating the class and its fields

`@ScribeSerializable` on the type sets the stable wire name (`value`, default the simple
class name — it feeds layout hashing and schema export) and model-wide defaults
(`defaultEndian`, defaulting to `Endian.Little`; `defaultLengthPrefix`, defaulting to
`ScribeLengthPrefix.VarUInt32`). `@ScribeField(order = ...)` marks a wire member; every element
has a neutral default meaning "inherit/infer", so you only write what deviates:

| Element | Meaning |
|---|---|
| `order` | Wire position (required, unique per model; bit-field groups share one order) |
| `type` | Wire scalar override (`"uint32"`, `"datetime"`, …) or `"enum"` / `"array"` / `"string"` / `"bytes"` / `"model"` / `"custom"`; empty infers from the Java type |
| `endian` | `"little"` / `"big"` for this member (model default otherwise) |
| `format` | Integer encoding for integral members (`IntFormat`, e.g. varints) |
| `lengthPrefix` | `"varUInt32"` / `"u8"` / `"u16"` / `"u32"` / `"none"` framing |
| `textEncoding` | `"utf8"` / `"ascii"` / `"latin1"` / `"utf16le"` / `"utf16be"` |
| `fixedLength` | Exact byte/element count with no prefix; `0` = prefixed mode |
| `bitOffset` / `bitWidth` | Bit-field packing into the unit shared at this `order` |
| `when` | Presence condition over an earlier member (`"HasAddress"`, `"Mode == Fast"`, `"Count != 0"`) |
| `countFrom` | Earlier integral member supplying the byte/element count (no prefix written) |
| `optional` | Trailing member that may be absent at end of input |
| `padAfter` | Zero bytes written (and skipped on read) after this member |

Participation rules:

- Only instance fields carrying `@ScribeField` participate, in ascending `order` over the
  whole class hierarchy; unannotated fields are ignored, and `@ScribeIgnore` skips
  explicitly. Inherited annotated fields are members of the subclass model.
- Nested model types must carry `@ScribeSerializable` as well.
- A field attaches to a custom converter with `@ScribeConverterAttribute(value = "name")`
  (a converter registered by name) or `@ScribeConverterAttribute(type = MyConverter.class)`;
  see [Custom converters](#custom-converters).

```Java
@ScribeSerializable
class BitsPacket {
    @ScribeField(order = 0, bitWidth = 2)
    int kind;

    @ScribeField(order = 0, bitOffset = 2, bitWidth = 3)
    int flags;

    @ScribeField(order = 1)
    int count;

    @ScribeField(order = 2, countFrom = "count")
    List<Integer> items;

    @ScribeField(order = 3, padAfter = 2)
    int tail;

    @ScribeField(order = 4)
    Optional<String> note; // Optional<T> = trailing optional member
}
```

### Type inference

Java types map to wire types by default; `type` overrides when the Java type is wider than
the wire type you want:

| Java type | Wire type |
|---|---|
| `boolean` | `bool` |
| `byte`, `short`, `int`, `long` (and wrappers) | `byte`/`int16`/`int32`/`int64` (override widths with `type`) |
| `float`, `double` | `float32` / `float64` |
| `String` | `string` |
| `byte[]` | `bytes` |
| `List<T>`, `T[]` | `array` of `T` (elements may be primitives, enums, strings, nested models) |
| `BigDecimal` | `decimal` |
| `ScribeGuid` | `guid` |
| `Instant`/`ScribeDateTimeOffset` forms | `datetime` / `datetimeoffset` — see [Supported member types](#supported-member-types) |
| enum | `enum` (ordinal, or `@ScribeEnumValue` per constant) |
| nested `@ScribeSerializable` class/record | `model` (inline, in field order) |
| `Optional<T>` | trailing-optional `T` |

Multi-dimensional arrays, maps, and raw `Object` fields are not model members — keep them
unannotated or convert at your boundary.

### Enums

```Java
@ScribeEnum(underlying = "int32")
enum Mode {
    Off,
    @ScribeEnumValue(5)
    Fast
}

@ScribeSerializable
class ModePacket {
    @ScribeField(order = 0)
    Mode mode;

    @ScribeField(order = 1, when = "mode == Fast")
    String extra = "";
}
```

Without `@ScribeEnumValue`, constants encode as their ordinals; `@ScribeEnum` changes the
underlying scalar. Enum names in `when` literals resolve through the derived enum
definition at validation time.

### Records are first-class models

Annotate record components directly (`@ScribeField` targets record components) and
deserialization calls the canonical constructor with converted component values:

```Java
@ScribeSerializable
record Vec2(
        @ScribeField(order = 0) int x,
        @ScribeField(order = 1) int y) {
}
```

Skipped/absent components take type defaults in the canonical-constructor call;
`Optional` components take `Optional.empty()`. One nuance: `Optional.empty()` itself
serializes *as the member's type default* — writers always write trailing members, and
absence (bytes from an older schema) reads back as present-with-default, so an empty
`Optional` on read arises only from manual rows passed to `fromRow`. Plain (non-record)
classes deserialize through a parameterless constructor of any visibility, and field
access is direct (`setAccessible`), so private fields work unchanged.

### Unions

An abstract `@ScribeSerializable` root declares its cases with repeatable
`@ScribeUnionCase(tag, CaseClass.class)`; cases are concrete subclasses. Serialize through
the root-typed field, and use `ScribeModels.unionDefFor(rootClass)` for the derived
`UnionDef`:

```Java
@ScribeSerializable
@ScribeUnionCase(tag = 1, type = Circle.class)
@ScribeUnionCase(tag = 2, type = Square.class)
abstract class Shape {
}

@ScribeSerializable
class Circle extends Shape {
    @ScribeField(order = 0)
    double radius;
}
```

With a **sealed** root (`sealed interface` / `sealed class`, Java 17+), permitted subtypes
may carry the tag themselves — `@ScribeUnionCase(1)` with the case type defaulting to the
subtype; sealed intermediates are walked through, and every leaf must declare its tag
(validated at registration). Full rules are in
[Polymorphism with unions](#polymorphism-with-unions).

### Construction, defaults and absent members

`ScribeModels.deserialize` instantiates each model (canonical constructor for records,
parameterless constructor otherwise) and assigns present members. Absence comes in two
flavors, both filled rather than fatal:

- **`when`-gated members** not written keep the field/constructor default (`""` in the
  `ModePacket` example). Absence is indistinguishable from an explicitly written default —
  keep gated invariants in the condition, not the value.
- **Trailing `optional`/`Optional<T>` members** missing at end of input — the versioning
  mechanism: append new trailing fields as your protocol evolves, old payloads keep
  reading, and old readers ignore trailing bytes.

### Evolving a protocol safely

- **Append, never renumber.** `order` values and Java field names are the wire contract.
- **New fields go last** as trailing `optional`/`Optional<T>` members or behind a `when`
  gate.
- **Lock the format in tests** with a baseline — see
  [Diagnostics: baselines and inspection](#diagnostics-baselines-and-inspection) — and
  review diffs like API diffs.

### Entry points

| Call | Returns | Notes |
|---|---|---|
| `ScribeModels.serialize(instance)` | `byte[]` | Everyday path (options variant: `serializeWithOptions`) |
| `ScribeModels.deserialize(Player.class, bytes)` | `Player` | Constructs and assigns present members (`deserializeWithOptions` variant exists) |
| `ScribeModels.modelDefFor(Player.class)` | `ModelDef` | Derived, validated schema for layout/schema tooling |
| `ScribeModels.unionDefFor(Shape.class)` | `UnionDef` | Derived union definition |
| `ScribeModels.toRow(instance)` / `fromRow(Player.class, row)` | `Map<String, Object>` / `Player` | Byte-free conversion, same validation |

### GraalVM native-image

The jar ships a reflection configuration for the annotation types. Register your own model
classes (constructors + fields) with `-H:ReflectionConfigurationFiles=...` as usual — the
annotation layer is plain reflection over your types, so the usual reachability metadata
applies.

## Advanced: schema/row API

The schema-as-data API (`ScribeModel.defineModel(...)` over `ModelDef`/`FieldDef`/
`TypeOptions`, rows as `Map<String, Object>`) remains for dynamic or generated schemas —
IDL documents, persisted definitions, protocol bridges, and tests:

```Java
ModelDef player = ScribeModel.defineModel(new ModelDef("Player",
        new FieldDef("Id", 0, TypeOptions.scalar(ScalarType.Int32)),
        new FieldDef("Name", 1, TypeOptions.string()),
        new FieldDef("Scores", 2, TypeOptions.array(TypeOptions.scalar(ScalarType.Int32)))));

byte[] bytes = ScribeModel.serialize(player, Typed.row(
        "Id", 42, "Name", "Nova", "Scores", List.of(7, 9)));

Map<String, Object> back = ScribeModel.deserialize(player, bytes);
```

`Typed.row(...)` builds a row from alternating member names and values.
`ScribeModel.defineModel` validates the schema (duplicate orders outside bit groups,
bit-field widths, `countFrom`/`when` sources, converter shapes) and throws
`ScribeFormatException` instead of producing a broken plan. Members are written in
ascending `order`, whatever order the row map lists them in. Canonical row values per wire
type are documented under [Runtime values](#runtime-values). For hand-written domain
models, annotated classes/records are the better default — `ScribeModels` derives the very
same validated `ModelDef` from your class (the annotation test suite asserts byte-equality
against hand-built schemas for every case).

## Member encoding details

### Supported member types

`TypeOptions` factories pick the member kind; `ScalarType` names the
primitive wire types:

| Factory | Wire kind | Notes |
|---|---|---|
| `TypeOptions.scalar(ScalarType.Int32)` | scalar | all 18 `ScalarType` values below |
| `TypeOptions.string()` | string | length-prefixed (or fixed-length) text |
| `TypeOptions.bytes()` | bytes | length-prefixed (or fixed-length) blob |
| `TypeOptions.enumDef(enumDef)` | enum | encoded as the underlying integral type; row values are the numbers |
| `TypeOptions.model(modelDef)` | nested model | inline nested row |
| `TypeOptions.union(unionDef)` | union | tag + case row (see [Polymorphism](#polymorphism-with-unions)) |
| `TypeOptions.array(element)` | collection | counted elements; `withCollection(CollectionKind.List)` marks the .NET `List<T>` plan (hash differs, bytes identical) |
| `TypeOptions.custom(converter)` | custom | bytes owned by a `ScribeConverter` |

`ScalarType` values: `Bool`, `Byte`, `SByte`, `Int16`, `UInt16`, `Char`,
`Int32`, `UInt32`, `Int64`, `UInt64`, `Float16`, `Float32`, `Float64`,
`Guid`, `DateTime`, `TimeSpan`, `DateTimeOffset`, `Decimal`.
`ScalarType.parse("int32")` accepts the wire names and the .NET/IDL
aliases (`int`, `uint`, `long`, `ulong`, `short`, `ushort`, `float`,
`double`, `half`); `wireName()` gives the stable spelling. The same
`parse`/`wireName` pair exists on `IntFormat`, `ScribeLengthPrefix`,
`ScribeTextEncoding` and `Endian` — these spellings are what the IDL and the
schema exporters use, in every port.

Enums are defined explicitly:

```Java
EnumDef mode = new EnumDef("ModeKind", ScalarType.Int32)
        .withValue("Off", 0).withValue("On", 1);
ModelDef m = ScribeModel.defineModel(new ModelDef("ModePacket",
        new FieldDef("Mode", 0, TypeOptions.enumDef(mode)),
        new FieldDef("Extra", 1, TypeOptions.string()).withWhen("Mode == On")));
```

Row values for enum members are the underlying numbers
(`Integer.valueOf(1)` above), not the member names — names appear in
`when` literals and in JSON/schema exports.

### Member options

Two fluent layers: `TypeOptions.withX(...)` describes the *type*,
`FieldDef.withX(...)` describes the *member* within its model.

| Option | Layer | Meaning |
|---|---|---|
| `withEndian(Endian)` | type | byte order for this member (default: model's, else little) |
| `withFormat(IntFormat)` | type | integer encoding (see [Integer formats](#integer-formats)) |
| `withPrefix(ScribeLengthPrefix)` / `withPrefixOrNull(...)` | type | length framing for strings/bytes/collections |
| `withEncoding(ScribeTextEncoding)` | type | string encoding (see [String encodings](#string-encodings)) |
| `withFixedLength(int)` | type | exact byte (or element) count; no prefix |
| `withConverter(ScribeConverter)` | type | inline converter instance owns the member's bytes |
| `withConverterName(String)` | type | converter resolved from the named registry at write time |
| `withCollection(CollectionKind)` | type | `Array` vs `List` plan kind (layout hash only) |
| `withBits(offset, width)` | field | bit-field packing (see [Bit fields](#bit-fields)) |
| `withCountFrom(sourceField)` | field | element/byte count taken from another member |
| `withWhen(condition)` | field | member present only when the condition holds |
| `withOptional(true)` | field | trailing member that may be absent at end of input |
| `withPadAfter(n)` | field | `n` zero bytes after the member |

`TypeOptions` also exposes its parts as public final fields (`kind`,
`scalar`, `enumDef`, `modelDef`, `unionDef`, `element`) for introspection
by schema tooling.

### Integer formats

`IntFormat` selects the encoding per member (`TypeOptions…withFormat`):

| Format | Meaning |
|---|---|
| `Default` | the fixed width implied by the scalar type |
| `UInt24` / `Int24` | 3-byte unsigned / two's-complement signed |
| `UInt48` / `Int48` | 6-byte unsigned / signed |
| `VarUInt32` | unsigned LEB128-style varint |
| `VarInt32` | .NET seven-bit-encoded int32 (two's-complement bits, LEB128) |
| `SevenBit` | alias of `VarInt32` (the .NET `BinaryWriter` spelling) |

```Java
new FieldDef("C", 2, TypeOptions.scalar(ScalarType.UInt32).withFormat(IntFormat.VarUInt32))
new FieldDef("D", 3, TypeOptions.scalar(ScalarType.Int32).withFormat(IntFormat.Int24))
```

Formats apply to integral scalars and to enum underlyings. The typed
(model) path range-checks values against the format; the direct
`WireWriter` 24/48-bit methods truncate.

### Length framing, fixed size and padding

Strings, blobs and collections are framed with a `ScribeLengthPrefix`:

| Prefix | Wire form |
|---|---|
| `VarUInt32` | varint byte/element count — the default |
| `U8` | one byte (max 255) |
| `U16` | two bytes in the member endian (max 65,535) |
| `U32` | four bytes in the member endian |
| `None` | no prefix — only meaningful with `fixedLength`, or to end of input |

```Java
new FieldDef("Words", 1, TypeOptions.array(TypeOptions.string()).withPrefix(ScribeLengthPrefix.U16))
new FieldDef("Tag", 2, TypeOptions.bytes().withFixedLength(4))     // exactly 4 bytes, no prefix
new FieldDef("Check", 3, TypeOptions.scalar(ScalarType.UInt16)).withPadAfter(2))
```

- `withFixedLength(n)` on `bytes`/`string` fixes the byte count (writers
  must supply exactly `n` bytes; strings are encoded then measured);
  on a collection it fixes the element count. Fixed-length *strings*
  are cut at the first NUL on read — or use the whole payload when there
  is none (the .NET-correct behavior; the TypeScript/Go ports have a
  historical quirk returning `""` there). Fixed-length `bytes` are
  returned verbatim, NULs included.
- `withPadAfter(n)` writes `n` zero bytes after the member and skips
  them on read.
- Declared lengths are checked against the safety caps on read (see
  [Safety limits](#safety-limits)); a prefix that lies about the
  remaining input fails as truncated/format, never as an over-read.

### Bit fields

Members sharing one `order` with `withBits(offset, width)` pack into a
single unit (8/16/32/64 bits, inferred from the widest member):

```Java
ModelDef bits = ScribeModel.defineModel(new ModelDef("GoldenBits",
        new FieldDef("Kind", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(0, 2),
        new FieldDef("Flags", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(2, 3)));
// row("Kind", 3, "Flags", 5) -> one byte: Kind in bits 0..1, Flags in bits 2..4
```

Bit fields must not mix with whole members at the same order, must not
overlap, and must fit the unit — `defineModel` enforces all three. Signed
reads sign-extend; writes mask (together with the typed range checks).
`Layout.dumpLayout` describes a group as e.g. `bits 2+3 of 8 (Little)`.

### Counts from another field

`withCountFrom("Length")` takes a string/bytes/collection member's count
from an earlier integer member instead of a length prefix:

```Java
ModelDef framing = ScribeModel.defineModel(new ModelDef("GoldenFraming",
        new FieldDef("Length", 0, TypeOptions.scalar(ScalarType.UInt32)),
        new FieldDef("Payload", 1, TypeOptions.bytes()).withCountFrom("Length"),
        new FieldDef("Tag", 2, TypeOptions.bytes().withFixedLength(4)),
        new FieldDef("Check", 3, TypeOptions.scalar(ScalarType.UInt16)).withPadAfter(2)));
```

The writer verifies the actual count matches the source member and
throws `ScribeFormatException` (message contains `CountFrom`) when it
does not — a lying count is a bug, not a silent truncation. The reader
reads exactly that many bytes/elements, capped by the safety limits.

### Conditional members with `when`

`withWhen("…")` makes a member present only when a condition on an
earlier member holds. Supported forms: a bare member name (`"Armed"`,
truthy), and `Member == literal` / `Member != literal` where the literal
is a boolean (`true`/`false`), an integer (decimal or `0x…` hex, optionally
negative), or an enum member name (`"Mode == On"`):

```Java
ModelDef whenModel = ScribeModel.defineModel(new ModelDef("GoldenWhen",
        new FieldDef("Armed", 0, TypeOptions.scalar(ScalarType.Bool)),
        new FieldDef("Yield", 1, TypeOptions.scalar(ScalarType.Int32)).withWhen("Armed")));
// Armed=false: only the bool is on the wire; the row still reads back Yield = 0.
```

When the condition is false the member writes nothing (any row value is
ignored) and reads back as the type default. `WhenCondition.parseWhen(field, model)`
and `WhenCondition.evaluateWhen(condition, row)` expose the machinery;
`canonicalWhen` renders the normalized spelling used in layout hashes.

### Protocol versioning with `optional`

Trailing `withOptional(true)` members may be absent at the end of the
input — old peers simply stop early:

```Java
ModelDef versioned = ScribeModel.defineModel(new ModelDef("GoldenOptional",
        new FieldDef("Name", 0, TypeOptions.string()),
        new FieldDef("Level", 1, TypeOptions.scalar(ScalarType.Int32)).withOptional(true)));
// "Z" + 7 on the wire reads Level = 7; just "Z" reads Level = 0 (the default).
```

Optional members must be trailing (all following members must also be
optional); a non-trailing optional is rejected by `defineModel`. On read,
an absent optional member yields its type default. In the JSON
projection, an optional member at its default is omitted (see
[JSON projection](#json-projection)).

### Polymorphism with unions

A `UnionDef` is a named set of tagged model cases:

```Java
ModelDef circle = ScribeModel.defineModel(new ModelDef("Circle",
        new FieldDef("Radius", 0, TypeOptions.scalar(ScalarType.Float64))));
ModelDef label = ScribeModel.defineModel(new ModelDef("Label",
        new FieldDef("Text", 0, TypeOptions.string())));
UnionDef shape = new UnionDef("Shape");
shape.addCase(1, circle);
shape.addCase(2, label);

ModelDef drawing = ScribeModel.defineModel(new ModelDef("Drawing",
        new FieldDef("Shape", 0, TypeOptions.union(shape))));
byte[] bytes = ScribeModel.serialize(drawing, Typed.row("Shape", new UnionValue(2, Typed.row("Text", "hi"))));
UnionValue back = (UnionValue) ScribeModel.deserialize(drawing, bytes).get("Shape");
```

The tag is a varint; the case row follows. Reading an unknown tag throws
`ScribeFormatException` ("Unknown union tag 9 …"). `UnionValue` exposes
`tag` and `row` (with value equality). `UnionDef` also offers
`caseModel(tag)` and `sortedTags()`; `Unions.tagOf(value)` / `rowOf(value)`
/ `unionValue(tag, row)` are small accessors over model and standalone
values. Union roots serialize through `Typed.writeTyped`/`readTyped`
directly, through a member, or through the JSON union forms.

### Protocol handshake with layouts

`Layout` computes the FNV-1a fingerprint of everything that affects the
wire bytes — member names, orders, types, formats, prefixes, encodings,
bit groups, `countFrom`/`when`/`optional`, converter identities, union
tags — identically in every port:

```Java
ModelDef bits = new ModelDef("StreamScribe.Tests.Serialization.GoldenBits",
        new FieldDef("Kind", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(0, 2),
        new FieldDef("Flags", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(2, 3));
String hash = Layout.layoutHash(LayoutTarget.ofModel(bits));   // "563edc108ec328cd"
Layout.ensureCompatible(LayoutTarget.ofModel(bits), remoteHash); // throws ScribeHandshakeException on mismatch
String dump = Layout.dumpLayout(LayoutTarget.ofModel(bits));     // human-readable layout
```

- `layoutHash(target)` and `fingerprint(target)` return the same
  16-hex-digit string; `ensureCompatible(target, remote)` throws
  `ScribeHandshakeException` when the peer's hash differs.
- Targets wrap either root: `LayoutTarget.ofModel(model)` or
  `LayoutTarget.ofUnion(union)` — the same targets feed JSON, schema
  export, baselines and inspection.
- All six .NET golden layout hashes reproduce exactly (the test asserts
  them). Hash parity with .NET holds when model/enum names are the .NET
  full type names and scalar members carry the CLR spellings — the hash
  is over names+layout, so a Merkle-style rename is (correctly) a
  mismatch.
- `CollectionKind.List` vs `Array` changes the hash (they are different
  .NET plan kinds) even though the bytes are identical.

### String encodings

`ScribeTextEncoding` selects the member text encoding (default UTF-8):

| Encoding | On the wire | Notes (this port) |
|---|---|---|
| `Utf8` | UTF-8 bytes | strict decode — invalid payloads throw `ScribeFormatException` |
| `Ascii` | masked bytes | encode masks the UTF-8 bytes to 7 bits (matching the other non-.NET ports; .NET substitutes `?`); decode yields each byte as a char |
| `Latin1` | ISO-8859-1 bytes | code points 0–255 map to single bytes; higher code points mask to their low byte on encode |
| `Utf16Le` / `Utf16Be` | UTF-16 code units in the member endian | surrogate pairs preserved; lone surrogates decode to U+FFFD; odd byte counts throw |

```Java
new FieldDef("Label", 1, TypeOptions.string()
        .withPrefix(ScribeLengthPrefix.U16).withEncoding(ScribeTextEncoding.Latin1))
```

`TextCodec.encodeString(s, encoding, endian)` /
`decodeString(bytes, encoding, endian)` are the standalone helpers.
The encoding only matters with an explicit or default length prefix —
fixed-length strings decode their fixed payload with the same rules.

### Custom converters

A `ScribeConverter` owns a member's bytes completely (WIRE-SPEC §11). It
must be deterministic; layout hashing uses its `name()`:

```Java
public final class AddOneConverter implements ScribeConverter {
    @Override public String name() { return "test-suite/add-one"; }

    @Override public void write(WireWriter writer, Object value, ConverterContext ctx) {
        Long v = Primitives.valueToLong(value);
        writer.writeU32((v == null ? 0 : v.longValue()) + 1, Endian.Little);
    }

    @Override public Object read(WireReader reader, ConverterContext ctx) {
        return Long.valueOf(reader.readU32(Endian.Little) - 1);
    }
}
```

Attach it inline — `TypeOptions…withConverter(new AddOneConverter())` —
or register it once process-wide and reference it by name:

```Java
ScribeConverters.register("test-suite/add-one", new AddOneConverter(), "int32"); // optional type pin
new FieldDef("Offset", 1, TypeOptions.scalar(ScalarType.Int32)
        .withConverterName("test-suite/add-one"))
```

Registry rules: names are case-sensitive and process-wide; registering
the same name twice throws; a pinned converter (`"int32"`) used on a
different member type is rejected; an unknown name fails at first use
with "unknown inline converter". Registration must happen before first
use; there is no unregister (`clearNamedForTests()` exists only so test
suites can isolate cases). `ConverterContext` carries the member
`endian` and the `ScribeOptions` caps. `Primitives` offers the shared
value coercions (`valueToLong`, `valueToBigInteger`, `valueToDouble`,
`valueToBool`) converter authors typically need.

Built-in converters:

- **CRC-32** — `ScribeConverters.crc32Converter()`: IEEE CRC32 of all preceding
  bytes in the current buffer, stored as uint32 in the member endian;
  reads verify and throw `ScribeFormatException` ("CRC32 mismatch: …").
- **LZ4 block** — `ScribeConverters.lz4Converter()` /
  `new ScribeConverters.Lz4Converter(maxArrayLength)`: for `bytes` members.
  Wire form: VarUInt32 original length + VarUInt32 compressed length +
  raw LZ4 block (empty payload = two zero varints). The codec
  (`Lz4.encodeLz4Block` / `decodeLz4Block`) is implemented in this jar.
- **Brotli** — `Brotli.makeBrotliConverter(maxArrayLength, codec)`. The
  JDK has no Brotli, so the codec is injected:

```Java
public interface BrotliCodec {
    byte[] compress(byte[] data);
    byte[] decompress(byte[] data, int maxOutput);
}
ScribeConverter brotli = Brotli.makeBrotliConverter(1_000_000, myCodec);
```

Pass `null` for no codec: writes of non-empty payloads then fail with a
clear "Brotli codec unavailable" `ScribeFormatException` (an empty
payload still round-trips as a zero length prefix without a codec).
Wire form, identical to .NET's `ScribeBrotliConverter`: VarUInt32
compressed length + raw stream. The converter class is
`Brotli.BrotliConverter` with public `maxArrayLength` and `codec` fields.

### Serializing into existing streams

For embedding a model in a larger buffer, skip the standalone
`serialize`/`deserialize` pair:

```Java
WireWriter w = new WireWriter();
ScribeModel.writeObject(w, packet, row);              // or writeObject(w, packet, row, options)
w.writeU8(0xaa);                                      // keep writing past the model
byte[] bytes = w.toBytes();

WireReader r = new WireReader(bytes);
Map<String, Object> back = ScribeModel.readObject(r, packet);  // cursor left after the model
```

Variants: `ScribeModel.serialize(model, row)` /
`deserialize(model, bytes)` (whole-buffer forms),
`serializeWithOptions` / `deserializeWithOptions` (explicit
`ScribeOptions`), `writeModel(writer, model, row, ctx)` /
`readModel(reader, model, ctx)` (the `CodecContext` forms the stream
classes use internally), and `serializedSize(model, row)`.
`MutableStream.writeModel` / `readModel` / `writeObjectAtCursor` and
`ImmutableStream.readModel` do the same at a stream cursor.

### ScribeFraming a message stream

`ScribeFraming` wraps payloads as `[length-prefix][payload]` frames. The Java
API is **buffer-oriented** (like the Rust port): frames are byte strings,
read back from a `byte[]` at an offset — there is no async/stream framing
in this port; the bytes on the wire are identical.

```Java
ScribeFramingOptions opts = ScribeFramingOptions.defaults();
byte[] f1 = ScribeFraming.writeMessageFrame(new byte[] { 1, 2, 3 }, opts);
byte[] f2 = ScribeFraming.writeMessageFrame("second".getBytes(StandardCharsets.UTF_8), opts);
// concatenate, then walk frames with readMessageFrame:
int offset = 0;
while (offset < both.length) {
    ScribeFraming.ReadResult r = ScribeFraming.readMessageFrame(both, offset, opts);
    byte[] payload = r.payload;        // decompressed when LZ4 is configured
    offset = r.nextOffset;
}
byte[] framed = ScribeFraming.writeMessage(packet, row, opts);   // model convenience
Map<String, Object> back = ScribeFraming.readMessage(packet, framed, opts);
```

- Defaults: 4-byte little-endian length prefix (`ScribeFrameLengthPrefix.U32`),
  no compression, `maxPayload` 1,000,000. Fluent builders:
  `ScribeFramingOptions.defaults().withPrefix(ScribeFrameLengthPrefix.U16)
  .withEndian(Endian.Big).withCompression(ScribeFrameCompression.Lz4)
  .withMaxPayload(n)` (fields are also public and mutable).
- Prefix widths: `U8` (max payload 255), `U16` (65,535), `U32`.
  Writing a payload the prefix cannot declare throws
  `ScribeFormatException`; reading a truncated frame throws
  `ScribeTruncatedInputException`.
- `ScribeFrameCompression.Lz4` wraps each payload as VarUInt32 original length
  + VarUInt32 compressed length + LZ4 block inside the frame;
  `ScribeFraming.compressFramePayload` / `decompressFramePayload` are public
  for standalone use (empty payload compresses to bytes `{0, 0}`).
- `ScribeFraming.scanFrames(bytes, opts)` returns `List<ScribeFrameInfo>`
  (`index`, `offset`, `payloadLength`, `payloadOffset`, `totalLength`,
  `complete`) for transports that need an inventory without
  materializing payloads.

### Tagged envelopes (opt-in)

Tagged envelopes carry independently-versioned `tag + length + payload`
fields, strictly increasing by tag — the opt-in evolution path when you
cannot use trailing `optional` members:

```Java
byte[] bytes = ScribeFraming.writeTagged(Arrays.asList(
        new ScribeTaggedField(7, new byte[] { 9 }),
        new ScribeTaggedField(1, new byte[] { 1, 2 })));     // written in tag order: 1, then 7
List<ScribeTaggedField> fields = ScribeFraming.readAllFields(bytes, new TaggedOptions());
byte[] rewritten = ScribeFraming.writeAllFields(fields, new TaggedOptions());  // unknown fields preserved
List<ScribeTaggedFieldInfo> scan = ScribeFraming.scanTaggedFields(bytes);            // inventory without payloads copies
```

Tag 0 is reserved and rejected on write and read; `TaggedOptions`
accepts additional reserved tags (`new TaggedOptions(List.of(3))`) and
its `maxMessageLength` field. `readAllFields` → edit the list →
`writeAllFields` is the unknown-field preservation round-trip: fields
you do not recognize survive verbatim, in wire order. Writes must be
strictly increasing and non-empty — duplicates, disorder and empty lists
throw `ScribeFormatException`. `ScribeTaggedField` is just `tag` + `payload`.

### Safety limits

`ScribeOptions` carries the two caps every read path enforces:

```Java
ScribeOptions opts = ScribeOptions.defaults();          // maxArrayLength 1,000,000, maxDepth 64
ScribeOptions strict = new ScribeOptions(10_000, 32);
Map<String, Object> back = ScribeModel.deserializeWithOptions(packet, bytes, strict);
```

- `maxArrayLength` (default `DEFAULT_MAX_ARRAY_LENGTH = 1_000_000`) caps
  every length-prefixed read — strings, blobs, collections — plus LZ4
  and Brotli decompression, frame payloads, and tagged messages. A
  declared length above the cap is a `ScribeFormatException`, never an
  allocation attempt.
- `maxDepth` (default `DEFAULT_MAX_DEPTH = 64`) caps nested
  model/collection recursion, so a cyclic or maliciously deep payload
  fails fast instead of overflowing the JVM stack.
- `WireReader(bytes, maxArrayLength)` applies the same cap to the direct
  API. Truncated and corrupted inputs always fail with the typed
  exceptions below — the golden suite fuzzes every truncation and every
  single-byte corruption of the G1–G4 vectors and asserts no other
  exception type escapes.

### Diagnostics: baselines and inspection

`ScribeDebug` mirrors .NET's `ScribeDebug`:

```Java
List<LayoutTarget> roots = Arrays.asList(LayoutTarget.ofModel(doc), LayoutTarget.ofUnion(shape));
String baseline = ScribeDebug.dumpBaseline(roots);
ScribeDebug.verifyBaseline(baseline, roots);            // throws ScribeFormatException with a diff message
boolean same = ScribeDebug.baselinesMatch(baseline, regenerated);
String dump = ScribeDebug.inspect(target, bytes);       // annotated hex-dump text
List<ScribeInspectEntry> rows = ScribeDebug.inspectEntries(target, bytes);
```

Baseline text format (stable across the family):

```text
# StreamScribe wire baseline v1. Lines: 'Type.Member: Order' and 'Type#tag: Case'.
# Regenerate with ScribeDebug.DumpBaseline() only for intentional protocol changes and review the diff.
BaselineCircle.Radius: 0
BaselineDoc.Title: 0
BaselineDoc.Shape: 1
BaselineDoc.Count: 2
BaselineDoc.Note: 3
BaselineShape#1: BaselineCircle
BaselineShape#2: BaselineSquare
BaselineSquare.Side: 0
```

`verifyBaseline` detects removed members ("was removed"), moved members
("moved from order"), new required members ("new and required") and
changed union case sets ("changed case set") — but adding a trailing
`optional` member passes, which is exactly the evolution policy.
`baselinesMatch` compares order-insensitively and returns `boolean`;
malformed baseline text throws `ScribeFormatException` in both.

`inspect` decodes member by member with byte spans, e.g.
`.A : Int32 (Little) = 16909060`, `.E : string (Utf8, prefix VarUInt32) = "Hi"`,
`F : Boolean (Little) = True`, with markers such as
`.Yield : <absent: When 'Armed' was not true>`, `.Level : <absent: end of input>`,
`<truncated: …>` for short input and `trailing N byte(s) ignored` for
extra bytes. `inspectEntries` returns the same walk structured, as
`ScribeInspectEntry(offset, endOffset, path, description, preview, isMarker)`
rows (markers use offset `-1`). Both have
`…WithOptions(target, bytes, ScribeOptions)` forms.

### JSON projection

`ScribeJson` projects models/unions to and from JSON text (hand-written
parser/serializer in this jar; numbers keep their raw token on parse):

```Java
LayoutTarget target = LayoutTarget.ofModel(outer);
String json = ScribeJson.serializeJson(target, row);            // compact by default
ScribeJson.JsonSerializeOptions prettyOpts = new ScribeJson.JsonSerializeOptions();
prettyOpts.indented = true;
String pretty = ScribeJson.serializeJsonWithOptions(target, row, prettyOpts);
Object backObj = ScribeJson.deserializeJson(target, json);       // a Map<String, Object> row
String unionJson = ScribeJson.serializeJsonUnion(signal, new UnionValue(1, Typed.row("Seq", 9)));
Object unionBack = ScribeJson.deserializeJsonUnion(signal, unionJson);   // a UnionValue
ScribeJson.JsonValue parsed = ScribeJson.JsonValue.parse(json);          // low-level access
```

Rules, identical across the family:

- Member names become property names in declaration order; `bytes` are
  base64; enums are numbers; `guid`/`datetime`/`timespan`/
  `datetimeoffset`/`char` are strings; unions are
  `{"tag": "<CaseName>", "value": {...}}`.
- `when`-gated members are omitted when the condition is false;
  `optional` members are omitted at their type default and default when
  absent; unknown properties are ignored on read.
- Non-finite floats, integers/decimals beyond the safe range (±2^53),
  and converter members throw `ScribeFormatException` in **both**
  directions — there is no JSON form for a converter-owned member.
- **Java divergence:** a JSON `float16` member reads back as a `Float16`
  wrapper; the other ports return a widened number.

`JsonValue` (`Kind` = `Null`, `Bool`, `Number`, `Str`, `Array`,
`Object`) with `parse`, `toCompact()`, `toIndented()`, `get(key)`,
`quoteJsonString`, `bytesToBase64` and `base64ToBytes` is public for
callers that need raw JSON handling.

### Schema IDL

`ScribeIdl.parseIdl(text)` parses the shared `.scribe` grammar into a
`ScribeIdl.Document` (`models`, `enums`, `unions`, each in source order):

```Java
ScribeIdl.Document doc = ScribeIdl.parseIdl(
        "# comment\n"
        + "enum Color : byte { Red = 1, Blue = 2 }\n"
        + "model Inner { 0: string note; 1: float score }\n"
        + "model Ping { 0: int32 seq }\n"
        + "union Signal { 1: Ping }\n"
        + "model Outer {\n"
        + "  0: int32 id\n"
        + "  1: Color kind\n"
        + "  2: bytes blob\n"
        + "  3: Inner inner\n"
        + "  4: Signal signal\n"
        + "  5: list<int32> values\n"
        + "  6: bool armed\n"
        + "  7: uint32 flags (bitOffset=0, bitWidth=3)\n"
        + "  7: uint32 mode (bitOffset=3, bitWidth=5)\n"
        + "  8: int32 extra (when=\"armed == true\")\n"
        + "  9: string tail (optional)\n"
        + "}\n");
ModelDef outer = doc.models.stream().filter(m -> m.name.equals("Outer")).findFirst().orElseThrow();
ModelDef defined = ScribeModel.defineModel(outer);
```

Grammar notes: `enum Name : underlying { A = 1, … }`,
`model Name { order: type name (options); … }`,
`union Name { tag: CaseModel; … }`. Semicolons are optional; `#` starts a
line comment. Field types are the scalar wire names (plus `float`,
`double`, `half` aliases), `string`, `bytes`, `guid`, `datetime`,
`timespan`, `datetimeoffset`, `decimal`, a declared enum/model/union
name, `T[]` for arrays or `list<T>` for lists (`bytes` may not be a
collection element). Options mirror `FieldDef`/`TypeOptions`:
`format`, `endian`, `prefix`, `encoding`, `fixedLength`, `countFrom`,
`when` (quoted), `optional`, `padAfter`, `bitOffset`, `bitWidth`.
Model/union cross-references (including forward references and ordinary
recursion) are resolved by bounded iteration. Every failure is a
`ScribeFormatException` carrying the line number (`IDL line N: …`) —
unknown types, unknown options and duplicate orders included. Parsed
definitions feed the same `defineModel`/serialize/export paths as
hand-built ones.

### Exporting schemas

`ScribeSchema` mirrors .NET `ScribeSchema`; every function takes a
`LayoutTarget` (model or union root), emits nested types first
(collected transitively, in the same order as the other ports), and is
byte-identical to the .NET outputs:

```Java
LayoutTarget order = LayoutTarget.ofModel(schemaOrder);
String jsonSchema = ScribeSchema.toJsonSchema(order);
String ts  = ScribeSchema.toTypeScript(order);
String py  = ScribeSchema.toPython(order);
String go  = ScribeSchema.toGo(order);
String rs  = ScribeSchema.toRust(order);
String dart = ScribeSchema.toDart(order);
String kt  = ScribeSchema.toKotlin(order);
String cs  = ScribeSchema.toCSharp(order);   // [ScribeField(...)] attributes + [ScribeUnionCase] on unions
String proto = ScribeSchema.toProto(order);
String tsModel = ScribeSchema.toTypeScriptModel(order);  // annotated defineModel(...)
String pyModel = ScribeSchema.toPythonModel(order);      // annotated @scribe_model classes
String goModel = ScribeSchema.toGoModel(order);          // annotated scribe struct tags
```

Plain DTO exports (JSON Schema, TypeScript/Python/Go/Rust/Dart/Kotlin
types, C# attribute classes, proto3) describe the JSON projection /
field layout. The annotated forms (`toTypeScriptModel`, `toPythonModel`,
`toGoModel`, and the C# attributes) additionally carry the wire options
— `countFrom`, `when`, `optional`, `format`, `prefix`, `encoding` —
so generated code in those languages speaks the same protocol. This jar
exports *to* those languages; it does not generate Java code.

### Error handling

Everything is unchecked. `ScribeSerializationException extends RuntimeException` is
the common base; catch it to catch all StreamScribe failures, or the
specific subclass:

| Exception | When |
|---|---|
| `ScribeFormatException` | malformed data: bad prefixes, CRC mismatch, `countFrom` mismatch, unknown union tag, cap breaches, invalid schema definitions, IDL errors, JSON projection rejections |
| `ScribeTruncatedInputException` | input ended before a complete value could be read (short buffers, truncated frames, truncated golden vectors). **Not** a subclass of `ScribeFormatException` — catch both |
| `ScribeHandshakeException` | `Layout.ensureCompatible` fingerprint mismatch |
| `PointerOverflowException` | reader cursor moved outside the buffer |
| `ContextNullException` | `StreamBuilder` slot already consumed or never set |

Schema-definition problems are detected at `defineModel` time (and in
the named-converter registry at registration/use time), so a broken
model fails before it ever sees bytes. Malformed *bytes* never produce
partial rows: reads throw rather than returning half-decoded maps.

## Runtime values

A model instance is a `Map<String, Object>` row. Readers produce these
canonical Java forms by wire type:

| Wire type | Java value |
|---|---|
| `bool` | `Boolean` |
| `byte`, `sbyte` | `Byte` |
| `int16` | `Short` |
| `uint16`, `int32` | `Integer` |
| `char` | `Character` |
| `uint32`, `int64` | `Long` |
| `uint64` | `BigInteger` |
| `float16` | `Float16` (raw-bits wrapper: `new Float16(bits)`, `toFloat()`) |
| `float32` / `float64` | `Float` / `Double` |
| `string` | `String` |
| `bytes` | `byte[]` |
| `guid` | `ScribeGuid` (`ScribeGuid.parse("…")` for text; .NET mixed-endian byte order) |
| `decimal` | `java.math.BigDecimal` |
| `datetime` / `timespan` | `Long` (100ns ticks since 0001-01-01; see `Times` for text/ISO helpers) |
| `datetimeoffset` | `ScribeDateTimeOffset` (`utcTicks` + `offsetMinutes`) |
| `enum` | the underlying integral value (`Byte`, `Short`, `Integer`, `Long` or `BigInteger`, by the declared underlying type) |
| `array` / `list<E>` | `List` |
| nested model | nested row `Map<String, Object>` |
| `union` | `UnionValue(tag, row)` |
| `custom` | whatever the converter returns (see [Custom converters](#custom-converters)) |

Writers are lenient the other way, matching the other ports: any integral
`Number` where it fits (`Integer`, `Long`, `BigInteger`, …), a `String`
for GUID members, integral (or `BigDecimal`) values for decimals, a
`Float16` or a floating value for `float16` members, and `List` or
`Object[]` for collections. A `null` string/bytes/collection value writes
as empty. Length prefixes, endianness, integer formats (varint, 24/48-bit,
seven-bit), text encodings (UTF-8/ASCII/Latin-1/UTF-16), bit-field
packing, `countFrom`, `when` conditions, trailing `optional` members,
`padAfter`, fixed-length members, custom/named converters, unions,
message framing (configurable prefix/endian, optional per-frame LZ4), and
tagged envelopes with unknown-field preservation are all supported —
see [Defining models with your classes](#defining-models-with-your-classes).

All failures are reported as unchecked exceptions (no `throws` clauses
anywhere): `ScribeFormatException` (malformed data),
`ScribeTruncatedInputException` (input ended early),
`ScribeHandshakeException` (layout-hash mismatch),
`PointerOverflowException` and `ContextNullException` — all under the
common base `ScribeSerializationException`, itself a `RuntimeException`. See
[Error handling](#error-handling).

## Direct stream operations (no models)

`WireWriter`/`WireReader` give the low-level append/cursor surface (every
primitive write/read, varints, length prefixes, GUID/datetime/decimal
helpers, `crc32()`/`crc32c()`). `MutableStream` is the one-cursor
overwrite-at-cursor stream, `ImmutableStream` the read-only copy, and
`StreamBuilder` the consume-once factory — mirroring the .NET
`IMutableStream`/`IImmutableStream`/`IStreamBuilder` layer. Bit-packing
helpers, bitwise helpers, `InteractivePointer`, and chunk partitioning
round out the low-level surface.

### Two-object style: `WireWriter` / `WireReader`

```Java
WireWriter w = new WireWriter();
w.writeU32(0x01020304L, Endian.Little);
w.writeU16(0x0506, Endian.Big);
w.writeVarUint32(300);
w.writeVarInt32(-1);
w.writeStringU8("hi");
w.writeF64(1.5, Endian.Little);

WireReader r = new WireReader(w.toBytes());
r.readU32(Endian.Little);          // 0x01020304 (long)
r.readU16(Endian.Big);             // 0x0506
r.readVarUint32();                 // 300
r.readVarInt32();                  // -1
r.readStringU8();                  // "hi"
r.readF64(Endian.Little);          // 1.5
r.atEnd();                         // true
```

- **Writer**: `writeBytes`, `writeU8`/`writeI8`, `writeBool`,
  `writeU16`/`writeI16`, `writeU32`/`writeI32`, `writeU64`/`writeI64`,
  `writeF32`/`writeF64`, `writeF16(value, endian)` and
  `writeF16Bits(bits, endian)`, `writeChar(codeUnit, endian)`,
  `writeUint24`/`writeInt24`, `writeUint48`/`writeInt48`,
  `writeVarUint32`/`writeVarUint64`, `writeVarInt32`/`writeVarInt64`,
  `writeU16Native`/`writeU32Native`/`writeU64Native`/`writeI32Native`/
  `writeI64Native` (byte order of the running JVM), `writeLengthPrefix`,
  `writeGuid(ScribeGuid)`, `writeDecimal(BigDecimal)`,
  `writeDateTimeTicks(ticks, endian)`,
  `writeDateTimeOffset(dto, endian)`,
  `writeString(s, encoding, prefix, endian)` and
  `writeBlob(bytes, prefix, endian)`,
  `writeStringU8`/`writeStringU16`/`writeStringU32`, `writePadding(count)`,
  `crc32()`/`crc32c()` over the bytes written so far, and `position()`,
  `isEmpty()`, `toBytes()`, `clear()`. Multi-byte writers take an
  explicit `Endian` (there are no implicit defaults in the direct API).
- **Reader**: the matching `read*` methods, plus `readLengthPrefix`,
  `readGuid`, `readDecimal`, `readDateTimeTicks`,
  `readDateTimeOffset`, `readString(encoding, prefix, endian)`,
  `readBlob(prefix, endian)`, `readStringU8`/`readStringU16`/
  `readStringU32`, `readF16(endian)` (returns a `float`) and
  `readF16Bits(endian)` (returns the raw `short` bits), `readBytes(count)`,
  `readExactlyInto(dest)`, `byteAt(i)`, `remainingBytes()`, `toBytes()`
  (a copy of the whole buffer), and `crc32()`/`crc32c()` over the whole
  buffer. `position()`, `setPosition(int)`, `moveBy(delta)`, `length()`,
  `isEmpty()`, `remaining()`, `atEnd()`, `skip(count)` and
  `align(alignment)` manage the cursor.
- **Bounds and try-reads**: `new WireReader(bytes)` /
  `new WireReader(bytes, maxArrayLength)` caps length-prefixed reads
  (default 1,000,000, as in .NET); `setMaxArrayLength` /
  `getMaxArrayLength` adjust it. `tryReadU8()` and `tryReadBytes(count)`
  are atomic: they return `null` and do not advance the cursor when too
  few bytes remain. Reading past the end throws
  `ScribeTruncatedInputException`; moving the cursor outside the buffer
  throws `PointerOverflowException`.

Two varint facts worth knowing (both golden-tested): `writeVarInt32(-1)`
is the five bytes `FF FF FF FF 0F` — .NET's seven-bit encoding writes the
two's-complement bits. And the direct `WireWriter` truncates 24/48-bit
values to width; range checks live in the typed model path.

### One-object style: `MutableStream` / `ImmutableStream` / `StreamBuilder`

```Java
MutableStream stream = new MutableStream();
stream.writeBytes(new byte[] { 1, 2, 3 });
stream.setPosition(0);
byte[] head = stream.readBytes(2);                    // cursor advances while reading
stream.writeObjectAtCursor(player, row);              // overwrite at the cursor (no insert)
byte[] all = stream.toBytes();
MutableStream copy = stream.cloneStream();            // independent copy (buffer + cursor)
copy.fillWith(0xee);                                  // replace every byte; cursor parks at end

ImmutableStream sealed = new ImmutableStream(all);    // read-only copy of the bytes
Map<String, Object> back = sealed.readModel(player);
```

- `MutableStream()` / `MutableStream.fromBytes(bytes)` carry one cursor:
  writes overwrite at the cursor and extend at the end (zero-filling any
  gap past the end), reads advance the cursor. `writeModel(model, row)`
  and `writeModel(model, row, options)` serialize into a scratch writer
  first, then splice at the cursor — so CRC-converter fields see only the
  model's own preceding bytes, as in the other ports.
  `readModel(model)` / `readModel(model, options)` and `readBytes(count)`
  read from the cursor. `position()`, `setPosition(int)`, `length()`,
  `isEmpty()`, `remaining()`, `toBytes()` (whole buffer copy), `slice()`
  (unconsumed tail copy), `cloneStream()`, `fillWith(value)`, and
  `crc32()`/`crc32c()` over the whole buffer complete the surface.
- `ImmutableStream(byte[])` owns a copy of the bytes. `reader()` exposes
  the underlying `WireReader` (cursor shared), `position()`, `length()`,
  `isEmpty()`, `slice()` (unconsumed tail), and `readModel(model)` /
  `readModel(model, options)` read rows from the cursor.
- `StreamBuilder` is consume-once: `withMutable(stream)` /
  `withImmutable(stream)` supply the slots, `buildMutableStream()` /
  `buildImmutableStream()` return each slot exactly once — a second
  build, or a build of a slot that was never set, throws
  `ContextNullException`. Static factories: `StreamBuilder.getInstance()`,
  `createStreamBuilder()`, `createMutableStream()` and
  `createImmutableStream(bytes)`.

### Endianness

```Java
Endian.Little               // the wire default
Endian.Big
Endian.Little.flipped()     // Big
Endian.parse("little")      // also "LE"/"be"/…; null for unknown input
endian.wireName()           // "little" / "big"
endian.isLittle()
```

Members default to little-endian. A member overrides with
`TypeOptions…​.withEndian(Endian.Big)`; a whole model overrides with
`ModelDef.withDefaultEndian(Endian.Big)` (and
`withDefaultLengthPrefix(...)` for the string/bytes/collection prefix).
The direct `WireWriter`/`WireReader` methods take the `Endian`
explicitly, plus `…Native` forms for the JVM's own byte order (useful
only for same-machine scratch use — native order is not a wire format).

### Checksums

```Java
long crc = Crc32.crc32("123456789".getBytes(StandardCharsets.UTF_8));   // 0xcbf43926
long crcC = Crc32.crc32c("123456789".getBytes(StandardCharsets.UTF_8)); // 0xe3069283
```

- `Crc32.crc32(byte[])` is IEEE CRC-32; `Crc32.crc32c(byte[])` is
  Castagnoli CRC-32C. Both are dependency-free implementations in this jar.
- `WireWriter.crc32()` / `crc32c()` cover the bytes written so far;
  `WireReader.crc32()` / `crc32c()` and `MutableStream.crc32()` /
  `crc32c()` cover the whole buffer.
- For a checksum *member* inside a model (stored in the stream, verified
  on read), use the CRC32 converter — see
  [Custom converters](#custom-converters).

### Bit packing and bitwise helpers

`BitPack` works on 32/64-bit words, LSB-first, mirroring .NET `BitPack`:

```Java
int packed = BitPack.packU32(new int[][] { { 0, 2, 3 }, { 2, 3, 5 } }); // fields at offsets 0 and 2
int kind = BitPack.getBits(packed, 0, 2);
int flags = BitPack.getBits(packed, 2, 3);
int updated = BitPack.setBits(packed, 2, 3, 6);        // value is masked to the field width
int signed = BitPack.getSignedBits(packed, 0, 2);      // sign-extended read
int[] fields = BitPack.unpackU32(packed, new int[] { 2, 3 });
```

`packU32(int[][])` / `packU64(long[][])` take `{offset, width, value}`
triples; `unpackU32(raw, widths)` / `unpackU64(raw, widths)` split a word
back by widths. `maskU32(count)` / `maskU64(count)` give the low-bit
masks (counts ≥ word size wrap to all-ones, like .NET). Offsets/widths
that exceed the word throw `ScribeFormatException`. **Divergence:** the
`set*Bits` inserts mask an oversized value to the field width instead of
throwing (Rust/Go parity; the TypeScript port throws).

`Bitwise` is the flag/bit helper set, in `int` and `long` forms:
`setBit`/`clearBit`/`isBitSet`, `extractValue`/`insertValue`/
`insertValueMasked`, `hasFlag`/`setFlag`/`clearFlag`/`hasNoFlag`. Unlike
`BitPack` inserts, these are range-checked: a position outside the word
throws `ScribeFormatException`.

### Chunking buffers

`MemoryChunks.generateChunks(chunkSize, source)` splits a `byte[]` into
`MemoryChunk` views (`data` + starting `position`, with `remaining()`):

```Java
List<MemoryChunk> chunks = MemoryChunks.generateChunks(4, payload);
List<byte[]> pieces = MemoryChunks.generateChunksFrom(4, List.of(part1, part2));
```

This mirrors .NET's `MemoryPartitioner` for code that walks a buffer in
fixed-size pieces (network writes, hashing, display). Byte-identical
content either way — chunking never touches the wire format.

### The interactive pointer

`InteractivePointer` is a bounded cursor that clamps/steps between a
start and stop boundary (mirrors .NET's `IInteractivePointer`):

```Java
InteractivePointer p = new InteractivePointer(0, 99);
p.advance();                 // current() -> 1
p.regress();                 // current() -> 0
p.setOffset(10);             // current() -> 10
p.setPosition(42);
p.setBoundaries(0, 10);      // re-clamp to a new range
p.setStartBoundary(5);
p.setStopBoundary(50);
long here = p.current();
```

### Name mapping from .NET

Java uses camelCase; every .NET public type has a counterpart:

| .NET | Java |
|---|---|
| `ScribeSerializer` (schema models) | `ScribeModel` — `defineModel`, `serialize`/`deserialize`, `serializeWithOptions`, `writeObject`/`readObject`, `serializedSize` |
| annotated model classes (3.3.1) | `ScribeModels` — `serialize`/`deserialize` (+`WithOptions`), `modelDefFor`, `unionDefFor`, `toRow`/`fromRow`; annotations `@ScribeSerializable`, `@ScribeField`, `@ScribeIgnore`, `@ScribeConverterAttribute`, `@ScribeUnionCase(s)`, `@ScribeEnum`, `@ScribeEnumValue` |
| `ScribeModel` (schema types) | `ModelDef`, `FieldDef`, `TypeOptions`, `ScalarType`, `EnumDef`, `UnionDef`, `UnionValue` |
| `ScribeFormat` | `IntFormat` (`Default`, `UInt24`, `Int24`, `UInt48`, `Int48`, `VarUInt32`, `VarInt32`, `SevenBit`) |
| `ScribeLengthPrefix` | `ScribeLengthPrefix` (`VarUInt32`, `U8`, `U16`, `U32`, `None`) |
| `ScribeTextEncoding` | `ScribeTextEncoding` (`Utf8`, `Ascii`, `Latin1`, `Utf16Le`, `Utf16Be`) |
| `Stream` contexts, `ScribeExtensions` | `WireWriter`, `WireReader`, `MutableStream`, `ImmutableStream`, `StreamBuilder` |
| `ScribeProtocol` handshake | `Layout` — `layoutHash`/`fingerprint`, `ensureCompatible`, `dumpLayout`; targets are `LayoutTarget.ofModel(...)` / `ofUnion(...)` |
| `ScribeJson` | `ScribeJson.serializeJson` / `deserializeJson` (+ union variants, `JsonValue` parser) |
| `ScribeIdl.Parse` | `ScribeIdl.parseIdl` → `ScribeIdl.Document` |
| `ScribeSchema` | `ScribeSchema.toJsonSchema`, `toTypeScript`, …, `toTypeScriptModel`, `toPythonModel`, `toGoModel` |
| `ScribeDebug` | `ScribeDebug.dumpBaseline` / `verifyBaseline` / `baselinesMatch`, `inspect` / `inspectEntries` |
| `ScribeConverters` registry | `ScribeConverters.register(...)`; built-ins `ScribeConverters.crc32Converter()`, `ScribeConverters.lz4Converter()` |
| `ScribeBrotliConverter` | `Brotli.makeBrotliConverter(max, codec)` (pluggable — see below) |
| `PipeFraming` / CLI | **not ported** — buffer framing (`ScribeFraming`) only; the CLI ships with the .NET tool |
| annotated model classes `[ScribeSerializable]` + `[ScribeField]` (3.3.1, reflective layer) | `@ScribeSerializable` + `@ScribeField` annotations read at runtime by `ScribeModels` (cached, validated `ModelDef`); no compile-time generator — annotation processing is not used, the row codec underneath is shared |

## Parity with the .NET implementation

**Full parity for the wire format and everything built on it.** Every
golden vector (G1–G8, 9 files) decodes and re-encodes byte-identically;
all six .NET golden layout hashes reproduce exactly; baselines use the
identical text format and evolution policy; `inspect` mirrors the .NET
annotated dump; schema exports are byte-identical to `ScribeSchema`.
For the low-level layer, every .NET public type has a Java counterpart
(see the [name mapping](#name-mapping-from-net)):

| .NET area | Java status |
|---|---|
| `ScribeSerializer` + schema models | `ScribeModel` + `ModelDef`/`FieldDef`/`TypeOptions` — full parity, byte-identical both ways (schema-row API only; there is no reflection backend to mirror) |
| Stream contexts (`IWriteContext`, `IReadContext`, `IMutableStream`, `IImmutableStream`, `StreamBuilder`) | `WireWriter`, `WireReader`, `MutableStream`, `ImmutableStream`, `StreamBuilder` — full parity incl. overwrite-at-cursor, `fillWith`, consume-once builder |
| `ScribeExtensions` (endian-unified, native, 24/48-bit, varints, U8/U16/U32 strings, Half/Guid/DateTime, skip/padding/align, CRC32/CRC32C) | methods on the above classes — full parity |
| `BitPack`, `*BitwiseExtensions`, `MemoryPartitioner`/`MemoryChunk`, `IInteractivePointer` | `BitPack`, `Bitwise`, `MemoryChunks`/`MemoryChunk`, `InteractivePointer` — full parity (see masking note below) |
| ScribeConverters (CRC32, LZ4, Brotli, named registry) | `ScribeConverters.crc32Converter`/`lz4Converter`, `Brotli.makeBrotliConverter` (pluggable codec), `ScribeConverters.register` — full parity (see codec note below) |
| ScribeFraming, tagged envelopes, handshake (`ScribeProtocol`) | buffer framing (`writeMessageFrame`/`readMessageFrame`/`scanFrames`/`writeMessage`/`readMessage`) incl. configurable length prefix and LZ4 frames, tagged envelopes + preservation, `Layout.layoutHash`/`fingerprint`/`ensureCompatible` — full parity (**buffer-oriented only**, see below) |
| Diagnostics (`ScribeDebug`: layout, hash, baseline, inspect), `ScribeSchema` | `Layout.dumpLayout`, `ScribeDebug.dumpBaseline`/`verifyBaseline`/`baselinesMatch`, `inspect`/`inspectEntries`, `scanFrames`/`scanTaggedFields`, `ScribeSchema.toJsonSchema`/`toTypeScript`/…/`toGoModel` — full parity |
| JSON projection (`ScribeJson`), schema IDL (`ScribeIdl`) | `ScribeJson.serializeJson`/`deserializeJson` (+ union variants), `ScribeIdl.parseIdl` — full parity (see float16 note below) |
| Source generator + analyzer + code fixes (compile-time layer, SS1001–SS1016) | **Not ported** — Java annotations are read reflectively by `ScribeModels` (3.3.1) over the same validated `ModelDef` core; there is no compile-time generator or diagnostic layer |
| `PipeFraming` (async/stream framing) and the `streamscribe` CLI | **Not ported** — the Java API is buffer-oriented (`ScribeFraming`); `schema idl` and friends ship with the .NET tool only |

**Documented divergences** (wire bytes are identical in every case
except where noted):

- **Brotli needs a codec.** The JDK has no Brotli, so none is bundled:
  supply one via `Brotli.makeBrotliConverter(max, codec)` (the codec is
  the two-method `Brotli.Codec` interface). Without one, non-empty
  writes fail with “Brotli codec unavailable”; empty payloads
  round-trip regardless. Same arrangement as the Rust/Dart ports.
- **No async framing.** Like Rust, Java gets buffer framing only:
  `ScribeFraming.writeMessageFrame` / `readMessageFrame` / `scanFrames` over `byte[]`.
- **Fixed-length strings** cut at the first NUL — or use the whole
  payload when there is none (the .NET-correct behavior; TypeScript/Go
  return `""` there).
- **JSON `float16`** reads back as a `Float16` wrapper rather than a
  widened number (the other ports return a number).
- **`BitPack.setBits` masks** oversized fields instead of throwing
  (Rust/Go parity; TypeScript throws). `Bitwise` helpers remain
  range-checked and throw.
- **ASCII/Latin-1 encode masking:** ASCII masks the UTF-8 bytes to 7
  bits; Latin-1 masks each code point to its low byte (matching the
  other non-.NET ports; .NET substitutes `?`/U+FFFD). UTF-8 decode is
  strict in this port.
- **Times are ticks.** `datetime`/`timespan` row values are `Long` 100ns
  ticks, not `java.time` objects. `Times` provides formatting/parsing
  helpers (`formatDateTimeIsoUtc`, `parseTimespanTicks`, epoch constants)
  if you need text forms.

## API summary

Package `software.mar3ksoftware.streamscribe` (single flat package; all
types public). Signatures abbreviated — see the Javadoc in the sources
for every member.

- **Schema definition**: `ModelDef(name, FieldDef...)` / `(name, List)`,
  fields `name`, `fields`, `defaultEndian`, `defaultLengthPrefix`,
  methods `withDefaultEndian`, `withDefaultLengthPrefix`, `field(name)`;
  `FieldDef(name, order, type)`, fields `name`, `order`, `type`,
  `bitOffset`, `bitWidth`, `countFrom`, `when`, `optional`, `padAfter`,
  fluent `withBits`, `withCountFrom`, `withWhen`, `withOptional`,
  `withPadAfter`; `TypeOptions` factories `scalar`, `string`, `bytes`,
  `enumDef`, `model`, `union`, `array`, `custom`, fluent `withEndian`,
  `withFormat`, `withPrefix`, `withPrefixOrNull`, `withEncoding`,
  `withFixedLength`, `withConverter`, `withConverterName`,
  `withCollection`; `EnumDef(name, underlying, values?)` + `withValue`;
  `UnionDef(name, cases?)` + `addCase(tag, model)`, `caseModel(tag)`,
  `sortedTags()`; `UnionValue(tag, row)`; enums `ScalarType` (18),
  `IntFormat` (8), `ScribeLengthPrefix` (5), `ScribeTextEncoding` (5), `Endian` (2),
  `CollectionKind` (`Array`/`List`), `TypeKind` (8) — each with
  `wireName()`/`parse(String)`.
- **Model codec**: `ScribeModel.defineModel`, `serialize`,
  `serializeWithOptions`, `deserialize`, `deserializeWithOptions`,
  `writeObject`/`readObject` (with/without options),
  `writeModel`/`readModel` (with `CodecContext`), `serializedSize`,
  `sortFields`, `groupFields`; `Typed.row(pairs...)`, `Typed.writeTyped`,
  `Typed.readTyped`, `Typed.Env`, `Typed.typeNameOf`,
  `Typed.decodeFixedText`; `Primitives.writeScalar`/`readScalar`,
  `writeEnum`/`readEnum`, `valueTo*` coercions; `ScribeOptions(max,
  depth)` / `defaults()`; `CodecContext` (`create`, `withOptions`,
  `deeper`); `ConverterContext(endian, options)`.
- **Direct streams**: `WireWriter` — `writeU8`…`writeF64`, `writeF16`/
  `writeF16Bits`, `writeChar`, 24/48-bit, varints, `…Native`,
  `writeLengthPrefix`, `writeGuid`, `writeDecimal`,
  `writeDateTimeTicks`, `writeDateTimeOffset`, `writeString`/`writeBlob`,
  `writeStringU8/U16/U32`, `writePadding`, `crc32`/`crc32c`,
  `position`/`isEmpty`/`toBytes`/`clear`; `WireReader` — matching
  `read*`, `tryReadU8`/`tryReadBytes`, `readExactlyInto`, `skip`, `align`,
  `moveBy`, `setPosition`, `remaining`, `atEnd`, `remainingBytes`,
  `byteAt`, `setMaxArrayLength`; `MutableStream` — `fromBytes`,
  `writeBytes`, `writeModel`, `writeObjectAtCursor`, `readModel`,
  `readBytes`, `setPosition`, `slice`, `cloneStream`, `fillWith`, CRCs;
  `ImmutableStream` — `reader`, `readModel`, `slice`, cursor getters;
  `StreamBuilder` — `getInstance`, `withMutable`/`withImmutable`,
  `buildMutableStream`/`buildImmutableStream`, static factories.
- **Helpers**: `Endian` (`isLittle`, `flipped`); `Crc32.crc32`/`crc32c`;
  `Lz4.encodeLz4Block`/`decodeLz4Block`; `BitPack` (`getBits`/`setBits`
  32+64, signed forms, `packU32`/`packU64`, `unpackU32`/`unpackU64`,
  `maskU32`/`maskU64`); `Bitwise` (set/clear/test bit, extract/insert,
  flags, `int`+`long` forms); `MemoryChunks.generateChunks`/
  `generateChunksFrom`, `MemoryChunk(data, position)` + `remaining()`;
  `InteractivePointer(start, stop)` + `advance`/`regress`/`setOffset`/
  `setPosition`/`setBoundaries`/`setStartBoundary`/`setStopBoundary`;
  `TextCodec.encodeString`/`decodeString`; `Float16(fromBits, fromFloat,
  fromDouble, toFloat, toDouble)`; `ScribeGuid.parse`, `fromBytes`,
  `guidToBytes`/`guidFromBytes`, `ZERO`; `ScribeDecimal.fromBits(lo,
  mid, hi, flags)` / `toBits(BigDecimal)` / `parse(text)` /
  `MAX_MANTISSA`; `Times` (tick constants, civil-date conversions,
  ISO/text formatting and parsing); `ScribeDateTimeOffset(utcTicks,
  offsetMinutes)` + `fromClock`/`clockTicks`.
- **ScribeConverters**: `ScribeConverter` (`name`, `write`, `read`);
  `ScribeConverters.crc32Converter()`, `ScribeConverters.lz4Converter()`,
  `ScribeConverters.Lz4Converter`, `ScribeConverters.register(name, conv[, pin])`,
  `ScribeConverters.resolveNamed`, `clearNamedForTests`;
  `Brotli.Codec` (`compress`, `decompress`), `Brotli.makeBrotliConverter`.
- **ScribeFraming & envelopes**: `ScribeFraming.writeMessageFrame`/`readMessageFrame` (with
  `ReadResult(payload, nextOffset)`), `writeMessage`/`readMessage`,
  `scanFrames`, `compressFramePayload`/`decompressFramePayload`,
  `writeTagged`/`writeTaggedWithOptions`, `readAllFields`,
  `writeAllFields`, `scanTaggedFields`; `ScribeFramingOptions` +
  `ScribeFrameLengthPrefix` (`U8`/`U16`/`U32`) + `ScribeFrameCompression`
  (`None`/`Lz4`); `ScribeFrameInfo`; `ScribeTaggedField(tag, payload)`,
  `ScribeTaggedFieldInfo`, `TaggedOptions(reservedTags)`.
- **Layout, diagnostics, JSON, IDL, schema**: `Layout.layoutHash`/
  `fingerprint`/`ensureCompatible`/`dumpLayout`/`stableTypeName`,
  `LayoutTarget.ofModel`/`ofUnion`; `ScribeDebug.dumpBaseline`/
  `verifyBaseline`/`baselinesMatch`/`inspect`(+`WithOptions`)/
  `inspectEntries`(+`WithOptions`), `ScribeInspectEntry`;
  `ScribeJson.serializeJson`(+`WithOptions`)/`deserializeJson`,
  `serializeJsonUnion`/`deserializeJsonUnion`, `JsonValue.parse`/
  `toCompact`/`toIndented`; `ScribeIdl.parseIdl` → `Document`;
  `ScribeSchema.toJsonSchema`/`toTypeScript`/`toPython`/`toGo`/`toRust`/
  `toDart`/`toKotlin`/`toCSharp`/`toProto`/`toTypeScriptModel`/
  `toPythonModel`/`toGoModel`.
- **Errors**: `ScribeSerializationException`, `ScribeFormatException`,
  `ScribeTruncatedInputException`, `ScribeHandshakeException`,
  `PointerOverflowException`, `ContextNullException` — all unchecked.

## 3.3.0 additions

First Java release — a complete, dependency-free port of the 3.3.0
feature set (Java 17+, JDK only at runtime; JUnit 5 for tests), including
everything the family shipped in 3.3.0:

- **Full wire codec**: scalars in all integer formats (fixed, varint,
  24/48-bit, seven-bit), strings/blobs with configurable framing and
  text encodings, GUID (.NET byte order), `decimal`,
  `datetime`/`timespan` ticks, `datetimeoffset`, float16.
- **Models**: bit-field packing, `countFrom`, `when` conditions (incl.
  enum literals), trailing `optional` members, `padAfter`, fixed-length
  members, nested models, unions, custom and named inline converters
  (CRC-32, LZ4 block, pluggable Brotli), safety caps
  (`maxArrayLength`/depth).
- **Message framing** with configurable length prefix/byte order and
  optional per-frame LZ4 compression; frame scanning; tagged envelopes
  with unknown-field preservation.
- **JSON projection** for models and unions.
- **Schema IDL** parser and the full schema export set (JSON Schema,
  TypeScript, Python, Go, Rust, Dart, Kotlin, C# `[ScribeField]`
  attributes with wire options and `[ScribeUnionCase]` union cases,
  protobuf, annotated TS/Python/Go models) — byte-identical to the .NET
  `ScribeSchema` outputs.
- **Layout fingerprints** (FNV-1a, golden-locked against all six .NET
  hashes), handshake compatibility, wire baselines, and annotated
  payload inspection.
- **Stream layer** (mutable/immutable/builder), bit packing/bitwise
  helpers, interactive pointer, memory chunks.
- **Golden-vector suite**: all nine frozen `.bin` fixtures (G1–G8)
  decode and re-encode byte-identically; truncation/corruption fuzzing
  asserts typed failures only.

## Build and test

```sh
mvn test          # golden vectors + full transliterated test suite (50 tests)
mvn -DskipTests install   # build the jar (and sources/javadoc jars) into ~/.m2
```

Requires a JDK 17+ and Maven (any recent 3.x). The build compiles with
`maven.compiler.release=11` (CI runs JDK 17 Temurin and `mvn -B test`).
Zero runtime dependencies: the only declared dependency is JUnit
Jupiter 5.10.2, test-scoped. The suite (`GoldenTest`, 50 tests) decodes
the nine frozen vectors in `src/test/resources/golden/` (byte-exact
copies of the .NET fixtures — the source of truth for the format) and
re-encodes them byte-identically, then covers layout hashing (including
the six .NET golden hashes), schema export, baselines, inspection,
framing (prefix variants, LZ4 frames), tagged envelopes and
preservation, converters (CRC32/LZ4/named registry; Brotli with no
codec), the direct stream layer, JSON projection, and the IDL parser.
A green suite proves wire compatibility in both directions.

## Project layout

```text
StreamScribe.Java/
  pom.xml                     Maven build (Java 17+, zero runtime deps)
  README.md                   this file
  CHANGELOG.md                release history (lockstep with the family)
  LICENSE.txt                 GPL-3.0-only
  CONTRIBUTING.md
  .github/workflows/test.yml  CI: mvn -B test on JDK 17
  src/main/java/software/mar3ksoftware/streamscribe/
    ScribeModel.java          model codec (define/serialize/read/write)
    ModelDef.java  FieldDef.java  TypeOptions.java  EnumDef.java
    UnionDef.java  UnionValue.java  ScalarType.java  IntFormat.java
    ScribeLengthPrefix.java  ScribeTextEncoding.java  Endian.java  CollectionKind.java
    Typed.java  Primitives.java  WireWriter.java  WireReader.java
    MutableStream.java  ImmutableStream.java  StreamBuilder.java
    BitPack.java  Bitwise.java  Bitfields.java  WhenCondition.java
    ScribeConverters.java  Brotli.java  ScribeConverter.java  CodecContext.java
    ScribeFraming.java  ScribeFramingOptions.java  ScribeFrameInfo.java  ScribeTaggedField.java
    Layout.java  LayoutTarget.java  ScribeDebug.java  ScribeInspectEntry.java
    ScribeJson.java  ScribeIdl.java  ScribeSchema.java
    TextCodec.java  Crc32.java  Lz4.java  Float16.java  Float16Util.java
    ScribeGuid.java  ScribeDecimal.java  ScribeDateTimeOffset.java  Times.java
    MemoryChunk.java  MemoryChunks.java  InteractivePointer.java
    ScribeOptions.java  ScribeSerializationException.java  ScribeFormatException.java
    ScribeTruncatedInputException.java  ScribeHandshakeException.java
    PointerOverflowException.java  ContextNullException.java
  src/test/java/software/mar3ksoftware/streamscribe/
    GoldenTest.java           golden vectors + full family test suite (50 tests)
  src/test/resources/golden/  G1–G8 frozen .bin fixtures (9 files)
```

## Part of the StreamScribe family

This is the Java port of [StreamScribe](https://github.com/mar3ksoftware/StreamScribe) (.NET),
developed at [mar3ksoftware/StreamScribe.Java](https://github.com/mar3ksoftware/StreamScribe.Java).
The artifact `io.github.mar3ksoftware:streamscribe` is published on
[Maven Central](https://central.sonatype.com/artifact/io.github.mar3ksoftware/streamscribe).
Each language port lives in its own repository and publishes independently;
the wire format is shared, defined by the WIRE-SPEC and golden vectors in the .NET repo,
and ports never change it independently.

- **.NET** — [StreamScribe](https://github.com/mar3ksoftware/StreamScribe) on
  [NuGet](https://www.nuget.org/packages/StreamScribe) (tool:
  [StreamScribe.Tool](https://www.nuget.org/packages/StreamScribe.Tool))
- **TypeScript** — [StreamScribe.TypeScript](https://github.com/mar3ksoftware/StreamScribe.TypeScript)
  on [npm](https://www.npmjs.com/package/@mar3ksoftware/streamscribe)
- **Python** — [StreamScribe.Python](https://github.com/mar3ksoftware/StreamScribe.Python)
  on [PyPI](https://pypi.org/project/streamscribe/)
- **Go** — [StreamScribe.Go](https://github.com/mar3ksoftware/StreamScribe.Go) on
  [pkg.go.dev](https://pkg.go.dev/github.com/mar3ksoftware/streamscribe-go/v3)
- **Dart** — [StreamScribe.Dart](https://github.com/mar3ksoftware/StreamScribe.Dart) on
  [pub.dev](https://pub.dev/packages/streamscribe) (generator:
  [streamscribe_generator](https://pub.dev/packages/streamscribe_generator))
- **Rust** — [StreamScribe.Rust](https://github.com/mar3ksoftware/StreamScribe.Rust) on
  [crates.io](https://crates.io/crates/streamscribe) (derive macro:
  [streamscribe-derive](https://crates.io/crates/streamscribe-derive), API docs:
  [docs.rs](https://docs.rs/streamscribe))
- **Java** — [StreamScribe.Java](https://github.com/mar3ksoftware/StreamScribe.Java) on
  [Maven Central](https://central.sonatype.com/artifact/io.github.mar3ksoftware/streamscribe)

All ports additionally ship the same 30-case cross-language conformance corpus
(`src/test/resources/conformance/corpus.json`; see `CONFORMANCE.md` / `CONVENTIONS.md` in each repo) and verify byte-identical
output against it.

## License

GPL-3.0-only — see `LICENSE.txt`. (Same license as the .NET
implementation; if that matters for your project, open an issue to
discuss.)
