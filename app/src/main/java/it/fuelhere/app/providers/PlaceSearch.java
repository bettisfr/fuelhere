package it.fuelhere.app.providers;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import it.fuelhere.app.net.HttpText;

/** Finds places by name with the Open-Meteo geocoding service (GeoNames data), in supported countries. */
public final class PlaceSearch {
    public static final String SOURCE = "https://open-meteo.com/en/docs/geocoding-api";
    private static final String SEARCH = "https://geocoding-api.open-meteo.com/v1/search?count=40";
    private static final int TIMEOUT_MS = 15_000;

    /** {@code detail} is the province and region, or empty. */
    public record Place(String name, String detail, double latitude, double longitude) {}

    private PlaceSearch() {}

    public static List<Place> search(String query, String language) throws IOException, JSONException {
        String url = SEARCH + "&language=" + URLEncoder.encode(language, StandardCharsets.UTF_8.name())
                + "&name=" + URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        List<Place> places = parse(HttpText.read(url, TIMEOUT_MS, "User-Agent", "FuelHere (Android)"));
        if (places.isEmpty()) places = parse(HttpText.read(url + "&countryCode=IT", TIMEOUT_MS,
                "User-Agent", "FuelHere (Android)"));
        return places;
    }

    static List<Place> parse(String json) throws JSONException {
        List<Place> places = new ArrayList<>();
        JSONArray results = new JSONObject(json).optJSONArray("results");
        if (results == null) return places;
        for (int i = 0; i < results.length(); i++) {
            JSONObject item = results.getJSONObject(i);
            if (!item.has("latitude") || !item.has("longitude")) continue;
            String name = item.optString("name", "").trim();
            if (name.isEmpty()) continue;
            String province = item.optString("admin2", "").trim();
            String region = item.optString("admin1", "").trim();
            String detail = province.isEmpty() || province.equals(name) ? region
                    : region.isEmpty() || region.equals(province) ? province : province + ", " + region;
            String code = item.optString("country_code");
            if (!code.isEmpty() && !List.of("IT", "FR", "DK", "RO", "ES", "PT", "GB", "SI").contains(code)
                    && !PumperlyProvider.supports(code)) continue;
            if (!code.isEmpty() && !"IT".equals(code)) {
                String country = item.optString("country", item.optString("country_code"));
                detail = detail.isEmpty() ? country : detail + ", " + country;
            }
            places.add(new Place(name, detail, item.getDouble("latitude"), item.getDouble("longitude")));
        }
        return places;
    }
}
