package it.fuelhere.app.providers;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.GZIPInputStream;

import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.net.HttpText;

/** Read quarterly TAR members in memory, never extract paths from the archive. */
public final class MimitArchive {
    private MimitArchive() {}

    /** Completed quarters intersecting the inclusive interval, most recent first. */
    public static List<LocalDate> quarters(LocalDate today, int days) {
        LocalDate first = today.minusDays(days - 1L);
        LocalDate end = today.withDayOfMonth(1).minusMonths((today.getMonthValue() - 1) % 3);
        List<LocalDate> starts = new ArrayList<>();
        while (end.isAfter(first)) {
            end = end.minusMonths(3);
            starts.add(end);
        }
        return starts;
    }

    private static File archiveFile(File cache, LocalDate start) {
        return new File(cache, start.getYear() + "_" + ((start.getMonthValue() - 1) / 3 + 1) + "_tr.tar.gz");
    }

    public static boolean cached(File cache, LocalDate start) {
        return archiveFile(cache, start).isFile();
    }

    public static synchronized Map<Long,List<FuelPrice>> load(File cache, LocalDate start, long id) throws Exception {
        int year = start.getYear();
        File file = archiveFile(cache, start);
        String name = file.getName();
        if (!file.exists()) {
            String url = "https://opendatacarburanti.mise.gov.it/categorized/prezzo_alle_8/" + year + "/" + name;
            File temp = File.createTempFile("quarter", ".part", cache);
            try {
                HttpText.stream(url, 45000, input -> {
                    try (OutputStream out = new FileOutputStream(temp)) {
                        byte[] block = new byte[65536];
                        long total = 0;
                        for (int n; (n = input.read(block)) >= 0;) {
                            if ((total += n) > 100_000_000) throw new IOException("Oversized archive");
                            out.write(block, 0, n);
                        }
                    }
                    return null;
                });
                Files.move(temp.toPath(), file.toPath());
            } finally {
                temp.delete();
            }
        }
        try (InputStream input = new FileInputStream(file)) {
            return read(input, start, id);
        } catch (IOException | RuntimeException error) {
            file.delete();
            throw error;
        }
    }

    static Map<Long,List<FuelPrice>> read(InputStream input, LocalDate start, long id) throws IOException {
        Map<Long,List<FuelPrice>> days = new TreeMap<>();
        byte[] prefix = (id + "|").getBytes(StandardCharsets.US_ASCII);
        byte[] header = new byte[512], data = new byte[0];
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(input, 65536))) {
            for (int member = 0; ; member++) {
                in.readFully(header);
                if (header[0] == 0) break;
                int size = Integer.parseInt(new String(header, 124, 12, StandardCharsets.US_ASCII).trim(), 8);
                if (member > 110 || size < 0 || size > 8_000_000) throw new IOException("Invalid TAR entry");
                int padded = (size + 511) & ~511;
                if (data.length < padded) data = new byte[padded];
                in.readFully(data, 0, padded);
                String path = new String(header, 0, 100, StandardCharsets.US_ASCII).trim();
                if (!path.endsWith(".csv")) continue;
                LocalDate date = LocalDate.parse(path.substring(path.length()-12, path.length()-4),
                        DateTimeFormatter.BASIC_ISO_DATE);
                if (date.isBefore(start) || !date.isBefore(start.plusMonths(3))) continue;
                Map<String,FuelPrice> products = new HashMap<>();
                for (int i = 0; i < size;) {
                    int line = i;
                    while (i < size && data[i] != '\n') i++;
                    int len = i++ - line;
                    if (len <= prefix.length || len > 1024) continue;
                    int j = 0;
                    while (j < prefix.length && data[line+j] == prefix[j]) j++;
                    if (j != prefix.length) continue;
                    FuelPrice price = MimitCsv.parsePrice(new String(data, line, len, StandardCharsets.UTF_8));
                    if (price != null && Double.isFinite(price.price())) {
                        products.merge(price.label() + ":" + price.self(), price,
                                (a,b) -> a.reportedAt() > b.reportedAt() ? a : b);
                    }
                }
                Map<String,FuelPrice> offers = new HashMap<>();
                for (FuelPrice p : products.values()) offers.merge(p.type().name() + p.self(), p,
                        (a,b) -> a.price() < b.price() ? a : b);
                days.put(date.toEpochDay(), new ArrayList<>(offers.values()));
            }
            while (in.read(header) != -1) { /* verify gzip checksum */ }
        }
        if (days.isEmpty()) throw new IOException("No daily files");
        return days;
    }
}
