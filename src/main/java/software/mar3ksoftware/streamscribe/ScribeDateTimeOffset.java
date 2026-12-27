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

    /** Creates a value from UTC ticks and an offset.
     *
     * @param utcTicks the UTC tick count (100ns since year 1)
     * @param offsetMinutes the offset from UTC in minutes
     */
    public ScribeDateTimeOffset(long utcTicks, int offsetMinutes) {
        this.utcTicks = utcTicks;
        this.offsetMinutes = offsetMinutes;
    }

    /** Creates a value from wall-clock ticks and an offset.
     *
     * @param clockTicks the local (clock) tick count
     * @param offsetMinutes the offset from UTC in minutes
     * @return a ScribeDateTimeOffset for that local time and offset
     */
    public static ScribeDateTimeOffset fromClock(long clockTicks, int offsetMinutes) {
        return new ScribeDateTimeOffset(clockTicks - (long) offsetMinutes * TICKS_PER_MINUTE, offsetMinutes);
    }

    /** Wall-clock tick count (what a local DateTime would show).
     *
     * @return the local (clock) tick count
     */
    public long clockTicks() {
        return this.utcTicks + (long) this.offsetMinutes * TICKS_PER_MINUTE;
    }

    @Override
    /**
     * Compares by UTC ticks and offset.
     *
     * @param other the object to compare with
     * @return true if other has identical UTC ticks and offset
     */
    public boolean equals(Object other) {
        if (!(other instanceof ScribeDateTimeOffset)) {
            return false;
        }
        ScribeDateTimeOffset o = (ScribeDateTimeOffset) other;
        return this.utcTicks == o.utcTicks && this.offsetMinutes == o.offsetMinutes;
    }

    @Override
    /**
     * Hashes the UTC ticks and offset.
     *
     * @return a hash code derived from the UTC ticks and offset
     */
    public int hashCode() {
        return Objects.hash(Long.valueOf(this.utcTicks), Integer.valueOf(this.offsetMinutes));
    }

    @Override
    /**
     * The value as ISO-8601 text.
     *
     * @return the ISO-8601 text form
     */
    public String toString() {
        return "ScribeDateTimeOffset{utcTicks=" + this.utcTicks
                + ", offsetMinutes=" + this.offsetMinutes + "}";
    }
}
