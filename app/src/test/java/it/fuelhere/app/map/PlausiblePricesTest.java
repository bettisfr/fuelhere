package it.fuelhere.app.map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlausiblePricesTest {
    @Test public void doubtsPricesFarFromTheMedian() {
        // Real cases from the MIMIT file: 1.116 among gasoline prices around 1.9, and 8.888.
        PlausiblePrices prices = new PlausiblePrices(new double[]{1.879, 1.899, 1.116, 1.929, 8.888, 1.859});
        assertTrue(prices.test(1.899));
        assertTrue(prices.test(1.7));
        assertFalse(prices.test(1.5));
        assertFalse(prices.test(1.116));
        assertFalse(prices.test(8.888));
        assertFalse(prices.test(Double.NaN));
        assertArrayEquals(new double[]{1.879, 1.899, 1.929, 1.859}, prices.filter(new double[]{1.879, 1.899, 1.116,
                1.929, 8.888, 1.859}), 1e-9);
    }

    @Test public void acceptsEverythingWithoutPricesToCompare() {
        assertTrue(new PlausiblePrices(new double[0]).test(0.9));
    }
}
