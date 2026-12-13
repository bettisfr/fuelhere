package it.fuelhere.app.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class PlaceSearchTest {
    @Test public void readsNamesWithProvinceAndRegion() throws Exception {
        String json = "{\"results\":[{\"id\":3182297,\"name\":\"Bastia Umbra\",\"latitude\":43.06,\"longitude\":12.55,"
                + "\"admin1\":\"Umbria\",\"admin2\":\"Perugia\",\"country_code\":\"IT\"},"
                + "{\"name\":\"Roma\",\"latitude\":41.89,\"longitude\":12.48,\"admin1\":\"Lazio\",\"admin2\":\"Roma\"},"
                + "{\"name\":\"Aosta\",\"latitude\":45.73,\"longitude\":7.31,\"admin1\":\"Valle d'Aosta\"},"
                + "{\"name\":\"Nowhere\"}]}";
        List<PlaceSearch.Place> places = PlaceSearch.parse(json);
        assertEquals(3, places.size());
        assertEquals("Bastia Umbra", places.get(0).name());
        assertEquals("Perugia, Umbria", places.get(0).detail());
        assertEquals(43.06, places.get(0).latitude(), 1e-9);
        assertEquals("Lazio", places.get(1).detail());
        assertEquals("Valle d'Aosta", places.get(2).detail());
    }

    @Test public void noResultsIsAnEmptyList() throws Exception {
        assertTrue(PlaceSearch.parse("{\"generationtime_ms\":0.5}").isEmpty());
    }
}
