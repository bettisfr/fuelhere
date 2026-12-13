package it.fuelhere.app.providers;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyPricesTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 10);

    private InputStream export() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(bytes)) {
            gzip.write(("Estrazione del 2026-12-10\nidImpianto|descCarburante|prezzo|isSelf|dtComu\n"
                    + "34640|Benzina|1.000|1|09/12/2026 20:00:05\n"
                    + "3464|Benzina|2.269|0|09/12/2026 20:00:05\n"
                    + "3464|Benzina|1.899|1|09/12/2026 20:00:05\n").getBytes(StandardCharsets.UTF_8));
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    @Test public void extractsOnlyRequestedStation() throws IOException {
        var prices = DailyPrices.read(export(), DATE, 3464);
        assertEquals(2, prices.size());
        for (var price : prices) assertEquals(price.self() ? 1.899 : 2.269, price.price(), 0);
        assertTrue(DailyPrices.read(export(), DATE, 346).isEmpty());
    }

    @Test(expected = IOException.class) public void rejectsWrongExtractionDate() throws IOException {
        DailyPrices.read(export(), DATE.plusDays(1), 3464);
    }
}
