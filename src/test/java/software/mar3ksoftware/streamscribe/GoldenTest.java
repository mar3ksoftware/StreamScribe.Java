package software.mar3ksoftware.streamscribe;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Golden-vector tests: decode the frozen .NET wire vectors in
 * {@code src/test/resources/golden/} (byte-exact copies) and re-encode them
 * byte-identically. Transliterated from the TypeScript/Rust golden suites;
 * where the Java API differs (buffer framing, unchecked exceptions), the
 * assertions follow the Java shape.
 */
class GoldenTest {

    // ---------------------------------------------------------------- helpers

    private static byte[] vector(String name) {
        try (InputStream in = GoldenTest.class.getResourceAsStream("/golden/" + name)) {
            if (in == null) {
                throw new AssertionError("golden vector not found: " + name);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            throw new AssertionError("golden vector " + name + ": " + e);
        }
    }

    private static void assertInt(Map<String, Object> row, String name, long expected) {
        BigInteger v = Primitives.valueToBigInteger(row.get(name));
        assertEquals(BigInteger.valueOf(expected), v, name);
    }

    private static void assertStr(Map<String, Object> row, String name, String expected) {
        assertEquals(expected, row.get(name), name);
    }

    private static void assertBytes(Map<String, Object> row, String name, byte[] expected) {
        assertArrayEquals(expected, (byte[]) row.get(name), name);
    }

    private static Map<String, Object> row(Object... pairs) {
        return Typed.row(pairs);
    }

    private static String msg(Runnable r, Class<? extends Throwable> type) {
        Throwable t = assertThrows(type, r::run);
        return String.valueOf(t.getMessage());
    }

    // ---------------------------------------------------------------- G1-G8

    private static ModelDef goldenPrimitives() {
        return ScribeModel.defineModel(new ModelDef("GoldenPrimitives",
                new FieldDef("A", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("B", 1, TypeOptions.scalar(ScalarType.UInt16).withEndian(Endian.Big)),
                new FieldDef("C", 2, TypeOptions.scalar(ScalarType.UInt32).withFormat(IntFormat.VarUInt32)),
                new FieldDef("D", 3, TypeOptions.scalar(ScalarType.Int32).withFormat(IntFormat.Int24)),
                new FieldDef("E", 4, TypeOptions.string()),
                new FieldDef("F", 5, TypeOptions.scalar(ScalarType.Bool))));
    }

    private static Map<String, Object> primitivesRow() {
        return row("A", Integer.valueOf(0x01020304), "B", Integer.valueOf(0x0506),
                "C", Long.valueOf(300), "D", Integer.valueOf(-1), "E", "Hi", "F", Boolean.TRUE);
    }

    @Test
    void g1Primitives() {
        ModelDef model = goldenPrimitives();
        byte[] bytes = vector("G1_Primitives.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, bytes);
        assertInt(value, "A", 0x01020304);
        assertInt(value, "B", 0x0506);
        assertInt(value, "C", 300);
        assertInt(value, "D", -1);
        assertStr(value, "E", "Hi");
        assertEquals(Boolean.TRUE, value.get("F"));
        assertArrayEquals(bytes, ScribeModel.serialize(model, value));
    }

    private static ModelDef goldenCollections() {
        return ScribeModel.defineModel(new ModelDef("GoldenCollections",
                new FieldDef("Numbers", 0, TypeOptions.array(TypeOptions.scalar(ScalarType.Int32))),
                new FieldDef("Words", 1, TypeOptions.array(TypeOptions.string())
                        .withPrefix(ScribeLengthPrefix.U16))));
    }

    @Test
    void g2Collections() {
        ModelDef model = goldenCollections();
        byte[] bytes = vector("G2_Collections.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, bytes);
        assertEquals(Arrays.asList(Integer.valueOf(1), Integer.valueOf(2)), value.get("Numbers"));
        assertEquals(Arrays.asList("a", "bc"), value.get("Words"));
        assertArrayEquals(bytes, ScribeModel.serialize(model, value));
    }

    private static ModelDef goldenBits() {
        return ScribeModel.defineModel(new ModelDef("GoldenBits",
                new FieldDef("Kind", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(0, 2),
                new FieldDef("Flags", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(2, 3)));
    }

    @Test
    void g3Bits() {
        ModelDef model = goldenBits();
        byte[] bytes = vector("G3_Bits.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, bytes);
        assertInt(value, "Kind", 3);
        assertInt(value, "Flags", 5);
        assertArrayEquals(bytes, ScribeModel.serialize(model, value));
    }

    private static ModelDef goldenFraming() {
        return ScribeModel.defineModel(new ModelDef("GoldenFraming",
                new FieldDef("Length", 0, TypeOptions.scalar(ScalarType.UInt32)),
                new FieldDef("Payload", 1, TypeOptions.bytes()).withCountFrom("Length"),
                new FieldDef("Tag", 2, TypeOptions.bytes().withFixedLength(4)),
                new FieldDef("Check", 3, TypeOptions.scalar(ScalarType.UInt16)).withPadAfter(2)));
    }

    @Test
    void g4Framing() {
        ModelDef model = goldenFraming();
        byte[] bytes = vector("G4_Framing.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, bytes);
        assertInt(value, "Length", 3);
        assertBytes(value, "Payload", new byte[] { (byte) 0xaa, (byte) 0xbb, (byte) 0xcc });
        assertBytes(value, "Tag", new byte[] { 1, 2, 0, 0 });
        assertInt(value, "Check", 0x1234);
        assertArrayEquals(bytes, ScribeModel.serialize(model, value));
    }

    private static ModelDef goldenCrc() {
        return ScribeModel.defineModel(new ModelDef("GoldenCrc",
                new FieldDef("Length", 0, TypeOptions.scalar(ScalarType.UInt32)),
                new FieldDef("Data", 1, TypeOptions.bytes()).withCountFrom("Length"),
                new FieldDef("Checksum", 2, TypeOptions.scalar(ScalarType.UInt32)
                        .withConverter(ScribeConverters.crc32Converter()))));
    }

    @Test
    void g5Crc() {
        ModelDef model = goldenCrc();
        byte[] bytes = vector("G5_Crc.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, bytes);
        assertInt(value, "Length", 3);
        assertBytes(value, "Data", new byte[] { 0x61, 0x62, 0x63 });
        assertArrayEquals(bytes, ScribeModel.serialize(model, value));
        byte[] corrupted = bytes.clone();
        corrupted[5] ^= (byte) 0xff;
        String m = msg(() -> ScribeModel.deserialize(model, corrupted), ScribeFormatException.class);
        assertTrue(m.contains("CRC32 mismatch"), m);
    }

    private static ModelDef goldenOptional() {
        return ScribeModel.defineModel(new ModelDef("GoldenOptional",
                new FieldDef("Name", 0, TypeOptions.string()),
                new FieldDef("Level", 1, TypeOptions.scalar(ScalarType.Int32)).withOptional(true)));
    }

    @Test
    void g6Optional() {
        ModelDef model = goldenOptional();
        byte[] full = vector("G6_OptionalFull.bin");
        Map<String, Object> value = ScribeModel.deserialize(model, full);
        assertStr(value, "Name", "Z");
        assertInt(value, "Level", 7);
        assertArrayEquals(full, ScribeModel.serialize(model, value));

        Map<String, Object> shortValue = ScribeModel.deserialize(model, vector("G6_OptionalShort.bin"));
        assertStr(shortValue, "Name", "Z");
        assertInt(shortValue, "Level", 0);
    }

    private static ModelDef goldenWhen() {
        return ScribeModel.defineModel(new ModelDef("GoldenWhen",
                new FieldDef("Armed", 0, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Yield", 1, TypeOptions.scalar(ScalarType.Int32)).withWhen("Armed")));
    }

    @Test
    void g8When() {
        ModelDef model = goldenWhen();
        byte[] armedBytes = vector("G8_WhenTrue.bin");
        Map<String, Object> armed = ScribeModel.deserialize(model, armedBytes);
        assertEquals(Boolean.TRUE, armed.get("Armed"));
        assertInt(armed, "Yield", 42);
        assertArrayEquals(armedBytes, ScribeModel.serialize(model, armed));

        byte[] disarmedBytes = vector("G8_WhenFalse.bin");
        Map<String, Object> disarmed = ScribeModel.deserialize(model, disarmedBytes);
        assertEquals(Boolean.FALSE, disarmed.get("Armed"));
        assertInt(disarmed, "Yield", 0);
        assertArrayEquals(disarmedBytes, ScribeModel.serialize(model, disarmed));
    }

    // ---------------------------------------------------------------- units

    @Test
    void crcCheckValues() {
        assertEquals(0xcbf43926L, Crc32.crc32("123456789".getBytes(StandardCharsets.UTF_8)));
        assertEquals(0xe3069283L, Crc32.crc32c("123456789".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void varintRoundTrips() {
        WireWriter w = new WireWriter();
        w.writeVarUint32(300);
        w.writeVarUint32(0xffffffffL);
        w.writeVarInt32(-1);
        w.writeVarInt32(123456);
        WireReader r = new WireReader(w.toBytes());
        assertEquals(300, r.readVarUint32());
        assertEquals(0xffffffffL, r.readVarUint32());
        assertEquals(-1, r.readVarInt32());
        assertEquals(123456, r.readVarInt32());
        assertTrue(r.atEnd());
    }

    @Test
    void sevenBitMinusOneIsFiveBytes() {
        WireWriter w = new WireWriter();
        w.writeVarInt32(-1);
        assertArrayEquals(new byte[] { (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f }, w.toBytes());
    }

    @Test
    void int48Edges() {
        WireWriter w = new WireWriter();
        w.writeInt48(-(1L << 47), Endian.Little);
        w.writeUint48((1L << 48) - 1, Endian.Little);
        w.writeInt48(123456789, Endian.Big);
        WireReader r = new WireReader(w.toBytes());
        assertEquals(-(1L << 47), r.readInt48(Endian.Little));
        assertEquals((1L << 48) - 1, r.readUint48(Endian.Little));
        assertEquals(123456789, r.readInt48(Endian.Big));
        // Direct writer truncates to 48 bits (range checks live in the typed path).
        WireWriter w2 = new WireWriter();
        w2.writeInt48((1L << 47) + 5, Endian.Little);
        assertEquals(-(1L << 47) + 5, new WireReader(w2.toBytes()).readInt48(Endian.Little));
    }

    @Test
    void float16RoundTrips() {
        float[] values = { 0f, 1.5f, -2f, 65504f, 0.00006103515625f, -0.000000059604644775390625f };
        for (float v : values) {
            assertEquals(v, Float16Util.f16BitsToF32(Float16Util.f32ToF16Bits(v)), 0.0f);
        }
        assertEquals(Float.POSITIVE_INFINITY,
                Float16Util.f16BitsToF32(Float16Util.f32ToF16Bits(Float.POSITIVE_INFINITY)), 0.0f);
    }

    @Test
    void guidNetLayout() {
        ScribeGuid guid = ScribeGuid.parse("00112233-4455-6677-8899-aabbccddeeff");
        assertArrayEquals(new byte[] {
                0x33, 0x22, 0x11, 0x00, 0x55, 0x44, 0x77, 0x66,
                (byte) 0x88, (byte) 0x99, (byte) 0xaa, (byte) 0xbb,
                (byte) 0xcc, (byte) 0xdd, (byte) 0xee, (byte) 0xff }, guid.asBytes());
        assertEquals("00112233-4455-6677-8899-aabbccddeeff", guid.toString());
        assertEquals(guid, ScribeGuid.fromBytes(guid.asBytes()));
    }

    @Test
    void decimalBitsStrings() {
        String[] texts = { "0", "1.5", "-123.4500", "79228162514264337593543950335", "0.001" };
        for (String s : texts) {
            BigDecimal d = ScribeDecimal.parse(s);
            assertEquals(s, d.toPlainString());
            long[] bits = ScribeDecimal.toBits(d);
            assertEquals(s, ScribeDecimal.fromBits(bits[0], bits[1], bits[2], bits[3]).toPlainString());
        }
        assertArrayEquals(new long[] { 15, 0, 0, 1L << 16 },
                ScribeDecimal.toBits(ScribeDecimal.parse("1.5")));
    }

    @Test
    void lz4BlockCodec() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            sb.append("the quick brown fox jumps over the lazy dog ");
        }
        byte[] payload = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] block = Lz4.encodeLz4Block(payload);
        assertArrayEquals(payload, Lz4.decodeLz4Block(block, payload.length, 1_000_000));

        byte[] matchBlock = new byte[] { 0x20, 0x61, 0x62, 0x02, 0x00, 0x00 };
        assertEquals("ababab", new String(Lz4.decodeLz4Block(matchBlock, 6, 1_000_000), StandardCharsets.UTF_8));
        assertThrows(ScribeFormatException.class,
                () -> Lz4.decodeLz4Block(new byte[] { 0x10, 0x61 }, 5, 1_000_000));

        byte[] repetitive = new byte[10_000];
        Arrays.fill(repetitive, (byte) 7);
        byte[] encoded = Lz4.encodeLz4Block(repetitive);
        assertTrue(encoded.length < 100, "expected strong compression, got " + encoded.length);
        assertArrayEquals(repetitive, Lz4.decodeLz4Block(encoded, repetitive.length, 1_000_000));

        assertArrayEquals(new byte[0], Lz4.decodeLz4Block(Lz4.encodeLz4Block(new byte[0]), 0, 1_000_000));
    }

    @Test
    void lz4ConverterFieldRoundTrips() {
        ModelDef model = ScribeModel.defineModel(new ModelDef("Lz4Packet",
                new FieldDef("Blob", 0, TypeOptions.bytes().withConverter(ScribeConverters.lz4Converter()))));
        Map<String, Object> value = row("Blob",
                "compressible compressible compressible".getBytes(StandardCharsets.UTF_8));
        Map<String, Object> back = ScribeModel.deserialize(model, ScribeModel.serialize(model, value));
        assertArrayEquals((byte[]) value.get("Blob"), (byte[]) back.get("Blob"));

        Map<String, Object> empty = row("Blob", new byte[0]);
        Map<String, Object> emptyBack = ScribeModel.deserialize(model, ScribeModel.serialize(model, empty));
        assertEquals(0, ((byte[]) emptyBack.get("Blob")).length);
    }

    @Test
    void brotliConverterWithoutCodec() {
        ModelDef model = ScribeModel.defineModel(new ModelDef("BrotliPacket",
                new FieldDef("Data", 0, TypeOptions.bytes()
                        .withConverter(Brotli.makeBrotliConverter(1_000_000, null)))));
        Map<String, Object> value = row("Data", "compressible data ".repeat(20).getBytes(StandardCharsets.UTF_8));
        String m = msg(() -> ScribeModel.serialize(model, value), ScribeFormatException.class);
        assertTrue(m.contains("codec"), m);
    }

    // ---------------------------------------------------------------- framing

    private static List<byte[]> readAllFrames(byte[] bytes, ScribeFramingOptions options) {
        List<byte[]> out = new ArrayList<byte[]>();
        int offset = 0;
        while (offset < bytes.length) {
            ScribeFraming.ReadResult r = ScribeFraming.readMessageFrame(bytes, offset, options);
            out.add(r.payload);
            offset = r.nextOffset;
        }
        return out;
    }

    @Test
    void messageFramingRoundTrips() {
        ScribeFramingOptions opts = ScribeFramingOptions.defaults();
        byte[] f1 = ScribeFraming.writeMessageFrame(new byte[] { 1, 2, 3 }, opts);
        byte[] f2 = ScribeFraming.writeMessageFrame("second".getBytes(StandardCharsets.UTF_8), opts);
        byte[] both = new byte[f1.length + f2.length];
        System.arraycopy(f1, 0, both, 0, f1.length);
        System.arraycopy(f2, 0, both, f1.length, f2.length);
        List<byte[]> frames = readAllFrames(both, opts);
        assertEquals(2, frames.size());
        assertArrayEquals(new byte[] { 1, 2, 3 }, frames.get(0));
        assertEquals("second", new String(frames.get(1), StandardCharsets.UTF_8));
        assertThrows(ScribeTruncatedInputException.class,
                () -> ScribeFraming.readMessageFrame(new byte[] { 5, 0, 0, 0, 1 }, 0, opts));
    }

    @Test
    void framingPrefixVariants() {
        ScribeFramingOptions opts8 = ScribeFramingOptions.defaults().withPrefix(ScribeFrameLengthPrefix.U8);
        byte[] bytes = ScribeFraming.writeMessageFrame(new byte[] { 1, 2, 3 }, opts8);
        assertArrayEquals(new byte[] { 3, 1, 2, 3 }, bytes);
        assertEquals(1, readAllFrames(bytes, opts8).size());
        assertThrows(ScribeFormatException.class, () -> ScribeFraming.writeMessageFrame(new byte[300], opts8));

        ScribeFramingOptions opts16 = ScribeFramingOptions.defaults()
                .withPrefix(ScribeFrameLengthPrefix.U16).withEndian(Endian.Big);
        byte[] payload300 = new byte[300];
        Arrays.fill(payload300, (byte) 7);
        byte[] b16 = ScribeFraming.writeMessageFrame(payload300, opts16);
        assertEquals(0x01, b16[0]);
        assertEquals(0x2c, b16[1]);
        assertArrayEquals(payload300, readAllFrames(b16, opts16).get(0));
        assertThrows(ScribeFormatException.class, () -> ScribeFraming.writeMessageFrame(new byte[70_000], opts16));
    }

    @Test
    void modelMessageFramingRoundTrips() {
        ModelDef model = goldenPrimitives();
        ScribeFramingOptions opts = ScribeFramingOptions.defaults();
        Map<String, Object> value = row("A", Integer.valueOf(1), "B", Integer.valueOf(2),
                "C", Long.valueOf(3), "D", Integer.valueOf(4), "E", "x", "F", Boolean.TRUE);
        byte[] bytes = ScribeFraming.writeMessage(model, value, opts);
        Map<String, Object> back = ScribeFraming.readMessage(model, bytes, opts);
        assertInt(back, "A", 1);
        assertStr(back, "E", "x");
    }

    @Test
    void lz4CompressedFrames() {
        ScribeFramingOptions opts = ScribeFramingOptions.defaults().withCompression(ScribeFrameCompression.Lz4);
        byte[] payload = "compressible compressible compressible payload payload"
                .getBytes(StandardCharsets.UTF_8);
        byte[] f1 = ScribeFraming.writeMessageFrame(payload, opts);
        byte[] f2 = ScribeFraming.writeMessageFrame(new byte[0], opts);
        byte[] both = new byte[f1.length + f2.length];
        System.arraycopy(f1, 0, both, 0, f1.length);
        System.arraycopy(f2, 0, both, f1.length, f2.length);
        List<byte[]> frames = readAllFrames(both, opts);
        assertEquals(2, frames.size());
        assertArrayEquals(payload, frames.get(0));
        assertEquals(0, frames.get(1).length);
        assertArrayEquals(new byte[] { 0, 0 }, ScribeFraming.compressFramePayload(new byte[0], 1_000_000));
        assertArrayEquals(new byte[0], ScribeFraming.decompressFramePayload(new byte[] { 0, 0 }, 1_000_000));
        assertThrows(ScribeFormatException.class,
                () -> ScribeFraming.decompressFramePayload(new byte[] { 0, 0, 9 }, 1_000_000));
        assertThrows(ScribeFormatException.class,
                () -> ScribeFraming.decompressFramePayload(ScribeFraming.compressFramePayload(payload, 1_000_000), 4));
    }

    @Test
    void taggedEnvelopes() {
        byte[] bytes = ScribeFraming.writeTagged(Arrays.asList(
                new ScribeTaggedField(7, new byte[] { 9 }),
                new ScribeTaggedField(1, new byte[] { 1, 2 })));
        List<ScribeTaggedField> all = ScribeFraming.readAllFields(bytes, new TaggedOptions());
        assertEquals(2, all.size());
        assertEquals(1, all.get(0).tag);
        assertArrayEquals(new byte[] { 1, 2 }, all.get(0).payload);
        assertEquals(7, all.get(1).tag);

        String m1 = msg(() -> ScribeFraming.writeTagged(Arrays.asList(new ScribeTaggedField(0, new byte[] { 1 }))),
                ScribeFormatException.class);
        assertTrue(m1.contains("reserved tag 0"), m1);

        TaggedOptions reserved = new TaggedOptions(Arrays.asList(Integer.valueOf(3)));
        String m2 = msg(() -> ScribeFraming.writeTaggedWithOptions(
                Arrays.asList(new ScribeTaggedField(3, new byte[] { 1 })), reserved), ScribeFormatException.class);
        assertTrue(m2.contains("reserved"), m2);

        WireWriter w = new WireWriter();
        w.writeU32(1, Endian.Little);
        w.writeU32(1, Endian.Little);
        w.writeU8(0xaa);
        TaggedOptions reserved1 = new TaggedOptions(Arrays.asList(Integer.valueOf(1)));
        String m3 = msg(() -> ScribeFraming.readAllFields(w.toBytes(), reserved1), ScribeFormatException.class);
        assertTrue(m3.contains("reserved"), m3);
    }

    @Test
    void taggedPreservation() {
        byte[] bytes = ScribeFraming.writeTagged(Arrays.asList(
                new ScribeTaggedField(2, new byte[] { 20 }),
                new ScribeTaggedField(1, new byte[] { 10, 11 }),
                new ScribeTaggedField(9, new byte[] { 90 })));
        List<ScribeTaggedField> fields = ScribeFraming.readAllFields(bytes, new TaggedOptions());
        assertEquals(3, fields.size());
        assertEquals(1, fields.get(0).tag);
        assertArrayEquals(new byte[] { 10, 11 }, fields.get(0).payload);

        byte[] rewritten = ScribeFraming.writeAllFields(fields, new TaggedOptions());
        List<ScribeTaggedField> reread = ScribeFraming.readAllFields(rewritten, new TaggedOptions());
        assertEquals(3, reread.size());
        assertArrayEquals(new byte[] { 10, 11 }, reread.get(0).payload);

        List<ScribeTaggedField> changed = Arrays.asList(
                new ScribeTaggedField(1, new byte[] { 10, 11 }),
                new ScribeTaggedField(2, new byte[] { 21 }));
        List<ScribeTaggedField> back = ScribeFraming.readAllFields(
                ScribeFraming.writeAllFields(changed, new TaggedOptions()), new TaggedOptions());
        assertArrayEquals(new byte[] { 21 }, back.get(1).payload);

        assertThrows(ScribeFormatException.class, () -> ScribeFraming.writeAllFields(Arrays.asList(
                new ScribeTaggedField(2, new byte[0]), new ScribeTaggedField(1, new byte[0])), new TaggedOptions()));
        assertThrows(ScribeFormatException.class, () -> ScribeFraming.writeAllFields(
                Arrays.asList(new ScribeTaggedField(0, new byte[0])), new TaggedOptions()));
    }

    // ---------------------------------------------------------------- unions/when

    private static UnionDef shapeUnion() {
        ModelDef circle = ScribeModel.defineModel(new ModelDef("Circle",
                new FieldDef("Radius", 0, TypeOptions.scalar(ScalarType.Float64))));
        ModelDef label = ScribeModel.defineModel(new ModelDef("Label",
                new FieldDef("Text", 0, TypeOptions.string())));
        UnionDef shape = new UnionDef("Shape");
        shape.addCase(1, circle);
        shape.addCase(2, label);
        return shape;
    }

    @Test
    void unionsRoundTripByTag() {
        UnionDef shape = shapeUnion();
        TypeOptions ty = TypeOptions.union(shape);
        Typed.Env env = new Typed.Env(Endian.Little, ScribeLengthPrefix.VarUInt32);
        CodecContext ctx = CodecContext.create();
        UnionValue value = new UnionValue(2, row("Text", "hi"));
        WireWriter w = new WireWriter();
        Typed.writeTyped(w, ty, value, env, ctx, null, null);
        Object back = Typed.readTyped(new WireReader(w.toBytes()), ty, env, ctx, null, null);
        assertTrue(back instanceof UnionValue);
        UnionValue uv = (UnionValue) back;
        assertEquals(2, uv.tag);
        assertEquals("hi", uv.row.get("Text"));

        WireReader r9 = new WireReader(new byte[] { 9 });
        String m = msg(() -> Typed.readTyped(r9, ty, env, ctx, null, null), ScribeFormatException.class);
        assertTrue(m.contains("Unknown union tag 9"), m);
    }

    @Test
    void whenWithEnumLiteral() {
        EnumDef mode = new EnumDef("ModeKind", ScalarType.Int32);
        mode.withValue("Off", 0).withValue("On", 1);
        ModelDef model = ScribeModel.defineModel(new ModelDef("ModePacket",
                new FieldDef("Mode", 0, TypeOptions.enumDef(mode)),
                new FieldDef("Extra", 1, TypeOptions.string()).withWhen("Mode == On")));
        Map<String, Object> on = ScribeModel.deserialize(model,
                ScribeModel.serialize(model, row("Mode", Integer.valueOf(1), "Extra", "yes")));
        assertInt(on, "Mode", 1);
        assertStr(on, "Extra", "yes");
        Map<String, Object> off = ScribeModel.deserialize(model,
                ScribeModel.serialize(model, row("Mode", Integer.valueOf(0), "Extra", "yes")));
        assertInt(off, "Mode", 0);
        assertStr(off, "Extra", "");
    }

    @Test
    void countFromMismatchThrows() {
        ModelDef model = goldenFraming();
        Map<String, Object> bad = row("Length", Long.valueOf(9), "Payload", new byte[] { 1 },
                "Tag", new byte[0], "Check", Integer.valueOf(0));
        String m = msg(() -> ScribeModel.serialize(model, bad), ScribeFormatException.class);
        assertTrue(m.contains("CountFrom"), m);
    }

    @Test
    void truncatedGoldenThrows() {
        ModelDef model = goldenPrimitives();
        byte[] bytes = vector("G1_Primitives.bin");
        assertThrows(ScribeTruncatedInputException.class,
                () -> ScribeModel.deserialize(model, Arrays.copyOf(bytes, bytes.length - 1)));
        assertThrows(ScribeTruncatedInputException.class,
                () -> ScribeModel.deserialize(model, new byte[0]));
    }

    @Test
    void robustnessTruncationsAndCorruptions() {
        Object[][] cases = {
                { "G1_Primitives.bin", goldenPrimitives() },
                { "G2_Collections.bin", goldenCollections() },
                { "G3_Bits.bin", goldenBits() },
                { "G4_Framing.bin", goldenFraming() },
        };
        for (Object[] c : cases) {
            String file = (String) c[0];
            ModelDef model = (ModelDef) c[1];
            byte[] bytes = vector(file);
            for (int len = 0; len < bytes.length; len++) {
                try {
                    ScribeModel.deserialize(model, Arrays.copyOf(bytes, len));
                } catch (ScribeFormatException | ScribeTruncatedInputException expected) {
                    // typed failures only
                } catch (RuntimeException e) {
                    throw new AssertionError(file + " truncated@" + len + ": unexpected " + e);
                }
            }
            for (int i = 0; i < bytes.length; i++) {
                byte[] copy = bytes.clone();
                copy[i] ^= (byte) 0xff;
                try {
                    ScribeModel.deserialize(model, copy);
                } catch (ScribeFormatException | ScribeTruncatedInputException expected) {
                    // typed failures only
                } catch (RuntimeException e) {
                    throw new AssertionError(file + " corrupt@" + i + ": unexpected " + e);
                }
            }
        }
    }

    // ---------------------------------------------------------------- layout

    private static final String HASH_NS = "StreamScribe.Tests.Serialization.";

    private static ModelDef hashPrimitives() {
        return new ModelDef(HASH_NS + "GoldenPrimitives",
                new FieldDef("A", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("B", 1, TypeOptions.scalar(ScalarType.UInt16).withEndian(Endian.Big)),
                new FieldDef("C", 2, TypeOptions.scalar(ScalarType.UInt32).withFormat(IntFormat.VarUInt32)),
                new FieldDef("D", 3, TypeOptions.scalar(ScalarType.Int32).withFormat(IntFormat.Int24)),
                new FieldDef("E", 4, TypeOptions.string()),
                new FieldDef("F", 5, TypeOptions.scalar(ScalarType.Bool)));
    }

    private static ModelDef hashBits() {
        return new ModelDef(HASH_NS + "GoldenBits",
                new FieldDef("Kind", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(0, 2),
                new FieldDef("Flags", 0, TypeOptions.scalar(ScalarType.UInt32)).withBits(2, 3));
    }

    private static ModelDef hashFraming() {
        return new ModelDef(HASH_NS + "GoldenFraming",
                new FieldDef("Length", 0, TypeOptions.scalar(ScalarType.UInt32)),
                new FieldDef("Payload", 1, TypeOptions.bytes()).withCountFrom("Length"),
                new FieldDef("Tag", 2, TypeOptions.bytes().withFixedLength(4)),
                new FieldDef("Check", 3, TypeOptions.scalar(ScalarType.UInt16)).withPadAfter(2));
    }

    private static ModelDef hashCrc() {
        return new ModelDef(HASH_NS + "GoldenCrc",
                new FieldDef("Length", 0, TypeOptions.scalar(ScalarType.UInt32)),
                new FieldDef("Data", 1, TypeOptions.bytes()).withCountFrom("Length"),
                new FieldDef("Checksum", 2, TypeOptions.scalar(ScalarType.UInt32)
                        .withConverter(ScribeConverters.crc32Converter())));
    }

    private static ModelDef hashWhen() {
        return new ModelDef(HASH_NS + "GoldenWhen",
                new FieldDef("Armed", 0, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Yield", 1, TypeOptions.scalar(ScalarType.Int32)).withWhen("Armed"));
    }

    private static ModelDef hashWhenPacket() {
        return new ModelDef(HASH_NS + "WhenPacket",
                new FieldDef("HasPayload", 0, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Payload", 1, TypeOptions.scalar(ScalarType.Int32)).withWhen("HasPayload"),
                new FieldDef("Trailer", 2, TypeOptions.scalar(ScalarType.Byte)));
    }

    @Test
    void layoutHashGoldens() {
        assertEquals("125efb6934e78486", Layout.layoutHash(LayoutTarget.ofModel(hashPrimitives())));
        assertEquals("563edc108ec328cd", Layout.layoutHash(LayoutTarget.ofModel(hashBits())));
        assertEquals("4d80503106e2898a", Layout.layoutHash(LayoutTarget.ofModel(hashCrc())));
        assertEquals("6256d2ecf581bd43", Layout.layoutHash(LayoutTarget.ofModel(hashWhen())));
        assertEquals("d94e10cfc6ccdcaa", Layout.layoutHash(LayoutTarget.ofModel(hashWhenPacket())));
        assertEquals("ec201b9ca927f975", Layout.layoutHash(LayoutTarget.ofModel(hashFraming())));
        assertEquals(Layout.layoutHash(LayoutTarget.ofModel(hashBits())),
                Layout.fingerprint(LayoutTarget.ofModel(hashBits())));
        assertNotEquals(Layout.layoutHash(LayoutTarget.ofModel(hashBits())),
                Layout.layoutHash(LayoutTarget.ofModel(hashPrimitives())));
    }

    @Test
    void dumpLayoutDescribes() {
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(hashWhen())).contains("when Armed"));
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(hashBits())).contains("bits 2+3 of 8 (Little)"));
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(hashFraming())).contains("count from Length"));
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(hashFraming())).contains("fixed 4"));
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(hashCrc()))
                .contains("converter StreamScribe.Serialization.ScribeCrc32Converter"));
        assertThrows(ScribeHandshakeException.class,
                () -> Layout.ensureCompatible(LayoutTarget.ofModel(hashBits()), "0000000000000000"));
        Layout.ensureCompatible(LayoutTarget.ofModel(hashBits()),
                Layout.layoutHash(LayoutTarget.ofModel(hashBits())));
    }

    @Test
    void listKindHashesDifferently() {
        ModelDef asArray = new ModelDef("Bag",
                new FieldDef("Items", 0, TypeOptions.array(TypeOptions.scalar(ScalarType.Int32))));
        TypeOptions listTy = TypeOptions.array(TypeOptions.scalar(ScalarType.Int32))
                .withCollection(CollectionKind.List);
        ModelDef asList = new ModelDef("Bag", new FieldDef("Items", 0, listTy));
        assertNotEquals(Layout.layoutHash(LayoutTarget.ofModel(asArray)),
                Layout.layoutHash(LayoutTarget.ofModel(asList)));
        assertEquals(Layout.dumpLayout(LayoutTarget.ofModel(asArray)),
                Layout.dumpLayout(LayoutTarget.ofModel(asList)));
    }

    // ---------------------------------------------------------------- schema

    private static ModelDef schemaCustomer() {
        return new ModelDef("SchemaCustomer",
                new FieldDef("Name", 0, TypeOptions.string()),
                new FieldDef("Level", 1, TypeOptions.scalar(ScalarType.Int32)).withOptional(true));
    }

    private static ModelDef schemaOrder() {
        return ScribeModel.defineModel(new ModelDef("SchemaOrder",
                new FieldDef("Id", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("Customer", 1, TypeOptions.model(schemaCustomer())),
                new FieldDef("Raw", 2, TypeOptions.bytes()).withCountFrom("Id"),
                new FieldDef("HasNote", 3, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Note", 4, TypeOptions.string()).withWhen("HasNote")));
    }

    @Test
    void schemaExports() {
        LayoutTarget order = LayoutTarget.ofModel(schemaOrder());
        LayoutTarget customer = LayoutTarget.ofModel(schemaCustomer());

        String schema = ScribeSchema.toJsonSchema(order);
        assertTrue(schema.contains("\"$schema\":\"https://json-schema.org/draft/2020-12/schema\""), schema);
        assertTrue(schema.contains("\"title\":\"SchemaOrder\""));
        assertTrue(schema.contains("\"Id\":{\"type\":\"integer\"}"));
        assertTrue(schema.contains("\"Customer\":{\"$ref\":\"#/$defs/SchemaCustomer\"}"));
        assertTrue(schema.contains("\"Raw\":{\"type\":\"string\",\"contentEncoding\":\"base64\"}"));
        assertTrue(schema.contains("\"required\":[\"Id\",\"Customer\",\"Raw\",\"HasNote\"]"));
        assertTrue(schema.contains("\"$defs\":{\"SchemaCustomer\":{\"type\":\"object\""));
        assertTrue(ScribeSchema.toJsonSchema(customer).contains("\"required\":[\"Name\"]"));

        String ts = ScribeSchema.toTypeScript(order);
        assertTrue(ts.contains("export interface SchemaOrder {"));
        assertTrue(ts.contains("Id: number;"));
        assertTrue(ts.contains("Customer: SchemaCustomer;"));
        assertTrue(ts.contains("Raw: Uint8Array;"));
        assertTrue(ts.contains("HasNote: boolean;"));
        assertTrue(ts.contains("Note?: string;"));
        assertTrue(ts.contains("export interface SchemaCustomer {"));
        assertTrue(ts.contains("Level?: number;"));

        String py = ScribeSchema.toPython(order);
        assertTrue(py.contains("class SchemaOrder:"));
        assertTrue(py.contains("Note: Optional[str]"));
        assertTrue(py.contains("Raw: bytes"));
        String go = ScribeSchema.toGo(order);
        assertTrue(go.contains("type SchemaOrder struct {"));
        assertTrue(go.contains("Note *string"));
        String rust = ScribeSchema.toRust(order);
        assertTrue(rust.contains("pub struct SchemaOrder {"));
        assertTrue(rust.contains("pub Note: Option<String>,"));
        String dart = ScribeSchema.toDart(order);
        assertTrue(dart.contains("class SchemaOrder {"));
        assertTrue(dart.contains("final String? Note;"));
        assertTrue(dart.contains("factory SchemaOrder.fromJson"));
        String kotlin = ScribeSchema.toKotlin(order);
        assertTrue(kotlin.contains("data class SchemaOrder("));
        assertTrue(kotlin.contains("val Note: String? = null,"));

        String cs = ScribeSchema.toCSharp(order);
        assertTrue(cs.contains("public sealed partial class SchemaOrder"));
        assertTrue(cs.contains("[ScribeField(0)] public int Id { get; set; }"));
        assertTrue(cs.contains("[ScribeField(2, CountFrom = nameof(Id))] public byte[] Raw { get; set; } = [];"));
        assertTrue(cs.contains("[ScribeField(1, Optional = true)] public int Level { get; set; }"));

        LayoutTarget styled = LayoutTarget.ofModel(ScribeModel.defineModel(new ModelDef("Styled",
                new FieldDef("Amount", 0, TypeOptions.scalar(ScalarType.Int32).withFormat(IntFormat.VarUInt32)),
                new FieldDef("Label", 1, TypeOptions.string()
                        .withPrefix(ScribeLengthPrefix.U16).withEncoding(ScribeTextEncoding.Latin1)))));
        String styledCs = ScribeSchema.toCSharp(styled);
        assertTrue(styledCs.contains("[ScribeField(0, Format = ScribeFormat.VarUInt32)] public int Amount { get; set; }"));
        assertTrue(styledCs.contains("LengthPrefix = ScribeLengthPrefix.U16"));
        assertTrue(styledCs.contains("TextEncoding = ScribeTextEncoding.Latin1"));

        String proto = ScribeSchema.toProto(order);
        assertTrue(proto.contains("syntax = \"proto3\";"));
        assertTrue(proto.contains("message SchemaOrder {"));
        assertTrue(proto.contains("int32 Id = 1;"));
        assertTrue(proto.contains("optional int32 Level = 2;"));
        assertTrue(proto.contains("string Note = 5; // present when HasNote"));

        String tsModel = ScribeSchema.toTypeScriptModel(order);
        assertTrue(tsModel.contains("import { defineModel } from '@mar3ksoftware/streamscribe';"));
        assertTrue(tsModel.contains("export const SchemaCustomer = defineModel({"));
        assertTrue(tsModel.contains("{ name: 'Id', order: 0, type: 'int32' }"));
        assertTrue(tsModel.contains("{ name: 'Customer', order: 1, type: 'model', model: SchemaCustomer }"));
        assertTrue(tsModel.contains("{ name: 'Raw', order: 2, type: 'bytes', countFrom: 'Id' }"));
        assertTrue(tsModel.contains("{ name: 'Note', order: 4, type: 'string', when: 'HasNote' }"));
        assertTrue(tsModel.contains("{ name: 'Level', order: 1, type: 'int32', optional: true }"));
        assertTrue(tsModel.indexOf("export const SchemaCustomer") < tsModel.indexOf("export const SchemaOrder"));

        String pyModel = ScribeSchema.toPythonModel(order);
        assertTrue(pyModel.contains("scribe_field, scribe_model"));
        assertTrue(pyModel.contains("class SchemaOrder:"));
        assertTrue(pyModel.contains("Id: int = scribe_field(order = 0)"));
        assertTrue(pyModel.contains("Customer: SchemaCustomer = scribe_field(order = 1)"));
        assertTrue(pyModel.contains("Raw: bytes = scribe_field(order = 2, count_from = \"Id\")"));
        assertTrue(pyModel.contains("Note: Optional[str] = scribe_field(order = 4, when = \"HasNote\")"));

        String goModel = ScribeSchema.toGoModel(order);
        assertTrue(goModel.contains("package schema"));
        assertTrue(goModel.contains("type SchemaOrder struct {"));
        assertTrue(goModel.contains("`scribe:\"2,countfrom=Id\"`"));
        assertTrue(goModel.contains("`scribe:\"4,when=HasNote\"`"));
    }

    // ---------------------------------------------------------------- named converters

    private static final class AddOneConverter implements ScribeConverter {
        @Override
        public String name() {
            return "test-suite/add-one";
        }

        @Override
        public void write(WireWriter writer, Object value, ConverterContext ctx) {
            Long v = Primitives.valueToLong(value);
            writer.writeU32((v == null ? 0 : v.longValue()) + 1, Endian.Little);
        }

        @Override
        public Object read(WireReader reader, ConverterContext ctx) {
            return Long.valueOf(reader.readU32(Endian.Little) - 1);
        }
    }

    @Test
    void namedConverterRegistry() {
        ScribeConverters.clearNamedForTests();
        ScribeConverters.register("test-suite/add-one", new AddOneConverter(), "int32");
        assertThrows(ScribeFormatException.class,
                () -> ScribeConverters.register("test-suite/add-one", new AddOneConverter(), "int32"));

        ModelDef model = ScribeModel.defineModel(new ModelDef("InlinePacket",
                new FieldDef("Id", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("Offset", 1, TypeOptions.scalar(ScalarType.Int32)
                        .withConverterName("test-suite/add-one"))));
        Map<String, Object> value = row("Id", Integer.valueOf(1), "Offset", Integer.valueOf(5));
        Map<String, Object> back = ScribeModel.deserialize(model, ScribeModel.serialize(model, value));
        assertInt(back, "Id", 1);
        assertInt(back, "Offset", 5);
        assertTrue(Layout.dumpLayout(LayoutTarget.ofModel(model))
                .contains("inline converter 'test-suite/add-one'"));
        assertTrue(ScribeDebug.inspect(LayoutTarget.ofModel(model), ScribeModel.serialize(model, value))
                .contains(".Offset : inline converter 'test-suite/add-one' = 5"));

        ModelDef unknown = ScribeModel.defineModel(new ModelDef("UnknownConvPacket",
                new FieldDef("X", 0, TypeOptions.scalar(ScalarType.Int32)
                        .withConverterName("test-suite/never-registered"))));
        String m = msg(() -> ScribeModel.serialize(unknown, row("X", Integer.valueOf(1))),
                ScribeFormatException.class);
        assertTrue(m.contains("unknown inline converter"), m);
        ScribeConverters.clearNamedForTests();
    }

    // ---------------------------------------------------------------- baselines

    private static List<LayoutTarget> baselineRoots(ModelDef doc, UnionDef shape) {
        return Arrays.asList(LayoutTarget.ofModel(doc), LayoutTarget.ofUnion(shape));
    }

    private static Map.Entry<ModelDef, UnionDef> baselineModels() {
        ModelDef circle = new ModelDef("BaselineCircle",
                new FieldDef("Radius", 0, TypeOptions.scalar(ScalarType.Float64)));
        ModelDef square = new ModelDef("BaselineSquare",
                new FieldDef("Side", 0, TypeOptions.scalar(ScalarType.Float64)));
        UnionDef shape = new UnionDef("BaselineShape");
        shape.addCase(1, circle);
        shape.addCase(2, square);
        ModelDef doc = new ModelDef("BaselineDoc",
                new FieldDef("Title", 0, TypeOptions.string()),
                new FieldDef("Shape", 1, TypeOptions.union(shape)),
                new FieldDef("Count", 2, TypeOptions.scalar(ScalarType.UInt32)),
                new FieldDef("Note", 3, TypeOptions.string()).withOptional(true));
        return new java.util.AbstractMap.SimpleEntry<ModelDef, UnionDef>(doc, shape);
    }

    @Test
    void baselineDumpAndVerify() {
        Map.Entry<ModelDef, UnionDef> pair = baselineModels();
        ModelDef doc = pair.getKey();
        UnionDef shape = pair.getValue();
        List<LayoutTarget> roots = baselineRoots(doc, shape);
        String baseline = ScribeDebug.dumpBaseline(roots);
        String expected = String.join("\n",
                "# StreamScribe wire baseline v1. Lines: 'Type.Member: Order' and 'Type#tag: Case'.",
                "# Regenerate with ScribeDebug.DumpBaseline() only for intentional protocol changes and review the diff.",
                "BaselineCircle.Radius: 0",
                "BaselineDoc.Title: 0",
                "BaselineDoc.Shape: 1",
                "BaselineDoc.Count: 2",
                "BaselineDoc.Note: 3",
                "BaselineShape#1: BaselineCircle",
                "BaselineShape#2: BaselineSquare",
                "BaselineSquare.Side: 0");
        assertEquals(expected, baseline);
        assertEquals(baseline, ScribeDebug.dumpBaseline(
                Arrays.asList(LayoutTarget.ofUnion(shape), LayoutTarget.ofModel(doc))));
        ScribeDebug.verifyBaseline(baseline, roots);

        ModelDef noTitle = new ModelDef(doc.name, new ArrayList<FieldDef>());
        for (FieldDef f : doc.fields) {
            if (!f.name.equals("Title")) {
                noTitle.fields.add(f);
            }
        }
        String m1 = msg(() -> ScribeDebug.verifyBaseline(baseline,
                Arrays.asList(LayoutTarget.ofModel(noTitle), LayoutTarget.ofUnion(shape))),
                ScribeFormatException.class);
        assertTrue(m1.contains("was removed"), m1);

        String m2 = msg(() -> ScribeDebug.verifyBaseline(
                baseline.replace("BaselineDoc.Count: 2", "BaselineDoc.Count: 9"), roots),
                ScribeFormatException.class);
        assertTrue(m2.contains("moved from order"), m2);

        String m3 = msg(() -> ScribeDebug.verifyBaseline(
                baseline.replace("BaselineDoc.Title: 0\n", ""), roots), ScribeFormatException.class);
        assertTrue(m3.contains("new and required"), m3);

        ModelDef docV2 = new ModelDef(doc.name, doc.fields);
        docV2.fields.add(new FieldDef("Extra", 4, TypeOptions.string()).withOptional(true));
        ScribeDebug.verifyBaseline(baseline,
                Arrays.asList(LayoutTarget.ofModel(docV2), LayoutTarget.ofUnion(shape)));

        String m4 = msg(() -> ScribeDebug.verifyBaseline(
                baseline.replace("BaselineShape#2: BaselineSquare", "BaselineShape#2: BaselineCircle"), roots),
                ScribeFormatException.class);
        assertTrue(m4.contains("changed case set"), m4);

        String m5 = msg(() -> ScribeDebug.verifyBaseline("this is not a baseline",
                Arrays.asList(LayoutTarget.ofModel(doc))), ScribeFormatException.class);
        assertTrue(m5.contains("Malformed baseline"), m5);
    }

    @Test
    void baselinesMatchIsOrderInsensitive() {
        Map.Entry<ModelDef, UnionDef> pair = baselineModels();
        List<LayoutTarget> roots = baselineRoots(pair.getKey(), pair.getValue());
        String baseline = ScribeDebug.dumpBaseline(roots);
        assertTrue(ScribeDebug.baselinesMatch(baseline, baseline));
        String[] lines = baseline.split("\n");
        List<String> reversed = new ArrayList<String>();
        for (int i = lines.length - 1; i >= 0; i--) {
            reversed.add(lines[i]);
        }
        assertTrue(ScribeDebug.baselinesMatch(baseline, String.join("\n", reversed)));
        assertFalse(ScribeDebug.baselinesMatch(baseline,
                baseline.replace("BaselineDoc.Count: 2", "BaselineDoc.Count: 3")));
        assertThrows(ScribeFormatException.class, () -> ScribeDebug.baselinesMatch("nope", "also nope"));
    }

    // ---------------------------------------------------------------- inspect

    @Test
    void inspectTextDump() {
        ModelDef model = goldenPrimitives();
        LayoutTarget target = LayoutTarget.ofModel(model);
        byte[] bytes = ScribeModel.serialize(model, primitivesRow());
        String dump = ScribeDebug.inspect(target, bytes);
        assertTrue(dump.contains(".A : Int32 (Little) = 16909060"), dump);
        assertTrue(dump.contains(".B : UInt16 (Big) = 1286"));
        assertTrue(dump.contains(".E : string (Utf8, prefix VarUInt32) = \"Hi\""));
        assertTrue(dump.contains(".F : Boolean (Little) = True"));
        assertTrue(dump.contains("0000..0004"));
        assertTrue(ScribeDebug.inspect(target, Arrays.copyOf(bytes, 5)).contains("<truncated:"));
        byte[] trailing = Arrays.copyOf(bytes, bytes.length + 3);
        trailing[bytes.length] = 9;
        trailing[bytes.length + 1] = 9;
        trailing[bytes.length + 2] = 9;
        assertTrue(ScribeDebug.inspect(target, trailing).contains("trailing 3 byte(s) ignored"));

        ModelDef whenModel = ScribeModel.defineModel(new ModelDef("InspectWhen",
                new FieldDef("Armed", 0, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Yield", 1, TypeOptions.scalar(ScalarType.Int32)).withWhen("Armed"),
                new FieldDef("Level", 2, TypeOptions.scalar(ScalarType.Int32)).withOptional(true)));
        LayoutTarget whenTarget = LayoutTarget.ofModel(whenModel);
        byte[] offBytes = ScribeModel.serialize(whenModel,
                row("Armed", Boolean.FALSE, "Yield", Integer.valueOf(42), "Level", Integer.valueOf(7)));
        assertTrue(ScribeDebug.inspect(whenTarget, offBytes)
                .contains(".Yield : <absent: When 'Armed' was not true>"));
        byte[] onBytes = ScribeModel.serialize(whenModel,
                row("Armed", Boolean.TRUE, "Yield", Integer.valueOf(42), "Level", Integer.valueOf(7)));
        assertTrue(ScribeDebug.inspect(whenTarget, Arrays.copyOf(onBytes, 5))
                .contains(".Level : <absent: end of input>"));
        ModelDef bits = goldenBits();
        assertTrue(ScribeDebug.inspect(LayoutTarget.ofModel(bits),
                ScribeModel.serialize(bits, row("Kind", Long.valueOf(3), "Flags", Long.valueOf(5))))
                .contains("bits 2+3 of 8 (Little) = 5"));
    }

    @Test
    void inspectEntriesMirror() {
        ModelDef model = goldenPrimitives();
        LayoutTarget target = LayoutTarget.ofModel(model);
        Map<String, Object> value = row("A", Integer.valueOf(42), "B", Integer.valueOf(5),
                "C", Long.valueOf(300), "D", Integer.valueOf(-1), "E", "Hi", "F", Boolean.TRUE);
        byte[] bytes = ScribeModel.serialize(model, value);
        List<ScribeInspectEntry> entries = ScribeDebug.inspectEntries(target, bytes);
        String dump = ScribeDebug.inspect(target, bytes);
        assertEquals(dump.split("\n").length, entries.size());
        ScribeInspectEntry a = null;
        for (ScribeInspectEntry e : entries) {
            if (e.path.endsWith(".A")) {
                a = e;
            }
        }
        assertTrue(a != null);
        assertEquals(0, a.offset);
        assertEquals(4, a.endOffset);
        assertEquals("42", a.preview);
        assertTrue(a.description.contains("Int32"));
        assertFalse(a.isMarker);

        List<ScribeInspectEntry> truncated = ScribeDebug.inspectEntries(target, Arrays.copyOf(bytes, 5));
        ScribeInspectEntry last = truncated.get(truncated.size() - 1);
        assertTrue(last.isMarker);
        assertTrue(last.description.startsWith("truncated:"), last.description);
        assertEquals(-1, last.offset);

        ModelDef whenModel = ScribeModel.defineModel(new ModelDef("EntriesWhen",
                new FieldDef("Armed", 0, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Level", 1, TypeOptions.scalar(ScalarType.Int32)).withOptional(true)));
        byte[] wb = ScribeModel.serialize(whenModel,
                row("Armed", Boolean.TRUE, "Level", Integer.valueOf(7)));
        List<ScribeInspectEntry> absent = ScribeDebug.inspectEntries(
                LayoutTarget.ofModel(whenModel), Arrays.copyOf(wb, 1));
        ScribeInspectEntry level = null;
        for (ScribeInspectEntry e : absent) {
            if (e.path.endsWith(".Level")) {
                level = e;
            }
        }
        assertTrue(level != null);
        assertTrue(level.isMarker);
        assertTrue(level.description.startsWith("absent:"), level.description);
        assertEquals(-1, level.endOffset);
    }

    // ---------------------------------------------------------------- direct IO + streams

    @Test
    void directReaderWriter() {
        WireWriter w = new WireWriter();
        w.writeI32(0x01020304, Endian.Big);
        w.writeU16(0x0506, Endian.Little);
        w.writeI8(-5);
        w.writeStringU8("hi");
        w.writeStringU16("h\u00e9");
        w.writeStringU32("x");
        w.writeF16(1.5f, Endian.Little);
        byte[] bytes = w.toBytes();

        WireReader r = new WireReader(bytes);
        assertEquals(0x01020304, r.readI32(Endian.Big));
        assertEquals(0x0506, r.readU16(Endian.Little));
        assertEquals(-5, r.readI8());
        assertEquals("hi", r.readStringU8());
        assertEquals("h\u00e9", r.readStringU16());
        assertEquals("x", r.readStringU32());
        assertEquals(1.5f, r.readF16(Endian.Little), 0.0f);
        assertTrue(r.atEnd());
        assertEquals(null, r.tryReadU8());

        String m0 = msg(() -> new WireWriter().writeStringU8("x".repeat(256)), ScribeFormatException.class);
        assertTrue(m0.contains("exceeds U8 max"), m0);

        WireReader r2 = new WireReader(new byte[] { 1, 2, 3, 4, 5 });
        r2.align(4);
        assertEquals(0, r2.position());
        r2.moveBy(1);
        r2.align(4);
        assertEquals(4, r2.position());
        assertEquals(null, r2.tryReadBytes(2));
        assertEquals(4, r2.position());
        r2.setPosition(0);
        assertArrayEquals(new byte[] { 1, 2 }, r2.tryReadBytes(2));
        assertThrows(PointerOverflowException.class, () -> r2.setPosition(6));
        assertThrows(PointerOverflowException.class, () -> r2.moveBy(-3));

        WireReader r3 = new WireReader(new byte[] { 9, 8 });
        byte[] dest = new byte[2];
        r3.readExactlyInto(dest);
        assertArrayEquals(new byte[] { 9, 8 }, dest);
        String m = msg(() -> r3.readExactlyInto(dest), ScribeTruncatedInputException.class);
        assertTrue(m.contains("Cannot read 2 bytes at position 2 (got 0)"), m);

        byte[] text = "123456789".getBytes(StandardCharsets.UTF_8);
        WireReader r4 = new WireReader(text);
        r4.skip(3);
        assertEquals(0xcbf43926L, r4.crc32());
        assertEquals(0xe3069283L, r4.crc32c());
        assertEquals(0x31, r4.byteAt(0));
        assertArrayEquals(text, r4.toBytes());
    }

    @Test
    void writeObjectReadObjectSize() {
        ModelDef model = goldenPrimitives();
        Map<String, Object> value = row("A", Integer.valueOf(1), "B", Integer.valueOf(2),
                "C", Long.valueOf(3), "D", Integer.valueOf(4), "E", "x", "F", Boolean.TRUE);
        WireWriter w = new WireWriter();
        ScribeModel.writeObject(w, model, value, ScribeOptions.defaults());
        assertArrayEquals(ScribeModel.serialize(model, value), w.toBytes());
        assertEquals(ScribeModel.serialize(model, value).length,
                ScribeModel.serializedSize(model, value));

        WireReader r = new WireReader(ScribeModel.serialize(model, value));
        Map<String, Object> back = ScribeModel.readObject(r, model, ScribeOptions.defaults());
        assertInt(back, "A", 1);
        assertStr(back, "E", "x");
    }

    @Test
    void mutableAndImmutableStreams() {
        MutableStream stream = new MutableStream();
        stream.writeBytes(new byte[] { 0x44, 0x33, 0x22, 0x11 });
        stream.writeBytes(new byte[] { 2, 'O', 'k' });
        assertEquals(7, stream.length());
        assertEquals(7, stream.position());

        stream.setPosition(0);
        assertArrayEquals(new byte[] { 0x44, 0x33, 0x22, 0x11 }, stream.readBytes(4));
        stream.setPosition(0);
        stream.writeBytes(new byte[] { 0x66, 0x55 });
        assertEquals(0x66, stream.toBytes()[0]);
        assertEquals(0x55, stream.toBytes()[1]);
        assertEquals(7, stream.length());

        stream.fillWith(0xee);
        byte[] filled = new byte[7];
        Arrays.fill(filled, (byte) 0xee);
        assertArrayEquals(filled, stream.toBytes());

        MutableStream copy = stream.cloneStream();
        copy.setPosition(0);
        copy.writeBytes(new byte[] { 1 });
        assertEquals((byte) 0xee, stream.toBytes()[0]);

        ModelDef model = goldenPrimitives();
        Map<String, Object> value = primitivesRow();
        MutableStream ms = new MutableStream();
        ms.writeBytes(new byte[] { (byte) 0xee });
        ms.writeModel(model, value, ScribeOptions.defaults());
        assertEquals(1 + ScribeModel.serializedSize(model, value), ms.length());
        ms.setPosition(1);
        Map<String, Object> back = ms.readModel(model, ScribeOptions.defaults());
        assertInt(back, "A", 0x01020304);

        ImmutableStream im = new ImmutableStream(ScribeModel.serialize(model, value));
        assertEquals(ScribeModel.serializedSize(model, value), im.length());
        Map<String, Object> back2 = im.readModel(model, ScribeOptions.defaults());
        assertInt(back2, "A", 0x01020304);
    }

    @Test
    void streamBuilderConsumeOnce() {
        StreamBuilder builder = new StreamBuilder()
                .withMutable(MutableStream.fromBytes(new byte[] { 1, 2, 3 }));
        MutableStream mutable = builder.buildMutableStream();
        assertEquals(3, mutable.length());
        assertThrows(ContextNullException.class, builder::buildMutableStream);

        StreamBuilder empty = StreamBuilder.createStreamBuilder();
        assertThrows(ContextNullException.class, empty::buildMutableStream);
        assertThrows(ContextNullException.class, empty::buildImmutableStream);
        assertEquals(0, StreamBuilder.createMutableStream().length());
    }

    // ---------------------------------------------------------------- bit helpers

    @Test
    void bitPackHelpers() {
        int packed = BitPack.packU32(new int[][] { { 0b101, 3 }, { 0b11, 2 } });
        assertEquals(0b11101, packed);
        assertArrayEquals(new int[] { 0b101, 0b11 }, BitPack.unpackU32(packed, new int[] { 3, 2 }));
        assertEquals(0b11, BitPack.getBits(packed, 3, 2));
        assertEquals(0b1010000, BitPack.setBits(0, 4, 3, 0b101));
        assertEquals(0b111, BitPack.maskU32(3));
        assertEquals(-1, BitPack.maskU32(32));
        assertEquals(-1L, BitPack.maskU64(64));

        assertEquals(-3, BitPack.getSignedBits(0b101, 0, 3));
        assertEquals(0b101, BitPack.setSignedBits(0, 0, 3, -3));
        assertEquals(-3L, BitPack.getSignedBits64(0b101L, 0, 3));

        long packed64 = BitPack.packU64(new long[][] { { 5, 3 }, { 7, 3 } });
        assertEquals(61L, packed64);
        assertArrayEquals(new long[] { 5, 7 }, BitPack.unpackU64(packed64, new int[] { 3, 3 }));
        assertEquals(9L, BitPack.getBits64(BitPack.setBits64(0L, 10, 4, 9L), 10, 4));

        assertThrows(ScribeFormatException.class, () -> BitPack.getBits(0, 31, 2));
        // Java masks oversized fields like the Rust port (TS throws instead).
        assertEquals(0, BitPack.setBits(0, 0, 3, 8));
        assertThrows(ScribeFormatException.class,
                () -> BitPack.packU32(new int[][] { { 1, 33 } }));
    }

    @Test
    void bitwiseHelpers() {
        assertEquals(0xfd, Bitwise.clearBit(0xff, 1));
        assertEquals(32, Bitwise.setBit(0, 5));
        assertTrue(Bitwise.isBitSet(32, 5));
        assertFalse(Bitwise.isBitSet(32, 4));
        assertEquals(0b101, Bitwise.extractValue(0b110110, 2, 3));
        assertEquals(0b110000, Bitwise.insertValue(0, 4, 0b11));
        assertTrue(Bitwise.hasFlag(0b110, 0b100));
        assertFalse(Bitwise.hasFlag(0b110, 0b001));
        assertEquals(0b101, Bitwise.setFlag(0b100, 0b001));
        assertEquals(0b101, Bitwise.clearFlag(0b111, 0b010));
        assertEquals(1L << 40, Bitwise.setBit(0L, 40));
        assertEquals(0xffL, Bitwise.extractValue(0xffL << 8, 8, 8));
        assertThrows(ScribeFormatException.class, () -> Bitwise.clearBit(0, 32));
        assertThrows(ScribeFormatException.class, () -> Bitwise.isBitSet(0L, 64));
    }

    @Test
    void chunksPartition() {
        byte[] data = new byte[10];
        for (int i = 0; i < 10; i++) {
            data[i] = (byte) i;
        }
        List<MemoryChunk> chunks = MemoryChunks.generateChunks(4, data);
        assertEquals(3, chunks.size());
        assertEquals(0, chunks.get(0).position);
        assertEquals(4, chunks.get(1).position);
        assertEquals(8, chunks.get(2).position);
        assertEquals(4, chunks.get(0).data.length);
        assertEquals(2, chunks.get(2).data.length);
        assertArrayEquals(new byte[] { 4, 5, 6, 7 }, chunks.get(1).data);
        assertThrows(ScribeFormatException.class, () -> MemoryChunks.generateChunks(0, data));

        List<byte[]> pieces = new ArrayList<byte[]>();
        for (byte b : data) {
            pieces.add(new byte[] { b });
        }
        List<byte[]> regrouped = MemoryChunks.generateChunksFrom(3, pieces);
        assertEquals(4, regrouped.size());
        assertEquals(3, regrouped.get(0).length);
        assertEquals(1, regrouped.get(3).length);
        ByteArrayOutputStream flat = new ByteArrayOutputStream();
        for (byte[] c : regrouped) {
            flat.write(c, 0, c.length);
        }
        assertArrayEquals(data, flat.toByteArray());
    }

    @Test
    void interactivePointerBoundaries() {
        InteractivePointer pointer = new InteractivePointer(0, 3);
        assertEquals(0, pointer.current());
        pointer.advance();
        pointer.setOffset(2);
        assertEquals(3, pointer.current());
        assertThrows(PointerOverflowException.class, pointer::advance);
        pointer.regress();
        pointer.setPosition(0);
        assertEquals(0, pointer.current());
        assertThrows(PointerOverflowException.class, () -> pointer.setBoundaries(2, 5));
        pointer.setStartBoundary(0);
        pointer.setStopBoundary(2);
        assertEquals(2, pointer.stop());
        assertThrows(PointerOverflowException.class, () -> pointer.setOffset(3));
    }

    // ---------------------------------------------------------------- scanning

    @Test
    void scanFramesReports() {
        ScribeFramingOptions opts = ScribeFramingOptions.defaults();
        byte[] f1 = ScribeFraming.writeMessageFrame(new byte[] { 1, 2, 3 }, opts);
        byte[] f2 = ScribeFraming.writeMessageFrame(new byte[] { 4 }, opts);
        byte[] both = new byte[f1.length + f2.length];
        System.arraycopy(f1, 0, both, 0, f1.length);
        System.arraycopy(f2, 0, both, f1.length, f2.length);

        List<ScribeFrameInfo> frames = ScribeFraming.scanFrames(both, opts);
        assertEquals(2, frames.size());
        assertEquals(0, frames.get(0).index);
        assertEquals(0, frames.get(0).offset);
        assertEquals(4, frames.get(0).payloadOffset);
        assertEquals(3, frames.get(0).payloadLength);
        assertEquals(7, frames.get(0).totalLength);
        assertTrue(frames.get(0).complete);
        assertEquals(7, frames.get(1).offset);
        assertEquals(1, frames.get(1).payloadLength);
        assertTrue(frames.get(1).complete);

        List<ScribeFrameInfo> cutPayload = ScribeFraming.scanFrames(Arrays.copyOf(both, 6), opts);
        assertEquals(1, cutPayload.size());
        assertFalse(cutPayload.get(0).complete);
        assertEquals(3, cutPayload.get(0).payloadLength);

        byte[] one = ScribeFraming.writeMessageFrame(new byte[] { 9 }, opts);
        List<ScribeFrameInfo> cutHeader = ScribeFraming.scanFrames(Arrays.copyOf(one, 3), opts);
        assertEquals(1, cutHeader.size());
        assertFalse(cutHeader.get(0).complete);
        assertEquals(0, cutHeader.get(0).payloadLength);
        assertTrue(ScribeFraming.scanFrames(new byte[0], opts).isEmpty());

        ScribeFramingOptions beOpts = ScribeFramingOptions.defaults()
                .withPrefix(ScribeFrameLengthPrefix.U16).withEndian(Endian.Big);
        List<ScribeFrameInfo> be = ScribeFraming.scanFrames(new byte[] { 0x00, 0x03, 9, 8, 7 }, beOpts);
        assertEquals(1, be.size());
        assertEquals(2, be.get(0).payloadOffset);
        assertEquals(3, be.get(0).payloadLength);
        assertTrue(be.get(0).complete);
    }

    @Test
    void scanTaggedFieldsReports() {
        byte[] bytes = ScribeFraming.writeTagged(Arrays.asList(
                new ScribeTaggedField(1, new byte[] { (byte) 0xaa }),
                new ScribeTaggedField(3, new byte[] { (byte) 0xbb, (byte) 0xcc })));
        List<ScribeTaggedFieldInfo> fields = ScribeFraming.scanTaggedFields(bytes);
        assertEquals(2, fields.size());
        assertEquals(1, fields.get(0).tag);
        assertEquals(0, fields.get(0).offset);
        assertEquals(8, fields.get(0).payloadOffset);
        assertEquals(1, fields.get(0).payloadLength);
        assertTrue(fields.get(0).complete);
        assertEquals(3, fields.get(1).tag);
        assertEquals(9, fields.get(1).offset);
        assertEquals(2, fields.get(1).payloadLength);

        WireWriter w = new WireWriter();
        w.writeU32(3, Endian.Little);
        w.writeU32(1, Endian.Little);
        w.writeU8(7);
        w.writeU32(2, Endian.Little);
        w.writeU32(1, Endian.Little);
        w.writeU8(8);
        List<ScribeTaggedFieldInfo> oo = ScribeFraming.scanTaggedFields(w.toBytes());
        assertEquals(2, oo.size());
        assertEquals(2, oo.get(1).tag);
        assertFalse(oo.get(1).complete);

        List<ScribeTaggedFieldInfo> cut = ScribeFraming.scanTaggedFields(Arrays.copyOf(bytes, 18));
        assertEquals(2, cut.size());
        assertFalse(cut.get(1).complete);
        assertEquals(2, cut.get(1).payloadLength);
        assertTrue(ScribeFraming.scanTaggedFields(new byte[0]).isEmpty());
    }

    // ---------------------------------------------------------------- JSON (fix153)

    private static Object[] jsonModels() {
        ModelDef inner = ScribeModel.defineModel(new ModelDef("JsonInner",
                new FieldDef("Note", 0, TypeOptions.string()),
                new FieldDef("Score", 1, TypeOptions.scalar(ScalarType.Float64))));
        ModelDef ping = ScribeModel.defineModel(new ModelDef("JsonPing",
                new FieldDef("Seq", 0, TypeOptions.scalar(ScalarType.Int32))));
        ModelDef reading = ScribeModel.defineModel(new ModelDef("JsonReading",
                new FieldDef("Value", 0, TypeOptions.scalar(ScalarType.Int32))));
        UnionDef signal = new UnionDef("JsonSignal");
        signal.addCase(1, ping);
        signal.addCase(2, reading);
        EnumDef kind = new EnumDef("JsonColor", ScalarType.Byte);
        kind.withValue("Red", 1).withValue("Blue", 2);
        ModelDef outer = ScribeModel.defineModel(new ModelDef("JsonOuter",
                new FieldDef("Id", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("Enabled", 1, TypeOptions.scalar(ScalarType.Bool)),
                new FieldDef("Kind", 2, TypeOptions.enumDef(kind)),
                new FieldDef("Blob", 3, TypeOptions.bytes()),
                new FieldDef("Inner", 4, TypeOptions.model(inner)),
                new FieldDef("Signal", 5, TypeOptions.union(signal)),
                new FieldDef("Tag", 6, TypeOptions.string()).withOptional(true)));
        return new Object[] { outer, signal };
    }

    @Test
    void jsonProjectionRoundTrips() {
        Object[] models = jsonModels();
        ModelDef outer = (ModelDef) models[0];
        UnionDef signal = (UnionDef) models[1];
        LayoutTarget target = LayoutTarget.ofModel(outer);
        Map<String, Object> value = row(
                "Id", Integer.valueOf(42),
                "Enabled", Boolean.TRUE,
                "Kind", Byte.valueOf((byte) 2),
                "Blob", new byte[] { 1, 2, (byte) 250 },
                "Inner", row("Note", "h\u00e9llo", "Score", Double.valueOf(1.5)),
                "Signal", new UnionValue(2, row("Value", Integer.valueOf(-7))),
                "Tag", "");

        String json = ScribeJson.serializeJson(target, value);
        assertTrue(json.contains("\"Id\":42"), json);
        assertTrue(json.contains("\"Blob\":\"AQL6\""));
        assertTrue(json.contains("\"tag\":\"JsonReading\""));
        assertFalse(json.contains("\"Tag\""), "Optional at default is omitted: " + json);

        Object backObj = ScribeJson.deserializeJson(target, json);
        assertTrue(backObj instanceof Map);
        @SuppressWarnings("unchecked")
        Map<String, Object> back = (Map<String, Object>) backObj;
        assertInt(back, "Id", 42);
        assertInt(back, "Kind", 2);
        assertBytes(back, "Blob", new byte[] { 1, 2, (byte) 250 });
        @SuppressWarnings("unchecked")
        Map<String, Object> inner = (Map<String, Object>) back.get("Inner");
        assertEquals("h\u00e9llo", inner.get("Note"));
        UnionValue signalBack = (UnionValue) back.get("Signal");
        assertEquals(2, signalBack.tag);
        assertInt(signalBack.row, "Value", -7);
        assertEquals("", back.get("Tag"));

        String unionJson = ScribeJson.serializeJsonUnion(signal,
                new UnionValue(1, row("Seq", Integer.valueOf(9))));
        assertTrue(unionJson.contains("\"tag\":\"JsonPing\""));
        Object unionBack = ScribeJson.deserializeJsonUnion(signal, unionJson);
        assertTrue(unionBack instanceof UnionValue);
        assertEquals(1, ((UnionValue) unionBack).tag);
        assertInt(((UnionValue) unionBack).row, "Seq", 9);
    }

    @Test
    void jsonProjectionRejects() {
        Object[] models = jsonModels();
        LayoutTarget target = LayoutTarget.ofModel((ModelDef) models[0]);
        Map<String, Object> nonFinite = row(
                "Id", Integer.valueOf(1),
                "Enabled", Boolean.TRUE,
                "Kind", Byte.valueOf((byte) 1),
                "Blob", new byte[0],
                "Inner", row("Note", "x", "Score", Double.valueOf(Double.POSITIVE_INFINITY)),
                "Signal", new UnionValue(1, row("Seq", Integer.valueOf(1))));
        assertThrows(ScribeFormatException.class, () -> ScribeJson.serializeJson(target, nonFinite));

        ModelDef converted = ScribeModel.defineModel(new ModelDef("JsonConverted",
                new FieldDef("Blob", 0, TypeOptions.bytes().withConverter(ScribeConverters.lz4Converter()))));
        LayoutTarget convertedTarget = LayoutTarget.ofModel(converted);
        assertThrows(ScribeFormatException.class, () -> ScribeJson.serializeJson(
                convertedTarget, row("Blob", new byte[] { 1 })));
        assertThrows(ScribeFormatException.class,
                () -> ScribeJson.deserializeJson(convertedTarget, "{\"Blob\":\"AQ==\"}"));
    }

    // ---------------------------------------------------------------- IDL (fix153)

    @Test
    void idlParseBuildsAndSerializes() {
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
        assertEquals("Color", doc.enums.get(0).name);
        assertEquals("Signal", doc.unions.get(0).name);
        ModelDef outer = null;
        for (ModelDef m : doc.models) {
            if (m.name.equals("Outer")) {
                outer = m;
            }
        }
        assertTrue(outer != null);
        ModelDef defined = ScribeModel.defineModel(outer);

        Map<String, Object> value = row(
                "id", Integer.valueOf(3),
                "kind", Byte.valueOf((byte) 2),
                "blob", new byte[] { 9, 8 },
                "inner", row("note", "n", "score", Float.valueOf(2.5f)),
                "signal", new UnionValue(1, row("seq", Integer.valueOf(5))),
                "values", Arrays.asList(Integer.valueOf(1), Integer.valueOf(2), Integer.valueOf(3)),
                "armed", Boolean.TRUE,
                "flags", Long.valueOf(5),
                "mode", Long.valueOf(17),
                "extra", Integer.valueOf(33),
                "tail", "");
        Map<String, Object> back = ScribeModel.deserialize(defined, ScribeModel.serialize(defined, value));
        assertInt(back, "id", 3);
        assertInt(back, "kind", 2);
        assertBytes(back, "blob", new byte[] { 9, 8 });
        @SuppressWarnings("unchecked")
        Map<String, Object> inner = (Map<String, Object>) back.get("inner");
        assertEquals("n", inner.get("note"));
        assertEquals(Float.valueOf(2.5f), inner.get("score"));
        UnionValue signal = (UnionValue) back.get("signal");
        assertEquals(1, signal.tag);
        assertInt(signal.row, "seq", 5);
        assertEquals(Arrays.asList(Integer.valueOf(1), Integer.valueOf(2), Integer.valueOf(3)), back.get("values"));
        assertEquals(Boolean.TRUE, back.get("armed"));
        assertInt(back, "flags", 5);
        assertInt(back, "mode", 17);
        assertInt(back, "extra", 33);
        assertEquals("", back.get("tail"));

        LayoutTarget target = LayoutTarget.ofModel(defined);
        assertTrue(ScribeSchema.toCSharp(target).contains("[ScribeField(0)]"));
        assertTrue(ScribeSchema.toJsonSchema(target).contains("\"Outer\""));

        assertThrows(ScribeFormatException.class, () -> ScribeIdl.parseIdl("model Bad { 0: nosuchtype x }"));
        assertThrows(ScribeFormatException.class, () -> ScribeIdl.parseIdl("model Bad { 0: int32 x (bogus=1) }"));
        assertThrows(ScribeFormatException.class, () -> ScribeIdl.parseIdl("model Bad { 0: int32 x; 0: int32 y }"));
    }
}
