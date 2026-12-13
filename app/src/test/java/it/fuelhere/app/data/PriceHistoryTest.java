package it.fuelhere.app.data;

import java.util.TreeMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class PriceHistoryTest {
    @Test public void comparesDisjointWindowsWithoutFillingMissingDays() {
        var days = new TreeMap<Long,Double>();
        days.put(0L, 3.0);
        days.put(1L, 1.0);
        days.put(7L, 2.0);
        days.put(8L, 1.5);
        days.put(14L, 2.1);
        days.put(15L, 3.0);
        var series = PriceHistory.of(days, 14, 7);
        assertEquals(2, series.previousCount());
        assertEquals(2, series.points().size());
        assertEquals(1.5, series.min(), 0);
        assertEquals(2.1, series.max(), 0);
        assertEquals(1.8, series.mean(), 1e-8);
        assertEquals(20, series.change(), 1e-8);
    }

    @Test public void requiresBothPeriodsForComparison() {
        var days = new TreeMap<Long,Double>();
        days.put(30L, 1.8);
        assertTrue(Double.isNaN(PriceHistory.of(days, 30, 30).change()));
        assertTrue(Double.isNaN(PriceHistory.of(days, 60, 30).change()));
    }
}
