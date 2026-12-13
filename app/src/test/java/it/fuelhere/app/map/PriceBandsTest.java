package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PriceBandsTest {
    @Test public void splitsPricesIntoFifths() {
        PriceBands bands = new PriceBands(new double[]{1.90, 1.80, 1.85, 1.95, 2.00, 1.70, 1.75, 2.05, 2.10, 1.99});
        assertEquals(0, bands.band(1.70));
        assertEquals(0, bands.band(1.75));
        assertEquals(1, bands.band(1.80));
        assertEquals(2, bands.band(1.90));
        assertEquals(3, bands.band(1.99));
        assertEquals(4, bands.band(2.10));
    }

    @Test public void equalPricesAreAllCheapest() {
        PriceBands bands = new PriceBands(new double[]{1.899, 1.899, 1.899});
        assertEquals(0, bands.band(1.899));
    }

    @Test public void aLoneStationIsCheapestAndMissingPricesHaveNoBand() {
        assertEquals(0, new PriceBands(new double[]{1.9}).band(1.9));
        assertEquals(-1, new PriceBands(new double[]{1.9}).band(Double.NaN));
        assertEquals(0, new PriceBands(new double[0]).band(1.9));
    }
}
