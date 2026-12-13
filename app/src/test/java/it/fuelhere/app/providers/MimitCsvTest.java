package it.fuelhere.app.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.Station;

public class MimitCsvTest {
    private static BufferedReader fixture(String name) {
        return new BufferedReader(new InputStreamReader(MimitCsvTest.class.getResourceAsStream(name), StandardCharsets.UTF_8));
    }

    private static List<Station> stations() throws Exception {
        List<Station> stations = new ArrayList<>();
        try (BufferedReader csv = fixture("/mimit-stations.csv")) {
            assertEquals(LocalDate.of(2026, 12, 12), MimitCsv.readStations(csv, stations::add));
        }
        return stations;
    }

    private static Station station(List<Station> stations, long id) {
        return stations.stream().filter(station -> station.id() == id).findFirst().orElse(null);
    }

    @Test public void skipsStationsWithoutUsableCoordinates() throws Exception {
        List<Station> stations = stations();
        assertEquals(7, stations.size());
        assertNull(station(stations, 60502)); // Empty coordinates.
        assertNull(station(stations, 90002)); // 0, 0.
    }

    @Test public void keepsPipesInsideStationNames() throws Exception {
        Station stoil = station(stations(), 40820);
        assertEquals("STOIL SIMPLE | gestori.prezzibenzina.it", stoil.name());
        assertEquals("STR. PROV.LE 82 SPINETTA SALE 15122", stoil.address());
        assertEquals("ALESSANDRIA", stoil.municipality());
        assertEquals(44.91646597782148, stoil.latitude(), 1e-12);
        assertEquals(8.701209425926208, stoil.longitude(), 1e-12);
    }

    @Test public void cleansTabsAndSpaces() throws Exception {
        Station montallegro = station(stations(), 63381);
        assertEquals("19834 MONTALLEGRO", montallegro.name());
        assertEquals("SS.115 KM.158+302 S.N.", montallegro.address());
    }

    @Test public void readsHighwayStationsAndBrands() throws Exception {
        List<Station> stations = stations();
        Station scrivia = station(stations, 50432);
        assertTrue(scrivia.highway());
        assertEquals("Api-Ip", scrivia.brand());
        assertFalse(station(stations, 59183).highway());
    }

    @Test public void swapsInvertedCoordinatesAndAcceptsDecimalCommas() throws Exception {
        Station swapped = station(stations(), 90001);
        assertEquals(43.112, swapped.latitude(), 1e-9);
        assertEquals(12.389, swapped.longitude(), 1e-9);
        assertEquals("PG", swapped.province());
    }

    @Test public void readsPricesAndSkipsInvalidRows() throws Exception {
        List<FuelPrice> prices = new ArrayList<>();
        try (BufferedReader csv = fixture("/mimit-prices.csv")) {
            assertEquals(LocalDate.of(2026, 12, 12), MimitCsv.readPrices(csv, prices::add));
        }
        // The 0.000 price and the unreadable date are dropped.
        assertEquals(7, prices.size());
        FuelPrice selfGasoline = prices.get(1);
        assertEquals(3464, selfGasoline.stationId());
        assertEquals(FuelType.GASOLINE, selfGasoline.type());
        assertTrue(selfGasoline.self());
        assertEquals(1.899, selfGasoline.price(), 1e-9);
        // 20:00:11 in Italy in December is 19:00:11 UTC.
        assertEquals(Instant.parse("2026-12-10T19:00:11Z").getEpochSecond(), selfGasoline.reportedAt());
        assertFalse(prices.get(0).self());
        FuelPrice hvo = prices.get(6);
        assertEquals(FuelType.HVO, hvo.type());
        assertEquals(2.319, hvo.price(), 1e-9);
        // Summer time: 08:15 in June is 06:15 UTC.
        assertEquals(Instant.parse("2025-06-01T06:15:00Z").getEpochSecond(), hvo.reportedAt());
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsFilesThatAreNotMimitExports() throws Exception {
        MimitCsv.readPrices(new BufferedReader(new java.io.StringReader("<html>Error</html>\n")), price -> {});
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsReorderedColumns() throws Exception {
        String data = "Estrazione del 2026-12-12\nidImpianto|descCarburante|isSelf|prezzo|dtComu\n";
        MimitCsv.readPrices(new BufferedReader(new java.io.StringReader(data)), price -> {});
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsMissingHeader() throws Exception {
        String data = "Estrazione del 2026-12-12\n";
        MimitCsv.readStations(new BufferedReader(new java.io.StringReader(data)), station -> {});
    }
}
