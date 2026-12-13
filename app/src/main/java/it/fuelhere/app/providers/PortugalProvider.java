package it.fuelhere.app.providers;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class PortugalProvider implements StationProvider {
    public static final String SOURCE = "https://precoscombustiveis.dgeg.gov.pt/";
    private static final String SEARCH = SOURCE + "api/PrecoComb/PesquisarPostos?";
    private static final DateTimeFormatter REPORTED = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final int PAGE_SIZE = 4000;

    private record Snapshot(List<MapStation> stations, long nextAttempt, boolean refreshing) {}
    private final Map<Integer, Snapshot> snapshots = new ConcurrentHashMap<>();

    private final java.io.File directory;
    private final Object cacheLock = new Object();
    private final java.util.Set<Integer> readCache = new java.util.HashSet<>();

    public PortugalProvider(java.io.File directory) {
        this.directory = directory;
    }

    private StationFeedCache cache(int product) {
        return new StationFeedCache(directory, "portugal-" + product);
    }

    private void preload(int product) {
        if (product == 0) return;
        synchronized (cacheLock) {
            if (snapshots.containsKey(product) || !readCache.add(product)) return;
            try {
                JSONArray rows = new JSONArray(cache(product).read());
                List<MapStation> stations = new ArrayList<>();
                for (int i = 0; i < rows.length(); i++) {
                    MapStation station = parse(rows.getJSONObject(i));
                    if (station != null) stations.add(station);
                }
                snapshots.put(product, new Snapshot(stations, 0, false));
            } catch (IOException | org.json.JSONException ignored) {
                // No usable saved feed.
            }
        }
    }

    @Override public Bounds coverage() {
        return new Bounds(36.8, -9.6, 42.2, -6.1);
    }

    @Override public Source source() {
        return new Source("DGEG · Portugal", "EUR", false, true, false);
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        int product = product(fuel);
        if (product == 0 || mode != FuelMode.LOWEST) return false;
        Snapshot cached = snapshots.get(product);
        return cached == null || cached.refreshing() || android.os.SystemClock.elapsedRealtime() >= cached.nextAttempt();
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        preload(product(fuel));
        Snapshot cached = snapshots.get(product(fuel));
        return cached == null || mode != FuelMode.LOWEST ? List.of() : inBounds(cached.stations(), bounds);
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        int product = product(fuel);
        if (product == 0 || mode != FuelMode.LOWEST) return List.of();
        return inBounds(snapshot(product), bounds);
    }

    private static int product(FuelType fuel) {
        return switch (fuel) {
            case GASOLINE -> 3201;
            case PREMIUM_GASOLINE -> 3400;
            case DIESEL -> 2101;
            case PREMIUM_DIESEL -> 2105;
            case LPG -> 1120;
            case CNG -> 1143;
            case LNG -> 1142;
            default -> 0;
        };
    }

    private static List<MapStation> inBounds(List<MapStation> snapshot, Bounds bounds) {
        List<MapStation> stations = new ArrayList<>();
        for (MapStation station : snapshot) {
            if (bounds.contains(station.latitude(), station.longitude())) stations.add(station);
        }
        return stations;
    }

    private synchronized List<MapStation> snapshot(int product) throws Exception {
        long now = android.os.SystemClock.elapsedRealtime();
        Snapshot cached = snapshots.get(product);
        if (cached != null && now < cached.nextAttempt()) return cached.stations();
        List<MapStation> previous = cached == null ? List.of() : cached.stations();
        snapshots.put(product, new Snapshot(previous, now + TimeUnit.MINUTES.toMillis(2), true));
        try {
            List<MapStation> stations = new ArrayList<>();
            JSONArray saved = new JSONArray();
            for (int page = 1; ; page++) {
                String url = SEARCH + "idsTiposComb=" + product + "&qtdPorPagina=" + PAGE_SIZE + "&pagina=" + page;
                JSONObject response = new JSONObject(HttpText.read(url, 20000, "Accept", "application/json"));
                if (!response.optBoolean("status")) throw new IOException("DGEG search failed");
                JSONArray rows = response.getJSONArray("resultado");
                if (rows.length() == 0) break;
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.getJSONObject(i);
                    MapStation station = parse(row);
                    if (station != null) {
                        saved.put(row);
                        stations.add(station);
                    }
                }
                int total = rows.getJSONObject(0).optInt("Quantidade", rows.length());
                if (page * PAGE_SIZE >= total) break;
                if (page >= 10) throw new IOException("Unexpected DGEG result size");
            }
            synchronized (cacheLock) {
                try {
                    cache(product).save(saved.toString());
                } catch (IOException error) {
                    StationFeedCache.reportFailure(error);
                }
            }
            snapshots.put(product, new Snapshot(stations, now + TimeUnit.MINUTES.toMillis(30), false));
            return stations;
        } catch (Exception error) {
            snapshots.put(product, new Snapshot(previous, now + TimeUnit.MINUTES.toMillis(2), false));
            if (previous.isEmpty()) throw error;
            return previous;
        }
    }

    private static MapStation parse(JSONObject row) {
        long id = row.optLong("Id", 0);
        double lat = row.optDouble("Latitude"), lon = row.optDouble("Longitude");
        if (id <= 0 || id >= 1_000_000_000L || !Double.isFinite(lat) || !Double.isFinite(lon)) return null;
        double price;
        try {
            price = Double.parseDouble(row.optString("Preco").replace("€", "").trim().replace(",", "."));
        } catch (NumberFormatException error) {
            price = Double.NaN;
        }
        if (!Double.isFinite(price) || price <= 0) price = Double.NaN;
        long reported = 0;
        try {
            reported = LocalDateTime.parse(row.optString("DataAtualizacao"), REPORTED).atZone(LISBON).toEpochSecond();
        } catch (DateTimeParseException ignored) {
            // The station may still have a valid price.
        }
        return new MapStation(-4_000_000_000L - id, lat, lon, row.optString("Marca"), row.optString("Nome"),
                row.optString("Morada"), row.optString("Localidade"),
                "Auto-estrada".equalsIgnoreCase(row.optString("TipoPosto")), price, false, reported);
    }
}
