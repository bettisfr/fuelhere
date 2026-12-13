package it.fuelhere.app.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A station's weekly opening hours and services, as its operator declared them to MIMIT. Many operators
 * declare nothing, so every day may be unknown.
 */
public final class OpeningHours {
    public enum Status { OPEN, CLOSED, UNKNOWN }

    public enum Kind { ALL_DAY, CLOSED, HOURS, UNKNOWN }

    /** {@code ranges} holds opening and closing minutes after midnight, in pairs. */
    public record Day(Kind kind, List<int[]> ranges) {}

    private static final Day UNKNOWN_DAY = new Day(Kind.UNKNOWN, List.of());

    private final Day[] days = new Day[8];
    private final List<String> services;
    private final String phone;

    private OpeningHours(List<String> services, String phone) {
        java.util.Arrays.fill(days, UNKNOWN_DAY);
        this.services = services;
        this.phone = phone;
    }

    /** Reads a station record of the MIMIT portal (ospzApi registry/servicearea). */
    public static OpeningHours parse(String json) throws JSONException {
        JSONObject station = new JSONObject(json);
        List<String> services = new ArrayList<>();
        JSONArray offered = station.optJSONArray("services");
        if (offered != null) {
            for (int i = 0; i < offered.length(); i++) {
                String name = offered.getJSONObject(i).optString("description", "").trim();
                if (!name.isEmpty()) services.add(name);
            }
        }
        String phone = station.optString("phoneNumber", "").trim();
        OpeningHours hours = new OpeningHours(Collections.unmodifiableList(services), phone.isEmpty() ? null : phone);
        JSONArray week = station.optJSONArray("orariapertura");
        if (week == null) return hours;
        for (int i = 0; i < week.length(); i++) {
            JSONObject entry = week.getJSONObject(i);
            int day = entry.optInt("giornoSettimanaId", 0);
            // Days run from 1, Monday, to 7, Sunday; the portal adds an eighth entry that is not a day.
            if (day >= 1 && day <= 7) hours.days[day] = day(entry);
        }
        return hours;
    }

    private static Day day(JSONObject entry) {
        if (entry.optBoolean("flagH24")) return new Day(Kind.ALL_DAY, List.of());
        if (entry.optBoolean("flagChiusura")) return new Day(Kind.CLOSED, List.of());
        if (entry.optBoolean("flagNonComunicato")) return UNKNOWN_DAY;
        List<int[]> ranges = new ArrayList<>();
        if (entry.optBoolean("flagOrarioContinuato")) {
            range(ranges, entry, "oraAperturaOrarioContinuato", "oraChiusuraOrarioContinuato");
        } else {
            range(ranges, entry, "oraAperturaMattina", "oraChiusuraMattina");
            range(ranges, entry, "oraAperturaPomeriggio", "oraChiusuraPomeriggio");
        }
        return ranges.isEmpty() ? UNKNOWN_DAY : new Day(Kind.HOURS, Collections.unmodifiableList(ranges));
    }

    private static void range(List<int[]> ranges, JSONObject entry, String openKey, String closeKey) {
        int open = minutes(entry.optString(openKey, null));
        int close = minutes(entry.optString(closeKey, null));
        if (open >= 0 && close >= 0 && open != close) ranges.add(new int[]{open, close});
    }

    /** "06:30" or "06:30:00" as minutes after midnight; -1 when missing or malformed. */
    static int minutes(String time) {
        if (time == null || time.equals("null") || time.length() < 5 || time.charAt(2) != ':') return -1;
        try {
            int hour = Integer.parseInt(time.substring(0, 2));
            int minute = Integer.parseInt(time.substring(3, 5));
            if (hour == 24 && minute == 0) return 24 * 60;
            return hour < 24 && minute < 60 ? hour * 60 + minute : -1;
        } catch (NumberFormatException error) {
            return -1;
        }
    }

    public Day day(ZonedDateTime moment) {
        return days[moment.getDayOfWeek().getValue()];
    }

    public Status status(ZonedDateTime moment) {
        int minute = moment.getHour() * 60 + moment.getMinute();
        // A range that closes after midnight keeps the station open into the next morning.
        Day yesterday = days[moment.minusDays(1).getDayOfWeek().getValue()];
        for (int[] range : yesterday.ranges()) {
            if (range[1] < range[0] && minute < range[1]) return Status.OPEN;
        }
        Day today = day(moment);
        switch (today.kind()) {
            case ALL_DAY: return Status.OPEN;
            case CLOSED: return Status.CLOSED;
            case UNKNOWN: return Status.UNKNOWN;
            default:
                for (int[] range : today.ranges()) {
                    boolean open = range[1] > range[0] ? minute >= range[0] && minute < range[1] : minute >= range[0];
                    if (open) return Status.OPEN;
                }
                return Status.CLOSED;
        }
    }

    public List<String> services() {
        return services;
    }

    public String phone() {
        return phone;
    }
}
