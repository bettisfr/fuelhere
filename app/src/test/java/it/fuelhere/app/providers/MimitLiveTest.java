package it.fuelhere.app.providers;

import org.json.JSONException;
import org.junit.Test;
import java.time.Instant;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import static org.junit.Assert.*;

public class MimitLiveTest {
    private static final long NOW = Instant.parse("2026-12-11T00:00:00Z").getEpochSecond();
    private static final String DATA = """
        {"id":3464,"fuels":[{},
        {"price":2.249,"name":"Benzina","isSelf":false,"serviceAreaId":3464,
         "insertDate":"2026-12-10T19:00:10Z","validityDate":"2026-12-10T21:00:00Z"},
        {"price":1.899,"name":"Benzina","isSelf":true,"serviceAreaId":3464,
         "insertDate":"2026-12-10T19:00:11Z","validityDate":"2026-12-10T21:00:00Z"}]}
        """;

    @Test public void filtersServiceAndProduct() throws Exception {
        assertEquals(1.899, MimitLive.select(DATA, 3464, FuelType.GASOLINE, FuelMode.LOWEST, NOW).price(), 0);
        assertEquals(2.249, MimitLive.select(DATA, 3464, FuelType.GASOLINE, FuelMode.ATTENDED, NOW).price(), 0);
        assertNull(MimitLive.select(DATA, 3464, FuelType.DIESEL, FuelMode.SELF, NOW));
    }

    @Test public void rejectsFuturePrices() throws Exception {
        assertNull(MimitLive.select(DATA, 3464, FuelType.GASOLINE, FuelMode.LOWEST, NOW - 14400));
    }

    @Test public void ignoresSupersededCheaperPrice() throws Exception {
        String data = DATA.replace("false", "true").replace("2.249", "1.555");
        assertEquals(1.899, MimitLive.select(data, 3464, FuelType.GASOLINE, FuelMode.SELF, NOW).price(), 0);
    }

    @Test(expected = JSONException.class) public void rejectsOtherStation() throws Exception {
        MimitLive.select(DATA, 42, FuelType.GASOLINE, FuelMode.SELF, NOW);
    }
}
