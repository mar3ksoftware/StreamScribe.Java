# Changelog

All notable changes to this jar are documented here. Versions are lockstep
with the StreamScribe family (.NET source of truth, TypeScript, Python, Go,
Dart, Java, Rust).

## 3.3.1

- **Breaking (naming alignment, see `CONVENTIONS.md`):** public types renamed to the canonical cross-language names: `Converters` → `ScribeConverters`, `FrameCompression` → `ScribeFrameCompression`, `FrameInfo` → `ScribeFrameInfo`, `FrameLengthPrefix` → `ScribeFrameLengthPrefix`, `Framing` → `ScribeFraming`, `FramingOptions` → `ScribeFramingOptions`, `InspectEntry` → `ScribeInspectEntry`, `LengthPrefix` → `ScribeLengthPrefix`, `TaggedField` → `ScribeTaggedField`, `TaggedFieldInfo` → `ScribeTaggedFieldInfo`, `TextEncoding` → `ScribeTextEncoding`, `ScribeTruncatedException` → `ScribeTruncatedInputException`, `ScribeException` → `ScribeSerializationException`. `writeFrame`/`readFrame` also became `writeMessageFrame`/`readMessageFrame`. The 3.3.0 names no longer exist; update references.
- **Breaking (naming alignment):** also renamed `When` → `WhenCondition` to match the other ports.

Pre-tag polish (same 3.3.1, nothing published yet):

- **Baseline raised to Java 17** (`maven.compiler.release=17`; was 11).
- **Records are first-class models**: annotate components with
  `@ScribeField` (now also targeted at `PARAMETER`/`RECORD_COMPONENT`);
  deserialization uses the canonical constructor (absent/skipped
  components take type defaults, `Optional` components `Optional.empty()`).
- **Sealed unions**: on a `sealed` root, permitted subtypes may carry
  `@ScribeUnionCase(tag)` themselves (`type()` now defaults to `Void`
  meaning the annotated subtype); sealed intermediates are walked,
  every leaf must declare its tag, and explicit root cases must be
  permitted subtypes — all validated at registration.

Language-level annotation API (new): models can now be plain Java
classes instead of row maps. `@ScribeSerializable` /
`@ScribeField(order = …)` (with `type`, `endian`, `format`,
`lengthPrefix`, `textEncoding`, `fixedLength`, `bitOffset`/`bitWidth`,
`when`, `countFrom`, `optional`, `padAfter`), `@ScribeIgnore`,
`@ScribeConverterAttribute` (registered name or converter class),
`@ScribeUnionCase`/`@ScribeUnionCases`, `@ScribeEnum` and
`@ScribeEnumValue`. `ScribeModels.serialize(pojo)` /
`deserialize(Class, bytes)` (+ `WithOptions` variants, `modelDefFor`,
`unionDefFor`, `toRow`/`fromRow`) builds and caches the validated
`ModelDef` from the class hierarchy and converts POJO ↔ row over the
existing codec — wire bytes are identical to the equivalent
hand-built `defineModel` schema (asserted by `AnnotationModelTest`).
Nested models, enums, collections/arrays, `Optional<T>` trailing
members, unions and custom converters are supported; plain classes
need a parameterless constructor for deserialization, records use
their canonical constructor. A GraalVM
native-image reflection config for the annotation types ships in the
jar (user model classes still need their own registration — see
README). No wire-format changes; golden vectors unchanged.

## 3.3.0

First Java release — a complete, dependency-free port of the 3.3.0 feature set
(Java 11+, JDK only at runtime; JUnit 5 for tests):

- Full wire codec: scalars in all integer formats (fixed, varint, 24/48-bit,
  seven-bit), strings/blobs with configurable framing and text encodings,
  GUID (.NET byte order), `decimal`, `datetime`/`timespan` ticks,
  `datetimeoffset`, float16.
- Models: bit-field packing, `CountFrom`, `When` conditions (incl. enum
  literals), trailing `Optional` members, `PadAfter`, fixed-length members,
  nested models, unions, custom and named inline converters (CRC-32, LZ4
  block, pluggable Brotli), safety caps (`MaxArrayLength`/depth).
- Message framing with configurable length prefix/byte order and optional
  per-frame LZ4 compression; frame scanning; tagged envelopes with
  unknown-field preservation.
- JSON projection for models and unions.
- Schema IDL parser and full schema export set (JSON Schema, TypeScript,
  Python, Go, Rust, Dart, Kotlin, C#, protobuf, annotated models).
- Layout fingerprints (FNV-1a, golden-locked), handshake compatibility,
  wire baselines, and annotated payload inspection.
- Stream layer (mutable/immutable/builder), bit packing/bitwise helpers,
  interactive pointer, memory chunks.
- Golden-vector suite: all frozen `.bin` fixtures decode and re-encode
  byte-identically.
