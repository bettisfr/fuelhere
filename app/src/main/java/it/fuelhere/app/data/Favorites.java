package it.fuelhere.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The stations the user starred, kept on the phone by their MIMIT id. */
public final class Favorites {
    private static final String FILE = "favorites";
    private static final String KEY = "stations";

    public enum Order { DISTANCE, PRICE, CUSTOM }

    public static Order order(Context context) {
        try {
            return Order.valueOf(preferences(context).getString("sort", Order.DISTANCE.name()));
        } catch (IllegalArgumentException ignored) {
            return Order.DISTANCE;
        }
    }

    public static void saveOrder(Context context, Order order) {
        preferences(context).edit().putString("sort", order.name()).apply();
    }

    public static List<Long> orderedIds(Context context) {
        Set<Long> remaining = all(context);
        List<Long> ordered = new ArrayList<>();
        for (String value : preferences(context).getString("manual", "").split(",")) {
            try {
                long id = Long.parseLong(value);
                if (remaining.remove(id)) ordered.add(id);
            } catch (NumberFormatException ignored) { }
        }
        remaining.stream().sorted().forEach(ordered::add);
        return ordered;
    }

    private static String serialize(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }

    public static synchronized void move(Context context, long id, int step) {
        List<Long> ids = orderedIds(context);
        int index = ids.indexOf(id);
        int target = index + step;
        if (index < 0 || target < 0 || target >= ids.size()) return;
        Collections.swap(ids, index, target);
        preferences(context).edit().putString("manual", serialize(ids)).apply();
    }

    private Favorites() {}

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static Set<Long> all(Context context) {
        Set<Long> ids = new HashSet<>();
        for (String id : preferences(context).getStringSet(KEY, Set.of())) {
            try {
                ids.add(Long.parseLong(id));
            } catch (NumberFormatException ignored) { }
        }
        return ids;
    }

    public static boolean contains(Context context, long id) {
        return preferences(context).getStringSet(KEY, Set.of()).contains(Long.toString(id));
    }

    /** Stars or unstars {@code id}; returns whether it is a favorite now. */
    public static synchronized boolean toggle(Context context, long id) {
        Set<String> ids = new HashSet<>(preferences(context).getStringSet(KEY, Set.of()));
        String key = Long.toString(id);
        boolean now = !ids.remove(key);
        List<Long> manual = orderedIds(context);
        if (now) {
            ids.add(key);
            manual.add(id);
        } else {
            manual.remove(Long.valueOf(id));
        }
        preferences(context).edit().putStringSet(KEY, ids).putString("manual", serialize(manual)).apply();
        return now;
    }
}
