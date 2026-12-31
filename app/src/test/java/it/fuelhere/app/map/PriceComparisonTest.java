package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.providers.StationProvider;

public class PriceComparisonTest {
    private static final long NOW = 2_000_000;

    @Test public void oldUndatedAndIndicativePricesCannotChangeAverageOrClusterMinimum() {
        var old = station(1, 1.80, NOW - MapFilter.RECENT_SECONDS - 1);
        var undated = station(2, 1.81, 0);
        var estimate = station(3, 1.82, NOW);
        var source = new StationProvider.Source("Estimated prices", "EUR", true, false, true);
        var stations = new ArrayList<>(List.of(old, undated, estimate));
        for (int i = 0; i < MapClusters.SINGLES; i++) stations.add(station(i + 10, 1.90, NOW));
        var comparison = new PriceComparison(stations, Map.of(estimate.id(), source), NOW);
        assertEquals(1.90, comparison.average("EUR"), 1e-9);
        assertTrue(Double.isNaN(comparison.shade(old)));
        assertTrue(Double.isNaN(comparison.shade(undated)));
        assertFalse(comparison.belowAverage(estimate));
        var clustered = MapClusters.buildWithStationFilter(stations, 8, comparison::eligible);
        assertEquals(1.90, clustered.clusters().get(0).lowest(), 1e-9);
    }

    @Test public void stationsOffScreenDoNotChangeTheColorsInView() {
        var offScreen = station(1, 1.67, NOW);
        var cheapest = station(2, 1.80, NOW);
        var middle = station(3, 1.86, NOW);
        var dearest = station(4, 1.98, NOW);
        var comparison = new PriceComparison(List.of(offScreen, cheapest, middle, dearest),
                station -> station != offScreen, Map.of(), NOW);
        assertEquals(1.88, comparison.average("EUR"), 1e-9);
        assertEquals(-1, comparison.shade(cheapest), 1e-9);
        assertEquals(1, comparison.shade(dearest), 1e-9);
        assertEquals(-1, comparison.shade(offScreen), 1e-9);
        assertTrue(comparison.belowAverage(middle));
    }

    @Test public void stationsAroundAnEmptyViewKeepTheirColors() {
        var low = station(1, 1.80, NOW);
        var high = station(2, 2.00, NOW);
        var comparison = new PriceComparison(List.of(low, high), station -> false, Map.of(), NOW);
        assertEquals(-1, comparison.shade(low), 1e-9);
        assertEquals(1, comparison.shade(high), 1e-9);
    }

    @Test public void belowAverageUsesEachCurrencySeparately() {
        var euros = station(1, 1.80, NOW);
        var eurosHigher = station(2, 2.00, NOW);
        var kroner = station(3, 13.00, NOW);
        var kronerHigher = station(4, 15.00, NOW);
        var danish = new StationProvider.Source("Danish prices", "DKK");
        var comparison = new PriceComparison(List.of(euros, eurosHigher, kroner, kronerHigher),
                Map.of(kroner.id(), danish, kronerHigher.id(), danish), NOW);
        assertEquals(1.90, comparison.average("EUR"), 1e-9);
        assertEquals(14.00, comparison.average("DKK"), 1e-9);
        assertTrue(comparison.belowAverage(euros));
        assertTrue(comparison.belowAverage(kroner));
        assertFalse(comparison.belowAverage(eurosHigher));
        assertFalse(comparison.belowAverage(kronerHigher));
    }

    @Test public void motorwayFilterPreservesUnknownRoadType() {
        var unknown = station(1, 1.90, NOW);
        var urban = station(2, 1.95, NOW);
        var filter = new MapFilter(MapFilter.Roads.HIGHWAYS_ONLY, false, false, java.util.Set.of(), false);
        assertEquals(List.of(unknown), filter.keep(List.of(unknown, urban), java.util.Set.of(), NOW,
                station -> station.id() != unknown.id()));
    }

    private static MapStation station(long id, double price, long reportedAt) {
        return new MapStation(id, 43.1, 12.4, "", "", "", "", false, price, true, reportedAt);
    }
}
