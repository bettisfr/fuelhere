package it.fuelhere.app.providers;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;
import java.util.zip.GZIPInputStream;
import org.json.*;

import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.net.HttpText;

/** Copies of daily MIMIT exports for dates missing from the quarterly archive. */
public final class DailyPrices {
    public static final String SOURCE = "https://github.com/LucaDDDD/benzina-data";
    private static final String INDEX = "https://api.github.com/repos/LucaDDDD/benzina-data/git/trees/main?recursive=1";
    private static final Pattern FILE = Pattern.compile("data/[0-9]{4}/[0-9]{2}/prezzo_alle_8-([0-9]{8})[.]csv[.]gz");
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final TreeSet<LocalDate> available = new TreeSet<>();
    private static long checked;

    private DailyPrices() {}

    public static synchronized List<LocalDate> dates(LocalDate first, LocalDate today) throws Exception {
        long now = System.currentTimeMillis();
        if (now - checked >= 3600000) {
            JSONArray files = new JSONObject(HttpText.read(INDEX, 15000, "User-Agent", "FuelHere")).getJSONArray("tree");
            for (int i = 0; i < files.length(); i++) {
                Matcher match = FILE.matcher(files.getJSONObject(i).getString("path"));
                if (match.matches()) available.add(LocalDate.parse(match.group(1), DATE));
            }
            checked = now;
        }
        return new ArrayList<>(available.subSet(first, true, today, true).descendingSet());
    }

    public static synchronized List<FuelPrice> load(File cache, LocalDate date, long id, java.util.function.IntConsumer progress) throws Exception {
        String day = DATE.format(date);
        String name = "prezzo_alle_8-" + day + ".csv.gz";
        File file = new File(cache, name);
        if (!file.isFile()) {
            String url = "https://raw.githubusercontent.com/LucaDDDD/benzina-data/main/data/"
                    + day.substring(0,4) + "/" + day.substring(4,6) + "/" + name;
            File temp = File.createTempFile("daily", ".part", cache);
            try {
                try (OutputStream out = new FileOutputStream(temp)) {
                    HttpText.download(url, 20000, out, 4_000_000, progress);
                }
                Files.move(temp.toPath(), file.toPath());
            } finally {
                temp.delete();
            }
        }
        progress.accept(-2);
        try (InputStream input = new FileInputStream(file)) {
            return read(input, date, id);
        } catch (IOException error) {
            file.delete();
            throw error;
        }
    }

    static List<FuelPrice> read(InputStream input, LocalDate date, long id) throws IOException {
        byte[] data = new byte[8000000];
        int size = 0;
        try (InputStream gzip = new GZIPInputStream(input, 65536)) {
            for (int n; (n = gzip.read(data, size, data.length-size)) != -1;) {
                size += n;
                if (size == data.length) throw new IOException("Oversized daily CSV");
            }
        }
        String header = new String(data, 0, Math.min(256, size), StandardCharsets.UTF_8).replace("\r", "");
        if (!header.startsWith("Estrazione del " + date + "\nidImpianto|descCarburante|prezzo|isSelf|dtComu\n"))
            throw new IOException("Unexpected date or columns");
        return MimitArchive.offers(data, size, (id + "|").getBytes(StandardCharsets.US_ASCII));
    }
}
