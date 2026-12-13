package it.fuelhere.app.providers;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class UnitedKingdomProvider implements StationProvider {
    public static final String SOURCE = "https://cheapfuelnearme.uk/api/";
    private static final String URL = SOURCE + "v1/stations.json";
    private final StationFeedCache cache;
    private volatile JSONArray snapshot;
    private volatile long nextAttempt;
    private volatile boolean refreshing;
    private boolean readCache;

    public UnitedKingdomProvider(File directory) {
        cache = new StationFeedCache(directory, "united-kingdom");
    }

    @Override public Bounds coverage() {
        return new Bounds(49.8, -8.7, 61, 2);
    }

    @Override public Source source() {
        return new Source("Fuel Finder · Cheap Fuel Near Me", "GBP");
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        return refreshing || nextAttempt == 0 || SystemClock.elapsedRealtime() >= nextAttempt;
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        synchronized (cache) {
            if (!readCache && snapshot == null) {
                readCache = true;
                try {
                    snapshot = new JSONObject(cache.read()).getJSONArray("stations");
                } catch (IOException | JSONException ignored) {
                    // No usable saved feed.
                }
            }
        }
        return parse(snapshot, bounds, fuel, mode);
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        return parse(refresh(), bounds, fuel, mode);
    }

    private synchronized JSONArray refresh() throws Exception {
        if (nextAttempt != 0 && SystemClock.elapsedRealtime() < nextAttempt) return snapshot;
        refreshing = true;
        long now = SystemClock.elapsedRealtime();
        nextAttempt = now + TimeUnit.MINUTES.toMillis(2);
        try {
            String body = HttpText.read(URL, 20000, "Accept", "application/json");
            JSONArray fresh = new JSONObject(body).getJSONArray("stations");
            if (fresh.length() == 0) throw new IOException("Empty UK Fuel Finder dataset");
            snapshot = fresh;
            try {
                cache.save(body);
            } catch (IOException error) {
                StationFeedCache.reportFailure(error);
            }
            nextAttempt = now + TimeUnit.HOURS.toMillis(1);
        } catch (IOException | JSONException error) {
            if (snapshot == null) throw error;
        } finally {
            refreshing = false;
        }
        return snapshot;
    }

    static List<MapStation> parse(JSONArray rows, Bounds bounds, FuelType fuel, FuelMode mode) {
        if (rows == null) return List.of();
        String grade = switch (fuel) {
            case GASOLINE -> "E10";
            case PREMIUM_GASOLINE -> "E5";
            case DIESEL -> "B7S";
            case PREMIUM_DIESEL -> "B7P";
            case HVO -> "HVO";
            default -> "";
        };
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null || "district_centre".equals(row.optString("location_repaired"))) continue;
            double lat = row.optDouble("lat"), lon = row.optDouble("lon");
            if (!bounds.contains(lat, lon)) continue;
            String id = row.optString("id");
            if (id.length() != 8) continue;
            long stationId;
            try {
                stationId = -10_000_000_000L - Long.parseUnsignedLong(id, 16);
            } catch (NumberFormatException ignored) {
                continue;
            }
            double price = Double.NaN;
            long reported = 0;
            JSONObject prices = row.optJSONObject("prices");
            JSONObject offer = prices == null ? null : prices.optJSONObject(grade);
            if (offer != null && mode == FuelMode.LOWEST) {
                double pence = offer.optDouble("pence_per_litre");
                if (Double.isFinite(pence) && pence > 0) {
                    try {
                        reported = OffsetDateTime.parse(offer.optString("submitted_at")).toEpochSecond();
                        price = pence;
                    } catch (DateTimeParseException ignored) {
                        // The publisher requires a dated price.
                    }
                }
            }
            String name = row.optString("name", "");
            String postcode = row.optString("postcode", "");
            String address = postcode.isEmpty() ? name : name + " · " + postcode;
            stations.add(new MapStation(stationId, lat, lon, row.optString("brand", ""), name, address,
                    row.optString("town", ""), false, price, false, reported));
        }
        return stations;
    }
}
