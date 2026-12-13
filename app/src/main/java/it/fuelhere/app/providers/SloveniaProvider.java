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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class SloveniaProvider implements StationProvider {
    public static final String SOURCE = "https://goriva.si/";
    public static final String MIRROR = "https://geiserx.github.io/Pumperly/data/fuel-sources/#slovenia";
    private static final Bounds COVERAGE = new Bounds(45.4, 13.35, 46.95, 16.65);
    private static final String URL = "https://pumperly.com/api/stations?bbox=13.35,45.4,16.65,46.95&fuel=";

    private record Snapshot(List<MapStation> stations, long nextAttempt, boolean refreshing) {}

    private final File directory;
    private final Map<String, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Object cacheLock = new Object();

    public SloveniaProvider(File directory) {
        this.directory = directory;
    }

    @Override public Bounds coverage() {
        return COVERAGE;
    }

    @Override public Source source() {
        return new Source("goriva.si · Pumperly", "EUR", true);
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        String grade = grade(fuel, mode);
        if (grade == null) return List.of();
        synchronized (cacheLock) {
            if (!snapshots.containsKey(grade)) {
                List<MapStation> stations = List.of();
                try {
                    stations = parse(cache(grade).read());
                } catch (IOException | JSONException ignored) {
                    // No usable saved feed.
                }
                snapshots.put(grade, new Snapshot(stations, 0, false));
            }
        }
        return inBounds(snapshots.get(grade).stations(), bounds);
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        String grade = grade(fuel, mode);
        if (grade == null) return false;
        Snapshot snapshot = snapshots.get(grade);
        return snapshot == null || snapshot.refreshing() || SystemClock.elapsedRealtime() >= snapshot.nextAttempt();
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        String grade = grade(fuel, mode);
        return grade == null ? List.of() : inBounds(refresh(grade), bounds);
    }

    private synchronized List<MapStation> refresh(String grade) throws IOException, JSONException {
        long now = SystemClock.elapsedRealtime();
        Snapshot current = snapshots.get(grade);
        if (current != null && now < current.nextAttempt()) return current.stations();
        List<MapStation> saved = current == null ? List.of() : current.stations();
        long retry = now + TimeUnit.MINUTES.toMillis(2);
        snapshots.put(grade, new Snapshot(saved, retry, true));
        try {
            String body = HttpText.read(URL + grade, 15000, "Accept", "application/json");
            List<MapStation> latest = parse(body);
            if (latest.isEmpty() && !saved.isEmpty()) throw new IOException("Empty Slovenian station feed");
            snapshots.put(grade, new Snapshot(latest, now + TimeUnit.HOURS.toMillis(1), false));
            try {
                cache(grade).save(body);
            } catch (IOException error) {
                StationFeedCache.reportFailure(error);
            }
            return latest;
        } catch (IOException | JSONException error) {
            snapshots.put(grade, new Snapshot(saved, retry, false));
            if (saved.isEmpty()) throw error;
            return saved;
        }
    }

    private StationFeedCache cache(String grade) {
        return new StationFeedCache(directory, "slovenia-" + grade);
    }

    private static List<MapStation> inBounds(List<MapStation> stations, Bounds bounds) {
        List<MapStation> visible = new ArrayList<>();
        for (MapStation station : stations) {
            if (bounds.contains(station.latitude(), station.longitude())) visible.add(station);
        }
        return visible;
    }

    private static String grade(FuelType fuel, FuelMode mode) {
        if (mode != FuelMode.LOWEST) return null;
        return switch (fuel) {
            case GASOLINE -> "E5";
            case PREMIUM_GASOLINE -> "E5_98";
            case DIESEL -> "B7";
            case PREMIUM_DIESEL -> "B7_PREMIUM";
            case LPG -> "LPG";
            case HVO -> "HVO";
            case CNG -> "CNG";
            case LNG -> "LNG";
            default -> null;
        };
    }

    static List<MapStation> parse(String body) throws JSONException {
        JSONArray features = new JSONObject(body).getJSONArray("features");
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.optJSONObject(i);
            if (feature == null) continue;
            JSONObject fields = feature.optJSONObject("properties");
            JSONObject geometry = feature.optJSONObject("geometry");
            if (fields == null || geometry == null || !"SI".equals(fields.optString("country"))
                    || !"EUR".equals(fields.optString("currency"))) continue;
            JSONArray coords = geometry.optJSONArray("coordinates");
            long id = fields.optLong("externalId", 0);
            double price = fields.optDouble("price");
            if (coords == null || id <= 0 || id >= 1_000_000_000L || !Double.isFinite(price) || price < 0.1) continue;
            double lon = coords.optDouble(0), lat = coords.optDouble(1);
            if (!COVERAGE.contains(lat, lon)) continue;
            long observed = 0;
            try {
                observed = OffsetDateTime.parse(fields.optString("reportedAt")).toEpochSecond();
            } catch (DateTimeParseException ignored) {
                // Prices without a date remain visible outside the recency filter.
            }
            String name = fields.optString("name", "");
            String brand = fields.isNull("brand") ? name : fields.optString("brand", name);
            stations.add(new MapStation(-5_000_000_000L - id, lat, lon, brand, name,
                    fields.optString("address", ""), fields.optString("city", ""), false, price, false, observed));
        }
        return stations;
    }
}
