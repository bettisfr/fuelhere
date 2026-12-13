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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class PumperlyProvider implements StationProvider {
    public static final String SOURCE = "https://geiserx.github.io/Pumperly/data/fuel-sources/";
    private static final String URL = "https://pumperly.com/api/stations";
    private static final List<Country> COUNTRIES = List.of(
            new Country("DE", "EUR", 47.2, 5.8, 55.2, 15.1, "E10", "E5_98", "Tankerkönig / MTS-K"),
            new Country("HR", "EUR", 42.3, 13.4, 46.6, 19.5, "E5", "E5_98", "MZOE"),
            new Country("AT", "EUR", 46.3, 9.5, 49.1, 17.2, "E5", "E5_98", "E-Control"),
            new Country("BE", "EUR", 49.4, 2.5, 51.6, 6.5, "E10", "E5_98", "ANWB"),
            new Country("NL", "EUR", 50.7, 3.2, 53.8, 7.3, "E10", "E5_98", "ANWB"),
            new Country("LU", "EUR", 49.4, 5.7, 50.3, 6.6, "E10", "E5_98", "ANWB"),
            new Country("FI", "EUR", 59.7, 19.4, 70.2, 31.7, "E10", "E5_98", "polttoaine.net"),
            new Country("GR", "EUR", 34.7, 19.3, 42, 30, "E5", "E5_98", "FuelGR"),
            new Country("CY", "EUR", 34.5, 32.1, 35.8, 34.7, "E5", "E5_98", "Consumer Protection Service"),
            new Country("IS", "ISK", 63.2, -24.8, 66.7, -13.3, "E5", "E5_98", "Gasvaktin"),
            new Country("MD", "MDL", 45.4, 26.5, 48.6, 30.2, "E5", "E5_98", "ANRE"),
            new Country("RS", "RSD", 42.1, 18.7, 46.3, 23.1, "E5", "E5_98", "NIS / CenaGoriva.com"),
            new Country("SE", "SEK", 55.2, 10.8, 69.2, 24.3, "E5", "E5_98", "bensinpriser.nu"),
            new Country("PL", "PLN", 49, 14.1, 55.2, 24.2, "E5", "E5_98", "Fuelo.net"),
            new Country("CZ", "CZK", 48.5, 12, 51.1, 19, "E5", "E5_98", "Fuelo.net"),
            new Country("CH", "CHF", 45.7, 5.9, 47.9, 10.6, "E5", "E5_98", "Fuelo.net"),
            new Country("NO", "NOK", 57.8, 4.3, 71.4, 31.4, "E5", "E5_98", "DrivstoffAppen"),
            new Country("HU", "HUF", 45.7, 16, 48.7, 23, "E5", "E5_98", "Fuelo.net"),
            new Country("LT", "EUR", 53.8, 20.8, 56.5, 26.9, "E5", "E5_98", "Fuelo.net"),
            new Country("BG", "EUR", 41.1, 22.3, 44.3, 28.7, "E5", "E5_98", "Fuelo.net"),
            new Country("SK", "EUR", 47.7, 16.8, 49.7, 22.6, "E5", "E5_98", "Fuelo.net"),
            new Country("LV", "EUR", 55.6, 20.8, 58.2, 28.3, "E5", "E5_98", "Fuelo.net"),
            new Country("EE", "EUR", 57.4, 21.7, 59.9, 28.3, "E5", "E5_98", "Fuelo.net"),
            new Country("BA", "BAM", 42.5, 15.6, 45.4, 19.7, "E5", "E5_98", "Fuelo.net"),
            new Country("MK", "MKD", 40.8, 20.4, 42.4, 23.1, "E5", "E5_98", "Fuelo.net"),
            new Country("TR", "TRY", 40.5, 25.6, 42.2, 29.2, "E5", "E5_98", "Fuelo.net")
    );

    private record Country(String code, String currency, Bounds bounds, String gasoline, String premium,
                           String upstream) {
        Country(String code, String currency, double south, double west, double north, double east,
                String gasoline, String premium, String upstream) {
            this(code, currency, new Bounds(south, west, north, east), gasoline, premium, upstream);
        }
    }

    private record Snapshot(List<MapStation> stations, long nextAttempt, boolean refreshing) {}

    private final Country country;
    private final File directory;
    private final Source source;
    private final Map<String, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Object cacheLock = new Object();

    private PumperlyProvider(File directory, Country country) {
        this.directory = directory;
        this.country = country;
        source = new Source(country.upstream() + " · Pumperly", country.currency(), true, false, "GR".equals(country.code()));
    }

    public static List<StationProvider> europeanProviders(File directory) {
        List<StationProvider> providers = new ArrayList<>();
        for (Country country : COUNTRIES) providers.add(new PumperlyProvider(directory, country));
        return providers;
    }

    public static boolean supports(String countryCode) {
        return COUNTRIES.stream().anyMatch(country -> country.code().equals(countryCode));
    }

    @Override public Bounds coverage() {
        return country.bounds();
    }

    @Override public Source source() {
        return source;
    }

    @Override public List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode) {
        String grade = grade(fuel, mode);
        if (grade == null) return List.of();
        synchronized (cacheLock) {
            if (!snapshots.containsKey(grade)) {
                List<MapStation> stations = List.of();
                try {
                    stations = parse(new JSONArray(cache(grade).read()));
                } catch (IOException | JSONException ignored) {
                    // Nothing saved for this country and grade.
                }
                snapshots.put(grade, new Snapshot(stations, 0, false));
            }
        }
        return visible(snapshots.get(grade).stations(), bounds);
    }

    @Override public boolean needsRefresh(FuelType fuel, FuelMode mode) {
        String grade = grade(fuel, mode);
        if (grade == null) return false;
        Snapshot snapshot = snapshots.get(grade);
        return snapshot == null || snapshot.refreshing() || SystemClock.elapsedRealtime() >= snapshot.nextAttempt();
    }

    @Override public List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception {
        String grade = grade(fuel, mode);
        return grade == null ? List.of() : visible(refresh(grade), bounds);
    }

    private synchronized List<MapStation> refresh(String grade) throws IOException, JSONException {
        long now = SystemClock.elapsedRealtime();
        Snapshot current = snapshots.get(grade);
        if (current != null && now < current.nextAttempt()) return current.stations();
        List<MapStation> saved = current == null ? List.of() : current.stations();
        long retry = now + TimeUnit.MINUTES.toMillis(5);
        snapshots.put(grade, new Snapshot(saved, retry, true));
        try {
            JSONArray features = new JSONArray();
            fetch(features, coverage(), grade, 0);
            List<MapStation> latest = parse(features);
            long interval = latest.isEmpty() ? TimeUnit.HOURS.toMillis(6) : TimeUnit.HOURS.toMillis(1);
            if (latest.isEmpty() && !saved.isEmpty()) throw new IOException("Empty Pumperly feed for " + country.code());
            snapshots.put(grade, new Snapshot(latest, now + interval, false));
            try {
                cache(grade).save(features.toString());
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

    private void fetch(JSONArray output, Bounds box, String grade, int depth) throws IOException, JSONException {
        String url = URL + "?bbox=" + box.west() + "," + box.south() + "," + box.east() + "," + box.north()
                + "&fuel=" + grade;
        JSONObject data = new JSONObject(HttpText.read(url, 18000, "Accept", "application/json"));
        if (data.optBoolean("truncated")) {
            if (depth >= 3) throw new IOException("Truncated Pumperly feed for " + country.code());
            double middle = (box.west() + box.east()) / 2;
            fetch(output, new Bounds(box.south(), box.west(), box.north(), middle), grade, depth + 1);
            fetch(output, new Bounds(box.south(), middle, box.north(), box.east()), grade, depth + 1);
            return;
        }
        JSONArray features = data.getJSONArray("features");
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.optJSONObject(i);
            JSONObject fields = feature == null ? null : feature.optJSONObject("properties");
            if (fields != null && country.code().equals(fields.optString("country"))) output.put(feature);
        }
    }

    private List<MapStation> parse(JSONArray features) {
        List<MapStation> stations = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < features.length(); i++) {
            JSONObject feature = features.optJSONObject(i);
            if (feature == null) continue;
            JSONObject fields = feature.optJSONObject("properties");
            JSONObject geometry = feature.optJSONObject("geometry");
            if (fields == null || geometry == null || !country.code().equals(fields.optString("country"))
                    || !country.currency().equals(fields.optString("currency"))) continue;
            JSONArray coords = geometry.optJSONArray("coordinates");
            String id = fields.optString("id");
            double price = fields.optDouble("price");
            if (coords == null || id.length() < 13 || !Double.isFinite(price) || price < 0.1) continue;
            double lon = coords.optDouble(0), lat = coords.optDouble(1);
            if (!coverage().contains(lat, lon)) continue;
            long stationId;
            try {
                // Keep IDs inside the safe integer range of the WebView.
                stationId = -1_000_000_000_000_000L - Long.parseLong(id.replace("-", "").substring(0, 12), 16);
            } catch (NumberFormatException | IndexOutOfBoundsException error) {
                continue;
            }
            if (!seen.add(stationId)) continue;
            long observed = 0;
            try {
                observed = OffsetDateTime.parse(fields.optString("reportedAt")).toEpochSecond();
            } catch (DateTimeParseException ignored) {
                // No observation date is available.
            }
            String name = fields.optString("name", "");
            String brand = fields.isNull("brand") ? name : fields.optString("brand", name);
            stations.add(new MapStation(stationId, lat, lon, brand, name, fields.optString("address", ""),
                    fields.optString("city", ""), false, price, false, observed));
        }
        return stations;
    }

    private static List<MapStation> visible(List<MapStation> stations, Bounds bounds) {
        List<MapStation> result = new ArrayList<>();
        for (MapStation station : stations) {
            if (bounds.contains(station.latitude(), station.longitude())) result.add(station);
        }
        return result;
    }

    private StationFeedCache cache(String grade) {
        return new StationFeedCache(directory, "pumperly-" + country.code() + "-" + grade);
    }

    private String grade(FuelType fuel, FuelMode mode) {
        if (mode != FuelMode.LOWEST) return null;
        return switch (fuel) {
            case GASOLINE -> country.gasoline();
            case PREMIUM_GASOLINE -> country.premium();
            case DIESEL -> "B7";
            case PREMIUM_DIESEL -> "B7_PREMIUM";
            case LPG -> "LPG";
            case HVO -> "HVO";
            case CNG -> "CNG";
            case LNG -> "LNG";
            default -> null;
        };
    }
}
