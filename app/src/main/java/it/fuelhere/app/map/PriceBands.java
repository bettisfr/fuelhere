package it.fuelhere.app.map;

import java.util.Arrays;

/**
 * Five color bands from cheapest to priciest, split at the quintiles of the prices in view, so the map always
 * shows where the cheaper stations are relative to their neighbors.
 */
public final class PriceBands {
    public static final int COUNT = 5;
    private final double[] limits = new double[COUNT - 1];

    public PriceBands(double[] prices) {
        double[] sorted = prices.clone();
        Arrays.sort(sorted);
        for (int i = 0; i < limits.length; i++) {
            limits[i] = sorted.length == 0 ? Double.MAX_VALUE : sorted[Math.max(0, sorted.length * (i + 1) / COUNT - 1)];
        }
    }

    /** 0 for the cheapest fifth up to 4 for the priciest; -1 without a price. Equal prices share a band. */
    public int band(double price) {
        if (Double.isNaN(price)) return -1;
        int band = 0;
        while (band < limits.length && price > limits[band]) band++;
        return band;
    }
}
