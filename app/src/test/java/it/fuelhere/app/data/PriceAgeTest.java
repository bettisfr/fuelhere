package it.fuelhere.app.data;

import static org.junit.Assert.assertEquals;

import java.time.ZonedDateTime;
import java.time.ZoneId;
import org.junit.Test;

public class PriceAgeTest {
    private static long at(String time) {
        return ZonedDateTime.of(java.time.LocalDateTime.parse(time), ZoneId.of("Europe/Rome")).toEpochSecond();
    }

    @Test public void countsItalianCalendarDays() {
        long now = at("2026-12-13T08:00");
        assertEquals(0, PriceAge.days(at("2026-12-13T00:10"), now));
        assertEquals(1, PriceAge.days(at("2026-12-12T23:50"), now));
        assertEquals(4, PriceAge.days(at("2026-12-09T08:12"), now));
        // A clock slightly behind the report still says today.
        assertEquals(0, PriceAge.days(at("2026-12-13T09:00"), now));
    }
}
