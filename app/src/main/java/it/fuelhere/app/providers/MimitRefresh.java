package it.fuelhere.app.providers;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;

import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.net.HttpText;
import it.fuelhere.app.net.HttpText.Validators;

/**
 * Keeps the phone's copy of the MIMIT files current. MIMIT publishes them once a day; the phone asks at most
 * every few hours whether they changed, and downloads and imports only a file that did.
 * Blocking: call from {@link it.fuelhere.app.net.Background#IO}.
 */
public final class MimitRefresh {
    private static final long CHECK_INTERVAL_MS = TimeUnit.HOURS.toMillis(3);
    private static final int TIMEOUT_MS = 30_000;
    private static final String USER_AGENT = "FuelHere (Android)";

    private MimitRefresh() {}

    /** Whether the files should be checked: never checked, or not for a few hours, or nothing stored. */
    public static boolean due(StationDatabase db) {
        long now = System.currentTimeMillis();
        String checked = db.meta("checked_at");
        boolean recent = checked != null && now - Long.parseLong(checked) < CHECK_INTERVAL_MS
                && now >= Long.parseLong(checked);
        if (!recent) return true;
        StationDatabase.Summary summary = db.summary();
        return summary.stations() == 0 || summary.prices() == 0;
    }

    /** Downloads changed files unless the last check was recent and {@code force} is false. */
    public static StationDatabase.Summary refresh(StationDatabase db, boolean force) throws Exception {
        long now = System.currentTimeMillis();
        if (force || due(db)) {
            long started = System.nanoTime();
            boolean stations = download(db, "stations", MimitCsv.STATIONS, (reader, extraction) ->
                    db.replaceStations(sink -> extraction[0] = MimitCsv.readStations(reader, sink::station)));
            boolean prices = download(db, "prices", MimitCsv.PRICES, (reader, extraction) ->
                    db.replacePrices(sink -> extraction[0] = MimitCsv.readPrices(reader, sink::price),
                            () -> extraction[0].toString()));
            db.setMeta("checked_at", Long.toString(now));
            if (stations || prices) {
                android.util.Log.i("FuelHere", "MIMIT import took "
                        + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) + " ms");
            }
        }
        return db.summary();
    }

    private interface FileImport {
        void run(BufferedReader reader, LocalDate[] extraction) throws Exception;
    }

    /** Returns whether the file had changed and was imported. */
    private static boolean download(StationDatabase db, String key, String url, FileImport file) throws Exception {
        // Without data in the table, ask for the whole file even if the server still has the same version.
        StationDatabase.Summary summary = db.summary();
        boolean empty = key.equals("stations")
                ? summary.stations() == 0 || summary.stationsExtraction() == null
                : summary.prices() == 0 || summary.pricesExtraction() == null;
        Validators known = empty ? Validators.NONE : new Validators(db.meta(key + "_etag"), db.meta(key + "_modified"));
        Validators fresh = HttpText.streamIfChanged(url, TIMEOUT_MS, known, (body, validators) -> {
            LocalDate[] extraction = new LocalDate[1];
            BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8), 1 << 16);
            file.run(reader, extraction);
            db.setMeta(key + "_extraction", extraction[0].toString());
            return validators;
        }, "User-Agent", USER_AGENT);
        if (fresh == null) return false;
        db.setMeta(key + "_etag", fresh.etag());
        db.setMeta(key + "_modified", fresh.lastModified());
        return true;
    }
}
