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

    public static String fetch(long stationId) throws IOException {
        return HttpText.read(STATION + stationId, TIMEOUT_MS, "User-Agent", "FuelHere (Android)",
                "Accept", "application/json");
    }
}
