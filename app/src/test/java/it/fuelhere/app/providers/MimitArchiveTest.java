package it.fuelhere.app.providers;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class MimitArchiveTest {
    private static final LocalDate START = LocalDate.of(2026, 7, 1);

    private byte[] fixture() throws IOException {
        byte[] csv = ("Estrazione del 2026-09-24\nidImpianto|descCarburante|prezzo|isSelf|dtComu\n"
                + "34640|Benzina|1.000|1|23/09/2026 20:00:22\n"
                + "3464|Benzina|1.900|1|22/09/2026 20:00:22\n"
                + "3464|Benzina|2.299|1|23/09/2026 20:00:22\n"
                + "3464|Benzina|2.659|0|23/09/2026 20:00:22").getBytes(StandardCharsets.UTF_8);
        var bytes = new ByteArrayOutputStream();
        try (var out = new GZIPOutputStream(bytes)) {
            byte[] header = new byte[512];
            byte[] name = "./2026_3_tr/prezzo_alle_8-20260924.csv".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name, 0, header, 0, name.length);
            byte[] size = Integer.toOctalString(csv.length).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(size, 0, header, 124, size.length);
            out.write(header);
            out.write(csv);
            out.write(new byte[1536 - csv.length]);
        }
        return bytes.toByteArray();
    }

    @Test public void isolatesStationAndKeepsLatestPerService() throws Exception {
        var days = MimitArchive.read(new ByteArrayInputStream(fixture()), START, 3464);
        var prices = days.get(LocalDate.of(2026, 9, 24).toEpochDay());
        assertEquals(2, prices.size());
        for (var price : prices) assertEquals(price.self() ? 2.299 : 2.659, price.price(), 0);
    }

    @Test(expected = IOException.class) public void rejectsTruncatedArchive() throws Exception {
        byte[] data = fixture();
        MimitArchive.read(new ByteArrayInputStream(data, 0, data.length - 4), START, 3464);
    }
}
