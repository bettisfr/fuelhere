package it.fuelhere.app.ui;

import android.content.Context;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

import it.fuelhere.app.R;
import it.fuelhere.app.data.OpeningHours;

/** A station's declared hours in words: open or closed now, today's hours, services and phone. */
public final class HoursText {
    public static final ZoneId ITALIAN_TIME = ZoneId.of("Europe/Rome");

    private HoursText() {}

    public static ZonedDateTime now() {
        return ZonedDateTime.now(ITALIAN_TIME);
    }

    public static String status(Context context, OpeningHours.Status status) {
        return context.getString(switch (status) {
            case OPEN -> R.string.hours_open;
            case CLOSED -> R.string.hours_closed;
            case UNKNOWN -> R.string.hours_unknown;
        });
    }

    /** "Today: 06:30–12:30, 14:30–20:00", or null when today is not declared. */
    public static String today(Context context, OpeningHours hours, ZonedDateTime now) {
        OpeningHours.Day today = hours.day(now);
        String text = switch (today.kind()) {
            case ALL_DAY -> context.getString(R.string.hours_all_day);
            case CLOSED -> context.getString(R.string.hours_closed_day);
            case HOURS -> ranges(today.ranges());
            case UNKNOWN -> null;
        };
        return text == null ? null : context.getString(R.string.hours_today, text);
    }

    public static String services(Context context, OpeningHours hours) {
        return hours.services().isEmpty() ? null
                : context.getString(R.string.hours_services, String.join(", ", hours.services()));
    }

    public static String phone(Context context, OpeningHours hours) {
        return hours.phone() == null ? null : context.getString(R.string.hours_phone, hours.phone());
    }

    static String ranges(List<int[]> ranges) {
        StringBuilder text = new StringBuilder();
        for (int[] range : ranges) {
            if (text.length() > 0) text.append(", ");
            text.append(clock(range[0])).append('–').append(clock(range[1]));
        }
        return text.toString();
    }

    private static String clock(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60 % 24, minutes % 60);
    }
}
