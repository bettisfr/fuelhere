package it.fuelhere.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** The stations the user starred, kept on the phone by their MIMIT id. */
public final class Favorites {
    private static final String FILE = "favorites";
    private static final String KEY = "stations";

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
        if (now) ids.add(key);
        preferences(context).edit().putStringSet(KEY, ids).apply();
        return now;
    }
}
