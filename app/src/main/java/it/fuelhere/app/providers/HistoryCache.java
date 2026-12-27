package it.fuelhere.app.providers;

import java.io.File;
import java.util.regex.Pattern;

/**
 * The downloaded price history files. Prices already read from them are in the database, so deleting
 * the files loses nothing; other stations and periods download them again.
 */
public final class HistoryCache {
    private static final Pattern FILE = Pattern.compile("[0-9]{4}_[1-4]_tr[.]tar[.]gz|prezzo_alle_8-[0-9]{8}[.]csv[.]gz");
    private static final Pattern PARTIAL = Pattern.compile("(quarter|daily)-?[0-9]+[.]part");
    /** A partial file untouched for this long was left by a download that was killed. */
    private static final long ABANDONED = 3600_000;

    private HistoryCache() {}

    public static long size(File cache) {
        long bytes = 0;
        for (File file : files(cache)) bytes += file.length();
        return bytes;
    }

    /** Deletes the files, leaving a download in progress alone; false if any could not be deleted. */
    public static boolean clear(File cache) {
        boolean cleared = true;
        for (File file : files(cache)) cleared &= file.delete() || !file.exists();
        return cleared;
    }

    private static File[] files(File cache) {
        long now = System.currentTimeMillis();
        File[] files = cache.listFiles(file -> file.isFile() && (FILE.matcher(file.getName()).matches()
                || PARTIAL.matcher(file.getName()).matches() && now - file.lastModified() > ABANDONED));
        return files == null ? new File[0] : files;
    }
}
