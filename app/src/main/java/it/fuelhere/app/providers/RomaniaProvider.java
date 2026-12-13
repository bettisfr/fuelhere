package it.fuelhere.app.providers;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.R;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class RomaniaProvider implements StationProvider {
    public static final String SOURCE = "https://pretcarburant.ro/api";
    private static final String URL = "https://pretcarburant.ro/api/v1/statii";
    private static final String NEXT_FETCH = "next_fetch";
    private static final long PUBLIC_INTERVAL = TimeUnit.DAYS.toMillis(7);
    private static final Object CACHE_LOCK = new Object();
    private final AtomicFile cache;
    private final android.content.res.AssetManager assets;
    private final SharedPreferences preferences;
    private final Source source;
    private volatile JSONArray snapshot;
    private volatile boolean refreshing;

    public RomaniaProvider(Context context) {
        assets = context.getAssets();
        cache = new AtomicFile(new File(context.getFilesDir(), "romania-stations.json"));
        preferences = context.getSharedPreferences("romania_prices", Context.MODE_PRIVATE);
        source = new Source(context.getString(R.string.map_romania_sample), "RON");
    }

    @Override public Bounds coverage() {
        return new Bounds(43.5, 20, 48.5, 30);
    }

    @Override public Source source() {
        return source;
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        return parse(snapshot(), bounds, fuel, mode);
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        return refreshing || System.currentTimeMillis() >= preferences.getLong(NEXT_FETCH, 0);
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        return parse(savedSnapshot(), bounds, fuel, mode);
    }

    private JSONArray savedSnapshot() {
        synchronized (cache) {
            if (snapshot == null) {
                try {
                    snapshot = new JSONObject(new String(cache.readFully(), StandardCharsets.UTF_8)).getJSONArray("statii");
                } catch (IOException | org.json.JSONException ignored) {
                    snapshot = bundledSample();
                }
            }
            return snapshot;
        }
    }

    private JSONArray snapshot() throws Exception {
        synchronized (CACHE_LOCK) {
            savedSnapshot();
            long now = System.currentTimeMillis();
            if (now < preferences.getLong(NEXT_FETCH, 0)) return snapshot;
            refreshing = true;
            preferences.edit().putLong(NEXT_FETCH, now + PUBLIC_INTERVAL).commit();
            try {
                String body = HttpText.read(URL, 15000, "Accept", "application/json");
                JSONArray fresh = new JSONObject(body).getJSONArray("statii");
                if (fresh.length() == 0) throw new IOException("Empty Romanian fuel sample");
                snapshot = fresh;
                synchronized (cache) {
                    writeCache(body);
                }
            } catch (Exception error) {
                if (snapshot == null) throw error;
            } finally {
                refreshing = false;
            }
            return snapshot;
        }
    }

    private JSONArray bundledSample() {
        try (InputStream input = assets.open("romania-stations.json");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) bytes.write(buffer, 0, n);
            return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("statii");
        } catch (IOException | org.json.JSONException error) {
            android.util.Log.w("FuelHere", "Bundled Romanian sample unavailable", error);
            return null;
        }
    }

    private void writeCache(String body) throws IOException {
        FileOutputStream output = cache.startWrite();
        try {
            output.write(body.getBytes(StandardCharsets.UTF_8));
            cache.finishWrite(output);
        } catch (IOException error) {
            cache.failWrite(output);
            throw error;
        }
    }

    static List<MapStation> parse(JSONArray rows, Bounds bounds, FuelType fuel, FuelMode mode) {
        if (rows == null) return List.of();
        String product = switch (fuel) {
            case GASOLINE -> "benzina_standard";
            case PREMIUM_GASOLINE -> "benzina_premium";
            case DIESEL -> "motorina_standard";
            case PREMIUM_DIESEL -> "motorina_premium";
            case LPG -> "gpl";
            default -> "";
        };
        Map<Long, MapStation> stations = new LinkedHashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String sourceId = row.optString("id");
            if (!sourceId.matches("[0-9a-fA-F]{12}")) continue;
            long id = -1_000_000_000_000L - Long.parseLong(sourceId, 16);
            double lat = row.optDouble("lat"), lon = row.optDouble("lng");
            if (!bounds.contains(lat, lon)) continue;
            long reported = observation(row.optString("pret_masurat_la"));
            if (reported == 0) reported = observation(row.optString("observat_la"));
            double price = row.optDouble("pret");
            if (!Double.isFinite(price) || price <= 0 || !product.equals(row.optString("tip"))
                    || mode != FuelMode.LOWEST || reported == 0) {
                price = Double.NaN;
                reported = 0;
            }
            MapStation candidate = new MapStation(id, lat, lon, row.optString("brand", ""), "",
                    row.optString("adresa", ""), row.optString("oras", ""), false, price, false, reported);
            MapStation old = stations.get(id);
            if (old == null || candidate.reportedAt() > old.reportedAt()
                    || (candidate.reportedAt() == old.reportedAt() && candidate.price() < old.price())) {
                stations.put(id, candidate);
            }
        }
        return new ArrayList<>(stations.values());
    }

    private static long observation(String date) {
        try {
            // Date-only observations need to stay on the same calendar day in the map.
            return date.length() == 10 ? LocalDate.parse(date).atTime(12, 0).toEpochSecond(ZoneOffset.UTC)
                    : OffsetDateTime.parse(date).toEpochSecond();
        } catch (DateTimeParseException error) {
            return 0;
        }
    }
}
