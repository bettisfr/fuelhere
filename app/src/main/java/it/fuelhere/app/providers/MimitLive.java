package it.fuelhere.app.providers;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.StationDatabase;

/** On-demand comparison with the portal. The daily dataset stays intact. */
public final class MimitLive {
    private MimitLive() {}

    public static FuelPrice load(StationDatabase db, long id, FuelType type, FuelMode mode)
            throws IOException, JSONException {
        long now = Instant.now().getEpochSecond();
        StationDatabase.StoredHours cached = db.hours(Collections.singleton(id)).get(id);
        if (cached != null && cached.fetched() <= now && now - cached.fetched() < 300) {
            try {
                return select(cached.body(), id, type, mode, now);
            } catch (JSONException ignored) {
                // Older cached records may lack the fuel array.
            }
        }
        String body = MimitHours.fetch(id);
        FuelPrice result = select(body, id, type, mode, now);
        db.putHours(id, now, body);
        return result;
    }

    public static FuelPrice cachedOffer(String body, long id, FuelType type, FuelMode mode, long now) {
        try {
            return select(body, id, type, mode, now);
        } catch (JSONException ignored) {
            return null;
        }
    }

    static FuelPrice select(String body, long id, FuelType type, FuelMode mode, long now) throws JSONException {
        JSONObject station = new JSONObject(body);
        if (station.getLong("id") != id) throw new JSONException("Wrong station");
        JSONArray fuels = station.getJSONArray("fuels");
        Map<String, FuelPrice> latest = new LinkedHashMap<>();
        for (int i = 0; i < fuels.length(); i++) {
            try {
                JSONObject row = fuels.getJSONObject(i);
                String label = row.getString("name").trim();
                boolean self = row.getBoolean("isSelf");
                double price = row.getDouble("price");
                if (row.getLong("serviceAreaId") != id || FuelType.classify(label) != type
                        || !Double.isFinite(price) || price <= 0
                        || (mode == FuelMode.SELF && !self) || (mode == FuelMode.ATTENDED && self)) continue;
                long reported = Instant.parse(row.getString("insertDate")).getEpochSecond();
                if (reported > now || Instant.parse(row.getString("validityDate")).getEpochSecond() > now) continue;
                String key = label + ":" + self;
                FuelPrice old = latest.get(key);
                if (old == null || reported > old.reportedAt()) {
                    latest.put(key, new FuelPrice(id, label, type, self, price, reported));
                }
            } catch (JSONException | DateTimeParseException ignored) {
                // One malformed product should not hide the rest.
            }
        }
        return latest.values().stream().min(java.util.Comparator.comparingDouble(FuelPrice::price)).orElse(null);
    }
}
