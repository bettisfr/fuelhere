package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import it.fuelhere.app.data.MapStation;

public class MapClustersTest {
    private static MapStation station(long id, double latitude, double longitude, double price) {
        return new MapStation(id, latitude, longitude, "Brand", "Name", "Via Roma 1", "Perugia", false, price, true, 0);
    }

    @Test public void showsEveryStationCloseUp() {
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < 300; i++) stations.add(station(i, 43 + i * 1e-5, 12.5, 1.9));
        MapClusters.Result result = MapClusters.build(stations, MapClusters.ALL_SINGLES_ZOOM, price -> true);
        assertEquals(300, result.singles().size());
        assertTrue(result.clusters().isEmpty());
    }

    @Test public void fewStationsApartKeepTheirLabels() {
        // About 1 km apart: at zoom 13 that is some 80 pixels.
        List<MapStation> stations = List.of(station(1, 43.07, 12.55, 1.9), station(2, 43.07, 12.562, 1.8),
                station(3, 43.08, 12.55, 1.85));
        MapClusters.Result result = MapClusters.build(stations, 13, price -> true);
        assertEquals(3, result.singles().size());
        assertTrue(result.clusters().isEmpty());
    }

    @Test public void overlappingLabelsAreGroupedWithTheirLowestPrice() {
        // Two stations 100 m apart overlap at zoom 13; the third, 3 km away, stays alone.
        List<MapStation> stations = List.of(station(1, 43.070, 12.550, 1.9), station(2, 43.0705, 12.551, 1.85),
                station(3, 43.07, 12.59, 1.95));
        MapClusters.Result result = MapClusters.build(stations, 13, price -> true);
        assertEquals(List.of(3L), result.singles().stream().map(MapStation::id).toList());
        assertEquals(1, result.clusters().size());
        assertEquals(2, result.clusters().get(0).count());
        assertEquals(1.85, result.clusters().get(0).lowest(), 1e-9);
        // With grouping off they stay apart; the strong level also takes in stations about 700 m (some 50 pixels) apart.
        assertEquals(3, MapClusters.buildWithStationFilter(stations, 13, s -> true, MapClusters.Grouping.OFF)
                .singles().size());
        List<MapStation> near = List.of(station(1, 43.07, 12.55, 1.9), station(2, 43.07, 12.5585, 1.8));
        assertEquals(2, MapClusters.buildWithStationFilter(near, 13, s -> true, MapClusters.Grouping.NORMAL)
                .singles().size());
        assertEquals(1, MapClusters.buildWithStationFilter(near, 13, s -> true, MapClusters.Grouping.STRONG)
                .clusters().size());
        // Close up they separate.
        assertEquals(2, MapClusters.build(stations.subList(0, 2), 17, price -> true).singles().size());
    }

    @Test public void groupsNearbyStationsAndKeepsIsolatedOnesAlone() {
        List<MapStation> stations = new ArrayList<>();
        // Many stations around Perugia, priced from 1.800 up, and one far away in Sicily.
        for (int i = 0; i < 400; i++) stations.add(station(i, 43.11 + (i % 20) * 1e-3, 12.39 + (i / 20) * 1e-3, 1.8 + i * 1e-3));
        stations.add(station(999, 37.5, 15.1, Double.NaN));
        MapClusters.Result result = MapClusters.build(stations, 8, price -> true);
        assertEquals(1, result.singles().size());
        assertEquals(999, result.singles().get(0).id());
        int grouped = result.clusters().stream().mapToInt(MapClusters.Cluster::count).sum();
        assertEquals(400, grouped);
        double lowest = result.clusters().stream().mapToDouble(MapClusters.Cluster::lowest).min().orElse(0);
        assertEquals(1.8, lowest, 1e-9);
    }

    @Test public void doubtfulPricesSetNoGroupMinimum() {
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < 300; i++) stations.add(station(i, 45.0, 9.0 + i * 1e-6, i == 0 ? 1.116 : 1.9));
        MapClusters.Result result = MapClusters.build(stations, 10, price -> price > 1.5);
        assertEquals(1.9, result.clusters().get(0).lowest(), 1e-9);
    }

    @Test public void aGroupWithoutPricesHasNoLowest() {
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < 300; i++) stations.add(station(i, 45.0, 9.0 + i * 1e-6, Double.NaN));
        MapClusters.Result result = MapClusters.build(stations, 10, price -> true);
        assertEquals(1, result.clusters().size());
        assertTrue(Double.isNaN(result.clusters().get(0).lowest()));
    }
}
