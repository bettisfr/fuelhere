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

    @Test public void showsUpToSinglesOneByOneEvenWhenTheyOverlap() {
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < MapClusters.SINGLES; i++) stations.add(station(i, 43 + i * 1e-5, 12.5, 1.9));
        MapClusters.Result result = MapClusters.build(stations, 6, price -> true);
        assertEquals(MapClusters.SINGLES, result.singles().size());
        assertTrue(result.clusters().isEmpty());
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
        for (int i = 0; i < 500; i++) stations.add(station(i, 45.0, 9.0 + i * 1e-6, i == 0 ? 1.116 : 1.9));
        MapClusters.Result result = MapClusters.build(stations, 10, price -> price > 1.5);
        assertEquals(1.9, result.clusters().get(0).lowest(), 1e-9);
    }

    @Test public void aGroupWithoutPricesHasNoLowest() {
        List<MapStation> stations = new ArrayList<>();
        for (int i = 0; i < 500; i++) stations.add(station(i, 45.0, 9.0 + i * 1e-6, Double.NaN));
        MapClusters.Result result = MapClusters.build(stations, 10, price -> true);
        assertEquals(1, result.clusters().size());
        assertTrue(Double.isNaN(result.clusters().get(0).lowest()));
    }
}
