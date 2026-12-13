package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PriceBandsTest {
    @Test public void comparesWithTheAverage() {
        // Average 1.900; within 0.5% (±0.0095) counts as average.
        PriceBands bands = new PriceBands(new double[]{1.80, 1.85, 1.90, 1.95, 2.00});
        assertEquals(PriceBands.BELOW, bands.band(1.80));
        assertEquals(PriceBands.BELOW, bands.band(1.89));
        assertEquals(PriceBands.AVERAGE, bands.band(1.891));
        assertEquals(PriceBands.AVERAGE, bands.band(1.90));
        assertEquals(PriceBands.AVERAGE, bands.band(1.909));
        assertEquals(PriceBands.ABOVE, bands.band(1.91));
        assertEquals(PriceBands.ABOVE, bands.band(2.00));
    }

    @Test public void equalPricesAreAllAverage() {
        PriceBands bands = new PriceBands(new double[]{1.899, 1.899, 1.899});
        assertEquals(PriceBands.AVERAGE, bands.band(1.899));
    }

    @Test public void missingPricesHaveNoBand() {
        assertEquals(PriceBands.AVERAGE, new PriceBands(new double[]{1.9}).band(1.9));
        assertEquals(-1, new PriceBands(new double[]{1.9}).band(Double.NaN));
        assertEquals(PriceBands.AVERAGE, new PriceBands(new double[0]).band(1.9));
    }
}
