package software.mar3ksoftware.streamscribe;

/** Bounded cursor over an index range — the Java analogue of .NET's
 *  {@code InteractivePointer} (the internal cursor type behind the stream
 *  contexts). Moves that would leave the range fail and leave the cursor
 *  untouched. */
public final class InteractivePointer {
    private long current;
    private long startBound;
    private long stopBound;

    /** A pointer at {@code start} confined to {@code [start, stop]}. */
    public InteractivePointer(long start, long stop) {
        this.current = start;
        this.startBound = start;
        this.stopBound = stop;
    }

    /** Current position. */
    public long current() {
        return this.current;
    }

    /** Start (lower) boundary. */
    public long start() {
        return this.startBound;
    }

    /** Stop (upper) boundary. */
    public long stop() {
        return this.stopBound;
    }

    private void projected(long value, boolean absolute) {
        long projected = absolute ? value : this.current + value;
        if (projected < this.startBound || projected > this.stopBound) {
            throw new PointerOverflowException("Value of " + this.current
                    + " has to be contained within the range of "
                    + this.startBound + ".." + this.stopBound + ".");
        }
        this.current = projected;
    }

    /** Moves by +1. */
    public void advance() {
        projected(1, false);
    }

    /** Moves by −1. */
    public void regress() {
        projected(-1, false);
    }

    /** Moves by a signed offset. */
    public void setOffset(long offset) {
        projected(offset, false);
    }

    /** Sets the absolute position. */
    public void setPosition(long position) {
        projected(position, true);
    }

    private void validateBoundaries(long start, long stop) {
        if (this.current < start || stop < this.current) {
            throw new PointerOverflowException("Setting boundaries to range of "
                    + start + ".." + stop + " will cause the value of "
                    + this.current + " to overflow.");
        }
    }

    /** Changes both boundaries; the current position must stay inside. */
    public void setBoundaries(long start, long stop) {
        validateBoundaries(start, stop);
        this.startBound = start;
        this.stopBound = stop;
    }

    /** Changes the start boundary. */
    public void setStartBoundary(long start) {
        validateBoundaries(start, this.stopBound);
        this.startBound = start;
    }

    /** Changes the stop boundary. */
    public void setStopBoundary(long stop) {
        validateBoundaries(this.startBound, stop);
        this.stopBound = stop;
    }
}
