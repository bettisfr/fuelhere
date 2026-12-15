package it.fuelhere.app.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** How many calendar days ago, in Italy, a price was reported: 0 today, 1 yesterday. */
public final class PriceAge {
    /** Prices reported up to this many days ago count as fresh. */
    public static final long FRESH_DAYS = 3;
    public static final long WARNING_DAYS = 5;
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");

    private PriceAge() {}

    public static long days(long reportedAt, long now) {
        LocalDate reported = Instant.ofEpochSecond(reportedAt).atZone(ITALY).toLocalDate();
        LocalDate today = Instant.ofEpochSecond(now).atZone(ITALY).toLocalDate();
        return Math.max(0, ChronoUnit.DAYS.between(reported, today));
    }
}
