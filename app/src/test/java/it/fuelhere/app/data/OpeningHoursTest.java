package it.fuelhere.app.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.Test;

public class OpeningHoursTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static String day(int id, String flags, String... times) {
        StringBuilder entry = new StringBuilder("{\"giornoSettimanaId\":" + id);
        for (String flag : flags.split(",")) if (!flag.isEmpty()) entry.append(",\"").append(flag).append("\":true");
        String[] keys = times.length == 2
                ? new String[]{"oraAperturaOrarioContinuato", "oraChiusuraOrarioContinuato"}
                : new String[]{"oraAperturaMattina", "oraChiusuraMattina", "oraAperturaPomeriggio", "oraChiusuraPomeriggio"};
        for (int i = 0; i < times.length; i++) entry.append(",\"").append(keys[i]).append("\":\"").append(times[i]).append('"');
        return entry.append('}').toString();
    }

    /** Monday 14 December 2026 at {@code hour}:{@code minute}, plus {@code days}. */
    private static ZonedDateTime at(int days, int hour, int minute) {
        return ZonedDateTime.of(2026, 12, 14, hour, minute, 0, 0, ROME).plusDays(days);
    }

    // As station 37725 declares: split hours Monday to Saturday, 24 hours on Sunday.
    private static final String SPLIT = "{\"phoneNumber\":\"\",\"services\":[{\"id\":\"6\",\"description\":\"Bancomat\"}],"
            + "\"orariapertura\":[" + day(1, "flagSelf", "06:30", "12:30", "14:30", "20:00") + ","
            + day(2, "", "06:30", "12:30", "14:30", "20:00") + "," + day(3, "", "06:30", "12:30", "14:30", "20:00") + ","
            + day(4, "", "06:30", "12:30", "14:30", "20:00") + "," + day(5, "", "06:30", "12:30", "14:30", "20:00") + ","
            + day(6, "flagChiusura") + "," + day(7, "flagH24") + "," + day(8, "flagServito,flagSelf") + "]}";

    @Test public void readsSplitHoursClosedDaysAndAllDayOpening() throws Exception {
        OpeningHours hours = OpeningHours.parse(SPLIT);
        assertEquals(OpeningHours.Status.CLOSED, hours.status(at(0, 6, 29)));
        assertEquals(OpeningHours.Status.OPEN, hours.status(at(0, 6, 30)));
        assertEquals(OpeningHours.Status.CLOSED, hours.status(at(0, 13, 0)));
        assertEquals(OpeningHours.Status.OPEN, hours.status(at(0, 19, 59)));
        assertEquals(OpeningHours.Status.CLOSED, hours.status(at(0, 20, 0)));
        assertEquals(OpeningHours.Status.CLOSED, hours.status(at(5, 10, 0)));
        assertEquals(OpeningHours.Status.OPEN, hours.status(at(6, 3, 0)));
        assertEquals(OpeningHours.Kind.HOURS, hours.day(at(0, 0, 0)).kind());
        assertEquals(2, hours.day(at(0, 0, 0)).ranges().size());
        assertEquals(List.of("Bancomat"), hours.services());
        assertNull(hours.phone());
    }

    @Test public void undeclaredHoursAreUnknown() throws Exception {
        OpeningHours empty = OpeningHours.parse("{\"phoneNumber\":\"075 123\",\"services\":[],\"orariapertura\":[]}");
        assertEquals(OpeningHours.Status.UNKNOWN, empty.status(at(0, 10, 0)));
        assertEquals("075 123", empty.phone());
        OpeningHours undeclared = OpeningHours.parse("{\"orariapertura\":[" + day(1, "flagNonComunicato") + ","
                + day(2, "flagOrarioContinuato") + "]}");
        assertEquals(OpeningHours.Status.UNKNOWN, undeclared.status(at(0, 10, 0)));
        assertEquals(OpeningHours.Status.UNKNOWN, undeclared.status(at(1, 10, 0)));
    }

    @Test public void continuousHoursMayRunPastMidnight() throws Exception {
        OpeningHours late = OpeningHours.parse("{\"orariapertura\":[" + day(1, "flagOrarioContinuato", "07:00", "01:00")
                + "," + day(2, "flagChiusura") + "]}");
        assertEquals(OpeningHours.Status.OPEN, late.status(at(0, 23, 30)));
        assertEquals(OpeningHours.Status.OPEN, late.status(at(1, 0, 30)));
        assertEquals(OpeningHours.Status.CLOSED, late.status(at(1, 1, 0)));
    }

    @Test public void readsClockTimes() {
        assertEquals(390, OpeningHours.minutes("06:30"));
        assertEquals(390, OpeningHours.minutes("06:30:00"));
        assertEquals(1440, OpeningHours.minutes("24:00"));
        assertEquals(-1, OpeningHours.minutes("25:00"));
        assertEquals(-1, OpeningHours.minutes(null));
        assertEquals(-1, OpeningHours.minutes("null"));
    }
}
