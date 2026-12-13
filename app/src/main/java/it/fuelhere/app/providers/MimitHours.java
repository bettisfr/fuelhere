package it.fuelhere.app.providers;

import java.io.IOException;

import it.fuelhere.app.net.HttpText;

/** One station's record on the MIMIT portal: opening hours, services and contacts, which the daily files lack. */
public final class MimitHours {
    private static final String STATION = "https://carburanti.mise.gov.it/ospzApi/registry/servicearea/";
    private static final int TIMEOUT_MS = 15_000;
    /** Operators rarely change their hours; a record is used for three days before it is asked for again. */
    public static final long FRESH_SECONDS = 3 * 24 * 3600;

    private MimitHours() {}

    /** The station's hours from the phone when fresh, otherwise from the portal, which are then stored. */
    public static it.fuelhere.app.data.OpeningHours load(it.fuelhere.app.data.StationDatabase db, long stationId)
            throws IOException, org.json.JSONException {
        long now = System.currentTimeMillis() / 1000;
        it.fuelhere.app.data.StationDatabase.StoredHours stored = db.hours(java.util.List.of(stationId)).get(stationId);
        if (stored != null && now - stored.fetched() <= FRESH_SECONDS) {
            try {
                return it.fuelhere.app.data.OpeningHours.parse(stored.body());
            } catch (org.json.JSONException broken) {
                // Fetch it again below.
            }
        }
        String body = fetch(stationId);
        it.fuelhere.app.data.OpeningHours hours = it.fuelhere.app.data.OpeningHours.parse(body);
        db.putHours(stationId, now, body);
        return hours;
    }

    public static String fetch(long stationId) throws IOException {
        return HttpText.read(STATION + stationId, TIMEOUT_MS, "User-Agent", "FuelHere (Android)",
                "Accept", "application/json");
    }
}
