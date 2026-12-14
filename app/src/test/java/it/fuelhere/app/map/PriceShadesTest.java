package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PriceShadesTest {
    @Test public void runsFromCheapestThroughAverageToPriciest() {
        // Average 1.900, cheapest 1.800, priciest 2.100.
        PriceShades shades = new PriceShades(new double[]{1.80, 1.85, 1.85, 1.90, 2.10});
        assertEquals(-1, shades.shade(1.80), 1e-9);
        assertEquals(-0.5, shades.shade(1.85), 1e-9);
        assertEquals(0, shades.shade(1.90), 1e-9);
        assertEquals(0.5, shades.shade(2.00), 1e-9);
        assertEquals(1, shades.shade(2.10), 1e-9);
        // Prices beyond those in view, such as a group's, stay at the ends.
        assertEquals(-1, shades.shade(1.70), 1e-9);
        assertEquals(1, shades.shade(2.50), 1e-9);
    }

    @Test public void equalPricesAreAverage() {
        assertEquals(0, new PriceShades(new double[]{1.899, 1.899}).shade(1.899), 1e-9);
        assertEquals(0, new PriceShades(new double[0]).shade(1.9), 1e-9);
    }

    @Test public void missingPricesHaveNoShade() {
        assertTrue(Double.isNaN(new PriceShades(new double[]{1.9}).shade(Double.NaN)));
    }
}
