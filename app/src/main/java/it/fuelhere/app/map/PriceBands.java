package it.fuelhere.app.map;

import java.util.Arrays;

/**
 * Three color bands: below the average of the prices in view, about the average (within 0.5%), and above it.
 * Three plain steps read at a glance, where a finer scale needs a legend.
 */
public final class PriceBands {
    public static final int COUNT = 3;
    public static final int BELOW = 0, AVERAGE = 1, ABOVE = 2;
    /** Prices this close to the average, as a fraction of it, count as average. */
    static final double TOLERANCE = 0.005;
    private final double average;

    public PriceBands(double[] prices) {
        average = Arrays.stream(prices).average().orElse(Double.NaN);
    }

    /** {@link #BELOW}, {@link #AVERAGE} or {@link #ABOVE}; -1 without a price. */
    public int band(double price) {
        if (Double.isNaN(price)) return -1;
        if (Double.isNaN(average)) return AVERAGE;
        double margin = average * TOLERANCE;
        return price < average - margin ? BELOW : price > average + margin ? ABOVE : AVERAGE;
    }
}
