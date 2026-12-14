package it.fuelhere.app.data;

import android.content.Context;

/** How far the Nearest and Cheapest lists look around the place, in kilometers, chosen in the settings. */
public final class ListRadius {
    public static final int MIN_KM = 1, MAX_KM = 50;
    public static final int NEAREST_DEFAULT_KM = 25, CHEAPEST_DEFAULT_KM = 10;
    private static final String NEAREST = "nearestKm", CHEAPEST = "cheapestKm";

    private ListRadius() {}

    public static int nearest(Context context) {
        return read(context, NEAREST, NEAREST_DEFAULT_KM);
    }

    public static int cheapest(Context context) {
        return read(context, CHEAPEST, CHEAPEST_DEFAULT_KM);
    }

    public static void saveNearest(Context context, int km) {
        context.getSharedPreferences("lists", Context.MODE_PRIVATE).edit().putInt(NEAREST, clamp(km)).apply();
    }

    public static void saveCheapest(Context context, int km) {
        context.getSharedPreferences("lists", Context.MODE_PRIVATE).edit().putInt(CHEAPEST, clamp(km)).apply();
    }

    private static int read(Context context, String key, int fallback) {
        return clamp(context.getSharedPreferences("lists", Context.MODE_PRIVATE).getInt(key, fallback));
    }

    static int clamp(int km) {
        return Math.max(MIN_KM, Math.min(MAX_KM, km));
    }
}
