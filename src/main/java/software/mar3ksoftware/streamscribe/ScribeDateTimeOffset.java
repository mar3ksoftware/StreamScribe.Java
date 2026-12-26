package software.mar3ksoftware.streamscribe;

import java.util.Objects;

/** A DateTimeOffset value: UTC tick count (100ns units since 0001-01-01)
 *  plus the wall-clock offset in minutes. The wire form is the two fields
 *  in that order ({@code clockTicks = utcTicks + offset}). */
public final class ScribeDateTimeOffset {
    /** Ticks per minute (60 seconds x 10,000,000 ticks/second). */
    public static final long TICKS_PER_MINUTE = 600_000_000L;

    /** UTC tick count. */
    public final long utcTicks;
    /** Offset from UTC in minutes. */
    public final int offsetMinutes;

    /** Creates a value from UTC ticks and an offset. */
    public ScribeDateTimeOffset(long utcTicks, int offsetMinutes) {
        this.utcTicks = utcTicks;
        this.offsetMinutes = offsetMinutes;
    }

    /** Creates a value from wall-clock ticks and an offset. */
    public static ScribeDateTimeOffset fromClock(long clockTicks, int offsetMinutes) {
        return new ScribeDateTimeOffset(clockTicks - (long) offsetMinutes * TICKS_PER_MINUTE, offsetMinutes);
    }

    /** Wall-clock tick count (what a local DateTime would show). */
    public long clockTicks() {
        return this.utcTicks + (long) this.offsetMinutes * TICKS_PER_MINUTE;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ScribeDateTimeOffset)) {
            return false;
        }
        ScribeDateTimeOffset o = (ScribeDateTimeOffset) other;
        return this.utcTicks == o.utcTicks && this.offsetMinutes == o.offsetMinutes;
    }

    @Override
    public int hashCode() {
        return Objects.hash(Long.valueOf(this.utcTicks), Integer.valueOf(this.offsetMinutes));
    }

    @Override
    public String toString() {
        return "ScribeDateTimeOffset{utcTicks=" + this.utcTicks
                + ", offsetMinutes=" + this.offsetMinutes + "}";
    }
}
