package software.mar3ksoftware.streamscribe;

/** Tick-based date/time helpers (values are .NET tick counts: 100ns units
 *  since 0001-01-01). Formatting/parsing mirrors the other ports. */
public final class Times {
    /** Ticks per second (100ns units). */
    public static final long TICKS_PER_SECOND = 10_000_000L;
    /** Ticks per minute. */
    public static final long TICKS_PER_MINUTE = 600_000_000L;
    /** Ticks per day. */
    public static final long TICKS_PER_DAY = 864_000_000_000L;
    /** Ticks at the Unix epoch (1970-01-01T00:00:00Z). */
    public static final long EPOCH_TICKS_1970 = 621_355_968_000_000_000L;

    private Times() {
    }

    /** Current wall-clock ticks (millisecond precision).
     *
     * @return the current local clock ticks (100ns since year 1)
     */
    public static long currentClockTicks() {
        return System.currentTimeMillis() * 10_000L + EPOCH_TICKS_1970;
    }

    /** Days from civil date (proleptic Gregorian), days since 0001-01-01.
     *
     * @param y the year
     * @param m the month (1-12)
     * @param d the day of month
     * @return days since 0001-01-01
     */
    public static long daysFromCivil(long y, int m, int d) {
        long yy = m <= 2 ? y - 1 : y;
        long era = Math.floorDiv(yy, 400);
        long yoe = yy - era * 400; // [0, 399]
        long mp = m > 2 ? m - 3 : m + 9; // [0,11] Mar=0
        long doy = (153 * mp + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        long daysSince1970 = era * 146097 + doe - 719468;
        return daysSince1970 + 719162;
    }

    /** Civil date {@code {year, month, day}} for a day count since 0001-01-01.
     *
     * @param daysSinceYear1 days since 0001-01-01
     * @return {year, month, day}
     */
    public static long[] civilFromDays(long daysSinceYear1) {
        long z = daysSinceYear1 - 719162 + 719468; // days since 0000-03-01
        long era = Math.floorDiv(z, 146097);
        long doe = z - era * 146097; // [0, 146096]
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; // [0,399]
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153; // [0,11] Mar=0
        long d = (doy - (153 * mp + 2) / 5 + 1);
        long m = mp < 10 ? mp + 3 : mp - 9;
        return new long[] { m <= 2 ? y + 1 : y, m, d };
    }

    private static String pad2(long v) {
        String s = Long.toString(v);
        return s.length() == 1 ? "0" + s : s;
    }

    private static String fractionText(long subsecTicks) {
        if (subsecTicks == 0) {
            return "";
        }
        String raw = "0000000" + subsecTicks;
        String padded = raw.substring(raw.length() - 7);
        int end = padded.length();
        while (end > 0 && padded.charAt(end - 1) == '0') {
            end--;
        }
        return "." + padded.substring(0, end);
    }

    /** Splits ticks into {@code {days, hour, minute, second, subSecondTicks}}. */
    private static long[] splitTicks(long ticks) {
        long days = Math.floorDiv(ticks, TICKS_PER_DAY);
        long rem = Math.floorMod(ticks, TICKS_PER_DAY);
        long secs = rem / TICKS_PER_SECOND;
        long frac = rem % TICKS_PER_SECOND;
        return new long[] { days, secs / 3600, (secs % 3600) / 60, secs % 60, frac };
    }

    /** Formats ticks as the invariant debug-preview text
 *
 * @param ticks the tick count to format
 * @return the formatted date-time text
     *  {@code MM/dd/yyyy HH:mm:ss[.fffffff]}. */
    public static String formatDateTimeTicks(long ticks) {
        long[] p = splitTicks(ticks);
        long[] ymd = civilFromDays(p[0]);
        return pad2(ymd[1]) + "/" + pad2(ymd[2]) + "/" + padYear(ymd[0]) + " "
                + pad2(p[1]) + ":" + pad2(p[2]) + ":" + pad2(p[3]) + fractionText(p[4]);
    }

    private static String padYear(long y) {
        String s = Long.toString(y);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < 4; i++) {
            sb.append('0');
        }
        sb.append(s);
        return sb.toString();
    }

