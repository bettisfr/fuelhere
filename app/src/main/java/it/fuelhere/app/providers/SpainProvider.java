package it.fuelhere.app.providers;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.net.HttpText;

public final class SpainProvider implements StationProvider {
    public static final String SOURCE = "https://www.miteco.gob.es/es/energia/servicios/consultas-de-carburantes.html";
    private static final String URL = "https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/"
            + "PreciosCarburantes/EstacionesTerrestres/";

    private record Station(long id, double lat, double lon, String brand, String address, String city,
                           EnumMap<FuelType, Double> prices) {}

    private volatile List<Station> snapshot = List.of();
    private volatile long nextAttempt;
    private volatile boolean refreshing;

    private final java.io.File directory;
    private final Object cacheLock = new Object();
    private final java.io.File saved;
    private boolean readCache;

    public SpainProvider(java.io.File directory) {
        this.directory = directory;
        saved = new java.io.File(directory, "fuel-spain.json");
    }

    private void preload() {
        synchronized (cacheLock) {
            if (readCache || !snapshot.isEmpty()) return;
            readCache = true;
            try {
                try (InputStream input = new java.io.FileInputStream(saved)) {
                    snapshot = read(input);
                }
            } catch (Exception ignored) {
                // No usable saved feed.
            }
        }
    }

    @Override public Bounds coverage() {
        return new Bounds(27.5, -18.5, 44, 5);
    }

    @Override public Source source() {
        return new Source("MITECO · España", "EUR");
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

    private static List<MapStation> parse(List<Station> snapshot, Bounds bounds, FuelType fuel, FuelMode mode) {
        List<MapStation> result = new ArrayList<>();
        for (Station station : snapshot) {
            if (!bounds.contains(station.lat(), station.lon())) continue;
            double price = mode == FuelMode.LOWEST ? station.prices().getOrDefault(fuel, Double.NaN) : Double.NaN;
            result.add(new MapStation(station.id(), station.lat(), station.lon(), station.brand(), "",
                    station.address(), station.city(), false, price, false, 0));
        }
        return result;
    }

    private synchronized List<Station> snapshot() throws Exception {
        long now = android.os.SystemClock.elapsedRealtime();
        if (nextAttempt == 0 || now >= nextAttempt) {
            refreshing = true;
            nextAttempt = now + TimeUnit.MINUTES.toMillis(2);
            try {
                java.io.File temporary = java.io.File.createTempFile("fuel-es-", ".part", directory);
                try {
                    try (var output = new java.io.FileOutputStream(temporary)) {
                        HttpText.download(URL, 45000, output, 24_000_000, percent -> {});
                    }
                    List<Station> fresh;
                    try (InputStream input = new java.io.FileInputStream(temporary)) {
                        fresh = read(input);
                    }
                    if (fresh.isEmpty()) throw new IOException("Empty Spanish station export");
                    synchronized (cacheLock) {
                        try {
                            java.nio.file.Files.move(temporary.toPath(), saved.toPath(),
                                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        } catch (IOException error) {
                            StationFeedCache.reportFailure(error);
                        }
                        snapshot = fresh;
                    }
                } finally {
                    temporary.delete();
                }
                nextAttempt = now + TimeUnit.MINUTES.toMillis(30);
            } catch (Exception error) {
                if (snapshot.isEmpty()) throw error;
            } finally {
                refreshing = false;
            }
        }
        return snapshot;
    }

    private static List<Station> read(InputStream input) throws IOException {
        List<Station> result = new ArrayList<>();
        try (JsonReader json = new JsonReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            json.beginObject();
            while (json.hasNext()) {
                if (!"ListaEESSPrecio".equals(json.nextName())) {
                    json.skipValue();
                    continue;
                }
                json.beginArray();
                while (json.hasNext()) {
                    Station station = readStation(json);
                    if (station != null) result.add(station);
                }
                json.endArray();
            }
            json.endObject();
        }
        return result;
    }

    private static Station readStation(JsonReader json) throws IOException {
        long id = 0;
        double lat = Double.NaN, lon = Double.NaN;
        String brand = "", address = "", city = "", sale = "";
        EnumMap<FuelType, Double> prices = new EnumMap<>(FuelType.class);
        json.beginObject();
        while (json.hasNext()) {
            String name = json.nextName();
            if (json.peek() == JsonToken.NULL) {
                json.nextNull();
                continue;
            }
            switch (name) {
                case "IDEESS" -> id = json.nextLong();
                case "Latitud" -> lat = decimal(json.nextString());
                case "Longitud (WGS84)" -> lon = decimal(json.nextString());
                case "Rótulo" -> brand = json.nextString();
                case "Dirección" -> address = json.nextString();
                case "Localidad" -> city = json.nextString();
                case "Tipo Venta" -> sale = json.nextString();
                default -> {
                    FuelType type = product(name);
                    if (type == null) json.skipValue();
                    else {
                        double value = decimal(json.nextString());
                        if (Double.isFinite(value) && value > 0) prices.merge(type, value, Math::min);
                    }
                }
            }
        }
        json.endObject();
        if (id <= 0 || id >= 1_000_000_000L || !Double.isFinite(lat) || !Double.isFinite(lon)
                || (lat == 0 && lon == 0) || !"P".equals(sale.trim())) return null;
        return new Station(-3_000_000_000L - id, lat, lon, brand, address, city, prices);
    }

    private static double decimal(String value) {
        try {
            return Double.parseDouble(value.trim().replace(",", "."));
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
    }

    private static FuelType product(String field) {
        return switch (field) {
            case "Precio Gasolina 95 E5", "Precio Gasolina 95 E10" -> FuelType.GASOLINE;
            case "Precio Gasolina 98 E5", "Precio Gasolina 98 E10" -> FuelType.PREMIUM_GASOLINE;
            case "Precio Gasoleo A" -> FuelType.DIESEL;
            case "Precio Gasoleo Premium" -> FuelType.PREMIUM_DIESEL;
            case "Precio Diésel Renovable" -> FuelType.HVO;
            case "Precio Gases licuados del petróleo" -> FuelType.LPG;
            case "Precio Gas Natural Comprimido" -> FuelType.CNG;
            case "Precio Gas Natural Licuado" -> FuelType.LNG;
            default -> null;
        };
    }
}
