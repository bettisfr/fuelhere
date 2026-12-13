package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.List;
import java.util.Set;
import org.junit.Test;

import it.fuelhere.app.data.MapStation;

public class MapFilterTest {
    private static final long NOW = 1_800_000_000L;

    private static MapStation station(long id, String brand, boolean highway, double price, long daysAgo) {
        return new MapStation(id, 43, 12, brand, "Name", "Via Roma 1", "Perugia", highway, price, true,
                NOW - daysAgo * 24 * 3600);
    }

    private static List<Long> ids(List<MapStation> stations) {
        return stations.stream().map(MapStation::id).toList();
    }

    private static final List<MapStation> STATIONS = List.of(
            station(1, "Agip Eni", false, 1.80, 1), station(2, "Esso", true, 1.95, 1),
            station(3, "Keropetrol", false, 1.85, 30), station(4, "Pompe Bianche", false, Double.NaN, 0));

    @Test public void noFilterKeepsTheSameList() {
        assertSame(STATIONS, MapFilter.NONE.keep(STATIONS, Set.of(), NOW));
        assertEquals(0, MapFilter.NONE.active());
    }

    @Test public void filtersRoadsBrandsAndOldPrices() {
        Set<String> listed = Set.of("Agip Eni", "Esso", "Pompe Bianche");
        assertEquals(List.of(1L, 3L, 4L), ids(new MapFilter(MapFilter.Roads.NO_HIGHWAYS, false, false, Set.of(), false)
                .keep(STATIONS, listed, NOW)));
        assertEquals(List.of(2L), ids(new MapFilter(MapFilter.Roads.HIGHWAYS_ONLY, false, false, Set.of(), false)
                .keep(STATIONS, listed, NOW)));
        // Keropetrol is not listed one by one, so it counts among the other brands.
        assertEquals(List.of(1L, 3L), ids(new MapFilter(MapFilter.Roads.ALL, false, false,
                Set.of("Agip Eni", MapFilter.OTHER_BRANDS), false).keep(STATIONS, listed, NOW)));
        // A month-old price goes; a station without a price stays.
        assertEquals(List.of(1L, 2L, 4L), ids(new MapFilter(MapFilter.Roads.ALL, false, true, Set.of(), false)
                .keep(STATIONS, listed, NOW)));
    }

    @Test public void keepsPricesBelowTheMeanOfBelievableOnes() {
        // Mean of 1.80, 1.95 and 1.85 is 1.8667; 8.888 is not believable and is left out.
        List<MapStation> stations = List.of(STATIONS.get(0), STATIONS.get(1), STATIONS.get(2), STATIONS.get(3),
                station(5, "Q8", false, 8.888, 1));
        assertEquals(List.of(1L, 3L), ids(MapFilter.belowAverage(stations, price -> price < 3)));
        assertEquals(List.of(), MapFilter.belowAverage(List.of(STATIONS.get(3)), price -> true));
    }

    @Test public void survivesAPreferencesRoundTrip() {
        MapFilter filter = new MapFilter(MapFilter.Roads.NO_HIGHWAYS, true, false, Set.of("Esso", MapFilter.OTHER_BRANDS), true);
        MapFilter back = MapFilter.decode(filter.encode());
        assertEquals(filter, back);
        assertEquals(4, back.active());
        assertEquals(MapFilter.NONE, MapFilter.decode(null));
        assertEquals(MapFilter.NONE, MapFilter.decode("garbage"));
        assertEquals(MapFilter.NONE, MapFilter.decode(MapFilter.NONE.encode()));
    }
}