    /** Formats a TimeSpan tick count in .NET "c" (constant) format:
 *
 * @param ticks the tick count to format
 * @return the formatted timespan text
     *  {@code [-][d.]hh:mm:ss[.fffffff]}. */
    public static String formatTimespanTicks(long ticks) {
        boolean negative = ticks < 0;
        long rest = ticks == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(ticks);
        long frac = rest % TICKS_PER_SECOND;
        rest /= TICKS_PER_SECOND;
        long seconds = rest % 60;
        rest /= 60;
        long minutes = rest % 60;
        rest /= 60;
        long hours = rest % 24;
        long days = rest / 24;
        StringBuilder sb = new StringBuilder();
        if (negative) {
            sb.append('-');
        }
        if (days > 0) {
            sb.append(days).append('.');
        }
        sb.append(pad2(hours)).append(':').append(pad2(minutes)).append(':')
                .append(pad2(seconds)).append(fractionText(frac));
        return sb.toString();
    }

    /** Parses .NET "c"-format TimeSpan text into ticks.
     *
     * @param text the timespan text to parse
     * @return the tick count
     */
    public static long parseTimespanTicks(String text) {
        String s = text.trim();
        long sign = 1;
        String body = s;
        if (body.startsWith("-")) {
            sign = -1;
            body = body.substring(1);
        } else if (body.startsWith("+")) {
            body = body.substring(1);
        }
        long days = 0;
        String hms = body;
        int dot = body.indexOf('.');
        if (dot >= 0 && body.substring(dot + 1).contains(":")) {
            try {
                days = Long.parseLong(body.substring(0, dot));
            } catch (NumberFormatException e) {
                throw badTimespan(text);
            }
            hms = body.substring(dot + 1);
        }
        String fracText = "";
        int dot2 = hms.indexOf('.');
        if (dot2 >= 0) {
            fracText = hms.substring(dot2 + 1);
            hms = hms.substring(0, dot2);
        }
        String[] parts = hms.split(":", -1);
        if (parts.length != 3) {
            throw badTimespan(text);
        }
        long hours;
        long minutes;
        long seconds;
        try {
            hours = Long.parseLong(parts[0]);
            minutes = Long.parseLong(parts[1]);
            seconds = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            throw badTimespan(text);
        }
        long frac = 0;
        if (!fracText.isEmpty()) {
            for (int i = 0; i < fracText.length(); i++) {
                char c = fracText.charAt(i);
                if (c < '0' || c > '9') {
                    throw badTimespan(text);
                }
            }
            int take = Math.min(fracText.length(), 7);
            long v = Long.parseLong(fracText.substring(0, take));
            for (int i = take; i < 7; i++) {
                v *= 10;
            }
            frac = v;
        }
        long totalSeconds = ((days * 24 + hours) * 60 + minutes) * 60 + seconds;
        return sign * (totalSeconds * TICKS_PER_SECOND + frac);
    }

    private static ScribeFormatException badTimespan(String text) {
        return new ScribeFormatException("invalid TimeSpan string '" + text + "'");
    }

    /** Formats ticks as ISO-8601 UTC with millisecond precision and {@code Z}
 *
 * @param ticks the tick count to format
 * @return the ISO-8601 UTC text
     *  (the JSON projection form for {@code datetime}). */
    public static String formatDateTimeIsoUtc(long ticks) {
        long[] p = splitTicks(ticks);
        long[] ymd = civilFromDays(p[0]);
        long ms = p[4] / 10_000;
        return padYear(ymd[0]) + "-" + pad2(ymd[1]) + "-" + pad2(ymd[2]) + "T"
                + pad2(p[1]) + ":" + pad2(p[2]) + ":" + pad2(p[3]) + "." + pad3(ms) + "Z";
    }

