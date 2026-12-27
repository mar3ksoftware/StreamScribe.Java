package software.mar3ksoftware.streamscribe;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Language-level annotation API ({@link ScribeModels}): every case also
 *  asserts byte-equality against the equivalent hand-built
 *  {@code defineModel} schema, so the reflective layer cannot drift
 *  from the wire format. */
public class AnnotationModelTest {

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    // ---------------------------------------------------------------- simple

    @ScribeSerializable
    public static class Player {
        @ScribeField(order = 0)
        public int id;
        @ScribeField(order = 1)
        public String name;
        @ScribeField(order = 2)
        public List<Integer> scores;
    }

    @Test
    void simpleRoundTripMatchesDefineModel() {
        Player p = new Player();
        p.id = 42;
        p.name = "Nova";
        p.scores = Arrays.asList(7, 9);
        byte[] bytes = ScribeModels.serialize(p);

        ModelDef def = ScribeModel.defineModel(new ModelDef("Player",
                new FieldDef("id", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("name", 1, TypeOptions.string()),
                new FieldDef("scores", 2, TypeOptions.array(TypeOptions.scalar(ScalarType.Int32)))));
        assertArrayEquals(bytes, ScribeModel.serialize(def,
                row("id", 42, "name", "Nova", "scores", Arrays.asList(7, 9))));
        assertEquals("Player", ScribeModels.modelDefFor(Player.class).name);

        Player back = ScribeModels.deserialize(Player.class, bytes);
        assertEquals(42, back.id);
        assertEquals("Nova", back.name);
        assertEquals(Arrays.asList(7, 9), back.scores);
    }

    // ------------------------------------------------------- nested and enum

    @ScribeSerializable
    public static class Vec {
        @ScribeField(order = 0)
        public int x;
        @ScribeField(order = 1)
        public int y;
    }

    @ScribeEnum(underlying = "int32")
    public enum Mode {
        Off,
        @ScribeEnumValue(5)
        Fast
    }

    @ScribeSerializable
    public static class ModePacket {
        @ScribeField(order = 0)
        public Mode mode;
        @ScribeField(order = 1, when = "mode == Fast")
        public String extra = "";
        @ScribeField(order = 2)
        public List<Vec> path;
    }

    @Test
    void nestedEnumWhenAndModelListMatchDefineModel() {
        Vec a = new Vec();
        a.x = 1;
        a.y = -2;
        Vec b = new Vec();
        b.x = 3;
        b.y = 4;
        ModePacket p = new ModePacket();
        p.mode = Mode.Fast;
        p.extra = "boost";
        p.path = Arrays.asList(a, b);
        byte[] bytes = ScribeModels.serialize(p);

        EnumDef modeDef = new EnumDef("Mode", ScalarType.Int32)
                .withValue("Off", 0).withValue("Fast", 5);
        ModelDef vecDef = ScribeModel.defineModel(new ModelDef("Vec",
                new FieldDef("x", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("y", 1, TypeOptions.scalar(ScalarType.Int32))));
        ModelDef def = ScribeModel.defineModel(new ModelDef("ModePacket",
                new FieldDef("mode", 0, TypeOptions.enumDef(modeDef)),
                new FieldDef("extra", 1, TypeOptions.string()).withWhen("mode == Fast"),
                new FieldDef("path", 2, TypeOptions.array(TypeOptions.model(vecDef)))));
        assertArrayEquals(bytes, ScribeModel.serialize(def, row(
                "mode", Integer.valueOf(5),
                "extra", "boost",
                "path", Arrays.asList(row("x", 1, "y", -2), row("x", 3, "y", 4)))));

        ModePacket back = ScribeModels.deserialize(ModePacket.class, bytes);
        assertEquals(Mode.Fast, back.mode);
        assertEquals("boost", back.extra);
        assertEquals(2, back.path.size());
        assertEquals(-2, back.path.get(0).y);
        assertEquals(4, back.path.get(1).y);

        // WhenCondition-gated member absent on the wire keeps the field default.
        ModePacket off = ScribeModels.deserialize(ModePacket.class, ScribeModel.serialize(def, row(
                "mode", Integer.valueOf(0),
                "extra", "ignored",
                "path", Arrays.asList())));
        assertEquals(Mode.Off, off.mode);
        assertEquals("", off.extra);
    }

    // ------------------------------------------- bits/countFrom/pad/optional

    @ScribeSerializable
    public static class BitsPacket {
        @ScribeField(order = 0, bitWidth = 2)
        public int kind;
        @ScribeField(order = 0, bitOffset = 2, bitWidth = 3)
        public int flags;
        @ScribeField(order = 1)
        public int count;
        @ScribeField(order = 2, countFrom = "count")
        public List<Integer> items;
        @ScribeField(order = 3, padAfter = 2)
        public int tail;
        @ScribeField(order = 4)
        public Optional<String> note;
    }

    private static ModelDef bitsPacketDef(boolean withNote) {
        java.util.List<FieldDef> fields = new java.util.ArrayList<FieldDef>(Arrays.asList(
                new FieldDef("kind", 0, TypeOptions.scalar(ScalarType.Int32)).withBits(0, 2),
                new FieldDef("flags", 0, TypeOptions.scalar(ScalarType.Int32)).withBits(2, 3),
                new FieldDef("count", 1, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("items", 2, TypeOptions.array(TypeOptions.scalar(ScalarType.Int32)))
                        .withCountFrom("count"),
                new FieldDef("tail", 3, TypeOptions.scalar(ScalarType.Int32)).withPadAfter(2)));
        if (withNote) {
            fields.add(new FieldDef("note", 4, TypeOptions.string()).withOptional(true));
        }
        return ScribeModel.defineModel(new ModelDef("BitsPacket", fields));
    }

    @Test
    void bitsCountFromPadAndOptionalMatchDefineModel() {
        BitsPacket p = new BitsPacket();
        p.kind = -1;
        p.flags = -2;
        p.count = 3;
        p.items = Arrays.asList(10, 20, 30);
        p.tail = 77;
        p.note = Optional.of("hi");
        byte[] bytes = ScribeModels.serialize(p);

        assertArrayEquals(bytes, ScribeModel.serialize(bitsPacketDef(true), row(
                "kind", -1, "flags", -2, "count", 3,
                "items", Arrays.asList(10, 20, 30), "tail", 77, "note", "hi")));

        BitsPacket back = ScribeModels.deserialize(BitsPacket.class, bytes);
        assertEquals(-1, back.kind);
        assertEquals(-2, back.flags);
        assertEquals(Arrays.asList(10, 20, 30), back.items);
        assertEquals(77, back.tail);
        assertEquals(Optional.of("hi"), back.note);

        // Old-format bytes without the trailing optional: the reader fills
        // the type default (""), so the Optional reads back present-with-
        // default rather than empty (absence is indistinguishable after
        // default filling — same semantics in every port).
        byte[] prefix = ScribeModel.serialize(bitsPacketDef(false), row(
                "kind", 1, "flags", 1, "count", 1,
                "items", Arrays.asList(9), "tail", 3));
        BitsPacket old = ScribeModels.deserialize(BitsPacket.class, prefix);
        assertEquals(Optional.of(""), old.note);
        assertEquals(9, old.items.get(0).intValue());
    }

    // ----------------------------------------------------------------- union

    @ScribeSerializable("Shape")
    @ScribeUnionCase(value = 1, type = Circle.class)
    @ScribeUnionCase(value = 2, type = Rect.class)
    public static abstract class Shape {
    }

    @ScribeSerializable
    public static class Circle extends Shape {
        @ScribeField(order = 0)
        public int radius;
    }

    @ScribeSerializable
    public static class Rect extends Shape {
        @ScribeField(order = 0)
        public int w;
        @ScribeField(order = 1)
        public int h;
    }

    @ScribeSerializable
    public static class Drawing {
        @ScribeField(order = 0)
        public Shape shape;
        @ScribeField(order = 1)
        public String label;
    }

    @Test
    void unionRoundTripMatchesDefineModel() {
        Circle c = new Circle();
        c.radius = 3;
        Drawing d = new Drawing();
        d.shape = c;
        d.label = "unit";
        byte[] bytes = ScribeModels.serialize(d);

        ModelDef circleDef = ScribeModel.defineModel(new ModelDef("Circle",
                new FieldDef("radius", 0, TypeOptions.scalar(ScalarType.Int32))));
        ModelDef rectDef = ScribeModel.defineModel(new ModelDef("Rect",
                new FieldDef("w", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("h", 1, TypeOptions.scalar(ScalarType.Int32))));
        UnionDef shapeDef = new UnionDef("Shape")
                .addCase(1, circleDef).addCase(2, rectDef);
        ModelDef def = ScribeModel.defineModel(new ModelDef("Drawing",
                new FieldDef("shape", 0, TypeOptions.union(shapeDef)),
                new FieldDef("label", 1, TypeOptions.string())));
        assertArrayEquals(bytes, ScribeModel.serialize(def, row(
                "shape", new UnionValue(1, row("radius", 3)), "label", "unit")));
        assertEquals(2, ScribeModels.unionDefFor(Shape.class).cases.size());

        Drawing back = ScribeModels.deserialize(Drawing.class, bytes);
        assertTrue(back.shape instanceof Circle);
        assertEquals(3, ((Circle) back.shape).radius);
        assertEquals("unit", back.label);

        Rect r = new Rect();
        r.w = 4;
        r.h = 5;
        Drawing d2 = new Drawing();
        d2.shape = r;
        d2.label = "box";
        Drawing back2 = ScribeModels.deserialize(Drawing.class, ScribeModels.serialize(d2));
        assertTrue(back2.shape instanceof Rect);
        assertEquals(5, ((Rect) back2.shape).h);
    }

    // ------------------------------------------------- ignore + converter

    private static final class AddOneConverter implements ScribeConverter {
        @Override
        public String name() {
            return "annotation-test/add-one";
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

    @ScribeSerializable
    public static class ConvPacket {
        @ScribeField(order = 0)
        public int id;
        @ScribeField(order = 1)
        @ScribeConverterAttribute(type = AddOneConverter.class)
        public int offset;
        @ScribeIgnore
        public String scratch;
    }

    @Test
    void ignoreAndConverterClass() {
        ConvPacket p = new ConvPacket();
        p.id = 1;
        p.offset = 5;
        p.scratch = "not serialized";
        byte[] bytes = ScribeModels.serialize(p);

        ModelDef def = ScribeModel.defineModel(new ModelDef("ConvPacket",
                new FieldDef("id", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("offset", 1, TypeOptions.scalar(ScalarType.Int32)
                        .withConverter(new AddOneConverter()))));
        assertArrayEquals(bytes, ScribeModel.serialize(def, row("id", 1, "offset", 5)));

        ConvPacket back = ScribeModels.deserialize(ConvPacket.class, bytes);
        assertEquals(1, back.id);
        assertEquals(5, back.offset);
        assertEquals(null, back.scratch);
    }

    // ---------------------------------------------------------------- errors

    public static class NotAnnotated {
        public int x;
    }

    @ScribeSerializable
    public static class RawListPacket {
        @ScribeField(order = 0)
        @SuppressWarnings("rawtypes")
        public List items;
    }

    @Test
    void registrationErrorsAreClear() {
        NotAnnotated n = new NotAnnotated();
        ScribeFormatException e1 = assertThrows(ScribeFormatException.class,
                () -> ScribeModels.serialize(n));
        assertTrue(e1.getMessage().contains("NotAnnotated"), e1.getMessage());

        RawListPacket raw = new RawListPacket();
        raw.items = Arrays.asList(1);
        ScribeFormatException e2 = assertThrows(ScribeFormatException.class,
                () -> ScribeModels.serialize(raw));
        assertTrue(e2.getMessage().contains("element type"), e2.getMessage());
        assertFalse(e2.getMessage().contains("at " + "software"));
    }

    @Test
    void uint64AndDecimalFieldsRoundTrip() {
        BigFieldHolder h = new BigFieldHolder();
        h.big = new BigInteger("18446744073709551615");
        h.amount = new java.math.BigDecimal("123.45");
        BigFieldHolder back = ScribeModels.deserialize(
                BigFieldHolder.class, ScribeModels.serialize(h));
        assertEquals(new BigInteger("18446744073709551615"), back.big);
        assertEquals(0, new java.math.BigDecimal("123.45").compareTo(back.amount));
    }

    @ScribeSerializable
    public static class BigFieldHolder {
        @ScribeField(order = 0)
        public BigInteger big;
        @ScribeField(order = 1)
        public java.math.BigDecimal amount;
    }

    // ------------------------------------------------------------ records

    @ScribeSerializable
    public record VecRecord(
            @ScribeField(order = 0) int x,
            @ScribeField(order = 1) String label,
            @ScribeField(order = 2) Optional<Integer> level) {
    }

    @Test
    void recordRoundTripMatchesDefineModel() {
        VecRecord v = new VecRecord(3, "p", Optional.of(9));
        byte[] bytes = ScribeModels.serialize(v);

        ModelDef def = ScribeModel.defineModel(new ModelDef("VecRecord",
                new FieldDef("x", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("label", 1, TypeOptions.string()),
                new FieldDef("level", 2, TypeOptions.scalar(ScalarType.Int32)).withOptional(true)));
        assertArrayEquals(bytes, ScribeModel.serialize(def,
                row("x", 3, "label", "p", "level", 9)));

        VecRecord back = ScribeModels.deserialize(VecRecord.class, bytes);
        assertEquals(v, back);

        // Optional.empty() serializes as the member's type default: writers
        // always write trailing members, and absence (bytes from an older
        // schema) reads back present-with-default too, so empty only arises
        // from manual rows passed to fromRow.
        VecRecord noLevel = new VecRecord(1, "q", Optional.empty());
        VecRecord back2 = ScribeModels.deserialize(VecRecord.class,
                ScribeModels.serialize(noLevel));
        assertEquals(Optional.of(0), back2.level());
    }

    // --------------------------------------------------------- sealed unions

    @ScribeSerializable
    public sealed interface Shape2 permits Circle2, Rect2 {
    }

    @ScribeSerializable
    @ScribeUnionCase(1)
    public record Circle2(@ScribeField(order = 0) int radius) implements Shape2 {
    }

    @ScribeSerializable
    @ScribeUnionCase(2)
    public record Rect2(
            @ScribeField(order = 0) int w,
            @ScribeField(order = 1) int h) implements Shape2 {
    }

    @ScribeSerializable
    public static class Drawing2 {
        @ScribeField(order = 0)
        public Shape2 shape;
        @ScribeField(order = 1)
        public String label;
    }

    @Test
    void sealedUnionOfRecordsMatchesDefineModel() {
        Drawing2 d = new Drawing2();
        d.shape = new Circle2(3);
        d.label = "unit";
        byte[] bytes = ScribeModels.serialize(d);

        ModelDef circleDef = ScribeModel.defineModel(new ModelDef("Circle2",
                new FieldDef("radius", 0, TypeOptions.scalar(ScalarType.Int32))));
        ModelDef rectDef = ScribeModel.defineModel(new ModelDef("Rect2",
                new FieldDef("w", 0, TypeOptions.scalar(ScalarType.Int32)),
                new FieldDef("h", 1, TypeOptions.scalar(ScalarType.Int32))));
        UnionDef shapeDef = new UnionDef("Shape2")
                .addCase(1, circleDef).addCase(2, rectDef);
        ModelDef def = ScribeModel.defineModel(new ModelDef("Drawing2",
                new FieldDef("shape", 0, TypeOptions.union(shapeDef)),
                new FieldDef("label", 1, TypeOptions.string())));
        assertArrayEquals(bytes, ScribeModel.serialize(def, row(
                "shape", new UnionValue(1, row("radius", 3)), "label", "unit")));

        Drawing2 back = ScribeModels.deserialize(Drawing2.class, bytes);
        assertEquals(new Circle2(3), back.shape);
        assertEquals("unit", back.label);
    }

    @ScribeSerializable
    public sealed interface BadSealed permits BadLeaf {
    }

    @ScribeSerializable
    public record BadLeaf(@ScribeField(order = 0) int x) implements BadSealed {
    }

    @Test
    void sealedLeafWithoutTagIsRejected() {
        assertThrows(ScribeFormatException.class,
                () -> ScribeModels.unionDefFor(BadSealed.class));
    }
}
