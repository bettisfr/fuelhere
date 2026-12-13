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

public final class FranceProvider implements StationProvider {
    public static final String SOURCE = "https://www.prix-carburants.gouv.fr/rubrique/opendata/";
    private static final String URL = "https://data.economie.gouv.fr/api/explore/v2.1/catalog/datasets/"
            + "prix-des-carburants-en-france-flux-instantane-v2/exports/json?select="
            + "id,geom,adresse,ville,pop,gazole_prix,gazole_maj,sp95_prix,sp95_maj,"
            + "e10_prix,e10_maj,sp98_prix,sp98_maj,gplc_prix,gplc_maj";

    private volatile JSONArray snapshot;
    private volatile long nextAttempt;
    private volatile boolean refreshing;

    private final StationFeedCache cache;
    private boolean readCache;

    public FranceProvider(java.io.File directory) {
        cache = new StationFeedCache(directory, "france");
    }

    private void preload() {
        synchronized (cache) {
            if (readCache || snapshot != null) return;
            readCache = true;
            try {
                String body = cache.read();
                snapshot = new JSONArray(body);
            } catch (IOException | org.json.JSONException ignored) {
                // No usable saved feed.
            }
        }
    }

    @Override public Source source() {
        return new Source("Prix des carburants (France)", "EUR", false, true, false);
    }

    @Override public Bounds coverage() {
        return new Bounds(41, -6, 52, 10);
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
                String body = HttpText.read(URL, 20000, "Accept", "application/json");
                JSONArray fresh = new JSONArray(body);
                if (fresh.length() == 0) throw new IOException("Empty French fuel dataset");
                snapshot = fresh;
                try {
                    cache.save(body);
                } catch (IOException error) {
                    StationFeedCache.reportFailure(error);
                }
                nextAttempt = now + TimeUnit.MINUTES.toMillis(10);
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
        String[] products = switch (fuel) {
            case GASOLINE -> new String[]{"sp95", "e10"};
            case PREMIUM_GASOLINE -> new String[]{"sp98"};
            case DIESEL -> new String[]{"gazole"};
            case LPG -> new String[]{"gplc"};
            default -> new String[0];
        };
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            long sourceId = row.optLong("id", 0);
            JSONObject geom = row.optJSONObject("geom");
            if (sourceId <= 0 || sourceId >= 1_000_000_000L || geom == null) continue;
            double lat = geom.optDouble("lat"), lon = geom.optDouble("lon");
            if (!bounds.contains(lat, lon)) continue;
            double price = Double.NaN;
            long reported = 0;
            // France publishes one pump price per product without a service breakdown.
            if (mode == FuelMode.LOWEST) {
                for (String product : products) {
                    double offer = row.optDouble(product + "_prix");
                    if (!Double.isFinite(offer) || offer <= 0 || (!Double.isNaN(price) && offer >= price)) continue;
                    try {
                        long updated = OffsetDateTime.parse(row.optString(product + "_maj")).toEpochSecond();
                        reported = updated;
                        price = offer;
                    } catch (DateTimeParseException ignored) {
                        // An invalid timestamp cannot support the age filter.
                    }
                }
            }
            String city = row.optString("ville", "");
            stations.add(new MapStation(-sourceId, lat, lon, null, city, row.optString("adresse", ""),
                    city, "A".equals(row.optString("pop")), price, false, reported));
        }
        return stations;
    }
}