    private static String pad3(long v) {
        String s = Long.toString(v);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < 3; i++) {
            sb.append('0');
        }
        sb.append(s);
        return sb.toString();
    }

    /** Parses an ISO-8601 UTC datetime ({@code ...Z}) into ticks.
     *
     * @param text the ISO-8601 UTC text to parse
     * @return the tick count
     */
    public static long parseDateTimeIsoUtc(String text) {
        return parseIsoWithOffset(text)[0];
    }

    /** Formats a DateTimeOffset in the JSON projection form: clock ISO
 *
 * @param dto the date-time with offset to format
 * @return the JSON text form
     *  (millisecond precision) + {@code ±hh:mm}. */
    public static String formatDateTimeOffsetJson(ScribeDateTimeOffset dto) {
        long clock = dto.clockTicks();
        long[] p = splitTicks(clock);
        long[] ymd = civilFromDays(p[0]);
        long ms = p[4] / 10_000;
        int abs = Math.abs(dto.offsetMinutes);
        char sign = dto.offsetMinutes < 0 ? '-' : '+';
        return padYear(ymd[0]) + "-" + pad2(ymd[1]) + "-" + pad2(ymd[2]) + "T"
                + pad2(p[1]) + ":" + pad2(p[2]) + ":" + pad2(p[3]) + "." + pad3(ms)
                + sign + pad2(abs / 60) + ":" + pad2(abs % 60);
    }

    /** Parses ISO-8601 datetime text with {@code Z} or {@code ±hh:mm} suffix.
     *
     * @param text the date-time-with-offset text to parse
     * @return the parsed date-time with offset
     */
    public static ScribeDateTimeOffset parseDateTimeOffsetText(String text) {
        long[] parsed = parseIsoWithOffset(text);
        return ScribeDateTimeOffset.fromClock(parsed[0], (int) parsed[1]);
    }

    /** Returns {@code {clockTicks, offsetMinutes}}. */
    private static long[] parseIsoWithOffset(String text) {
        String s = text.trim();
        String body;
        long offsetMinutes;
        if (s.endsWith("Z")) {
            body = s.substring(0, s.length() - 1);
            offsetMinutes = 0;
        } else if (s.length() >= 6) {
            String tail = s.substring(s.length() - 6);
            boolean signOk = tail.charAt(0) == '+' || tail.charAt(0) == '-';
            boolean colonOk = tail.charAt(3) == ':';
            if (!signOk || !colonOk) {
                throw badIso(text);
            }
            long sign = tail.charAt(0) == '-' ? -1 : 1;
            try {
                long hh = Long.parseLong(tail.substring(1, 3));
                long mm = Long.parseLong(tail.substring(4, 6));
                offsetMinutes = sign * (hh * 60 + mm);
            } catch (NumberFormatException e) {
                throw badIso(text);
            }
            body = s.substring(0, s.length() - 6);
        } else {
            throw badIso(text);
        }
        int tPos = body.indexOf('T');
        if (tPos < 0) {
            throw badIso(text);
        }
        String datePart = body.substring(0, tPos);
        String timePart = body.substring(tPos + 1);
        String fracText = "";
        int dot = timePart.indexOf('.');
        String timeMain = timePart;
        if (dot >= 0) {
            fracText = timePart.substring(dot + 1);
            timeMain = timePart.substring(0, dot);
        }
        String[] dateBits = datePart.split("-", -1);
        String[] timeBits = timeMain.split(":", -1);
        if (dateBits.length != 3 || timeBits.length != 3) {
            throw badIso(text);
        }
        long year;
        long month;
        long day;
        long hour;
        long minute;
        long second;
        try {
            year = Long.parseLong(dateBits[0]);
            month = Long.parseLong(dateBits[1]);
            day = Long.parseLong(dateBits[2]);
            hour = Long.parseLong(timeBits[0]);
            minute = Long.parseLong(timeBits[1]);
            second = Long.parseLong(timeBits[2]);
        } catch (NumberFormatException e) {
            throw badIso(text);
        }
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59 || second > 60) {
            throw badIso(text);
        }
        long fracTicks = 0;
        if (!fracText.isEmpty()) {
            for (int i = 0; i < fracText.length(); i++) {
                char c = fracText.charAt(i);
                if (c < '0' || c > '9') {
                    throw badIso(text);
                }
            }
            int take = Math.min(fracText.length(), 7);
            long v = Long.parseLong(fracText.substring(0, take));
            for (int i = take; i < 7; i++) {
                v *= 10;
            }
            fracTicks = v;
        }
        long days = daysFromCivil(year, (int) month, (int) day);
        long clock = days * TICKS_PER_DAY
                + (hour * 3600 + minute * 60 + second) * TICKS_PER_SECOND
                + fracTicks;
        return new long[] { clock, offsetMinutes };
    }

    private static ScribeFormatException badIso(String text) {
        return new ScribeFormatException("invalid ISO 8601 date-time string '" + text + "'");
    }
}
