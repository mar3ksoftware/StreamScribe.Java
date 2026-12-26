# Contributing to StreamScribe (Java)

This jar is the Java port of StreamScribe. The .NET implementation is the
source of truth for the wire format; every port must stay byte-compatible.

## Ground rules

- **Zero runtime dependencies.** The codec, LZ4, JSON parser/serializer and
  IDL parser are hand-written in this jar on the JDK alone. Do not add
  dependencies to `pom.xml` (JUnit 5 is test-scope only).
- **The wire format is frozen.** `src/test/resources/golden/*.bin` are
  byte-exact .NET fixtures — never edit them, and a change that breaks
  byte-identical re-encoding is a regression by definition.
- **Document every public member.** The Javadoc output is part of the
  product: every `public` type and member needs a doc comment explaining
  what it does (and, where it deviates from the other ports, why).
- **Lockstep versions.** The jar version matches the StreamScribe family
  (.NET, TypeScript, Python, Go, Dart, Java, Rust). Never reuse a published
  version.

## Before submitting

```sh
mvn test
```

The test suite transliterates the TypeScript port's golden suite — keep the
two in step when behavior changes, and add golden vectors (from the .NET
repo) rather than inventing new encodings.

## Parity notes

Platform-shape divergences from the .NET/TypeScript APIs are acceptable when
documented in code and in the README (e.g. buffer-oriented framing instead of
stream-based framing, no CLI in this jar, pluggable Brotli codec, unchecked
exceptions). Silent behavioral deviations on the wire are not.
