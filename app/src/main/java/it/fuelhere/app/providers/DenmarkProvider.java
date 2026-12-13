package it.fuelhere.app.providers;

import org.json.JSONArray;
import org.json.JSONObject;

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

public final class DenmarkProvider implements StationProvider {
    public static final String SOURCE = "https://www.ok.dk/globalassets/pdfer/diverse/offentlig-api-dokumentation.pdf";
    private static final String URL = "https://mobility-prices.ok.dk/api/v1/fuel-prices";
    private volatile JSONArray snapshot;
    private volatile long nextAttempt;
    private volatile boolean refreshing;

    @Override public Bounds coverage() {
        return new Bounds(54.5, 7.8, 58, 15.5);
    }

    private final StationFeedCache cache;
    private boolean readCache;

    public DenmarkProvider(java.io.File directory) {
        cache = new StationFeedCache(directory, "denmark");
    }

    private void preload() {
        synchronized (cache) {
            if (readCache || snapshot != null) return;
            readCache = true;
            try {
                String body = cache.read();
                snapshot = new JSONObject(body).getJSONArray("items");
            } catch (IOException | org.json.JSONException ignored) {
                // No usable saved feed.
            }
        }
    }

    @Override public Source source() {
        return new Source("OK Danmark", "DKK");
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        return refreshing || nextAttempt == 0 || android.os.SystemClock.elapsedRealtime() >= nextAttempt;
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        preload();
        return parse(snapshot, bounds, fuel, mode);
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        return parse(snapshot(), bounds, fuel, mode);
    }

    private synchronized JSONArray snapshot() throws Exception {
        long now = android.os.SystemClock.elapsedRealtime();
        if (nextAttempt == 0 || now >= nextAttempt) {
            refreshing = true;
            nextAttempt = now + TimeUnit.MINUTES.toMillis(1);
            try {
                String body = HttpText.read(URL, 15000, "Accept", "application/json");
                JSONArray fresh = new JSONObject(body).getJSONArray("items");
                if (fresh.length() == 0) throw new IOException("Empty OK Danmark dataset");
                snapshot = fresh;
                try {
                    cache.save(body);
                } catch (IOException error) {
                    StationFeedCache.reportFailure(error);
                }
                nextAttempt = now + TimeUnit.MINUTES.toMillis(2);
            } catch (Exception error) {
                if (snapshot == null) throw error;
            } finally {
                refreshing = false;
            }
        }
        return snapshot;
    }

    static List<MapStation> parse(JSONArray rows, Bounds bounds, FuelType fuel, FuelMode mode) {
        if (rows == null) return List.of();
        String product = switch (fuel) {
            case GASOLINE -> "Blyfri 95";
            case PREMIUM_GASOLINE -> "Oktan 100";
            case DIESEL -> "Svovlfri Diesel";
            default -> "";
        };
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            long facility = row.optLong("facility_number", 0);
            JSONObject coordinates = row.optJSONObject("coordinates");
            if (facility <= 0 || facility >= 1_000_000_000L || coordinates == null) continue;
            double lat = coordinates.optDouble("latitude"), lon = coordinates.optDouble("longitude");
            if (!bounds.contains(lat, lon)) continue;
            double price = Double.NaN;
            long reported = 0;
            JSONArray offers = row.optJSONArray("prices");
            if (offers != null && !product.isEmpty() && mode == FuelMode.LOWEST) {
                for (int offerIndex = 0; offerIndex < offers.length(); offerIndex++) {
                    JSONObject offer = offers.optJSONObject(offerIndex);
                    if (offer == null || !product.equalsIgnoreCase(offer.optString("product_name"))) continue;
                    double amount = offer.optDouble("price");
                    if (!Double.isFinite(amount) || amount <= 0) continue;
                    try {
                        reported = OffsetDateTime.parse(row.optString("last_updated_time")).toEpochSecond();
                        price = amount;
                        break;
                    } catch (DateTimeParseException ignored) {
                        // An invalid timestamp cannot support the age filter.
                    }
                }
            }
            String city = row.optString("city", "");
            String address = (row.optString("street", "") + " " + row.optString("house_number", "")).trim();
            stations.add(new MapStation(-1_000_000_000L - facility, lat, lon, "OK", "",
                    address, city, false, price, false, reported));
        }
        return stations;
    }
}
