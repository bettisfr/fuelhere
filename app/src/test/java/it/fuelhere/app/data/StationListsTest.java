package it.fuelhere.app.data;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class StationListsTest {
    // Bastia Umbra, with stations around it.
    private static final double LAT = 43.068;
    private static final double LON = 12.549;

    private static MapStation station(long id, double latitude, double longitude, double price) {
        return new MapStation(id, latitude, longitude, "Esso", "Name", "Via Roma 1", "Bastia", false, price, true, 0);
    }

    private static final List<MapStation> STATIONS = List.of(
            station(1, 43.110, 12.389, 1.799),  // Perugia, about 14 km
            station(2, 43.070, 12.552, 1.899),  // in town
            station(3, 43.075, 12.600, 1.859),  // about 4 km
            station(4, 43.066, 12.545, Double.NaN),
            station(5, 43.080, 12.560, 1.116)); // a typo for 1.916

    @Test public void measuresGreatCircleDistances() {
        // A degree of latitude is 111.19 km on the mean Earth radius.
        assertEquals(111.19, StationLists.km(42, 12, 43, 12), 0.01);
        assertEquals(0, StationLists.km(LAT, LON, LAT, LON), 1e-9);
    }

    @Test public void listsTheNearestWithinTheRadius() {
        List<StationLists.Ranked> nearest = StationLists.nearest(STATIONS, LAT, LON, 10, 3);
        assertEquals(List.of(2L, 4L, 5L), nearest.stream().map(r -> r.station().id()).toList());
        assertEquals(4, StationLists.nearest(STATIONS, LAT, LON, 10, 30).size());
    }

    @Test public void listsTheCheapestBelievablePrices() {
        List<StationLists.Ranked> cheapest = StationLists.cheapest(STATIONS, LAT, LON, 20, 30, price -> price > 1.5);
        assertEquals(List.of(1L, 3L, 2L), cheapest.stream().map(r -> r.station().id()).toList());
        assertEquals(List.of(3L, 2L), StationLists.cheapest(STATIONS, LAT, LON, 10, 30, price -> price > 1.5)
                .stream().map(r -> r.station().id()).toList());
    }
}
