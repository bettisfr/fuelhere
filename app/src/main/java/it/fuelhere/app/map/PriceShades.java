package it.fuelhere.app.map;

import java.util.Arrays;

/**
 * Where a price sits among the prices in view, for its color: -1 at the cheapest, 0 at the average and 1 at
 * the priciest, in proportion on each side of the average. The map shades from green through orange to red.
 */
public final class PriceShades {
    private final double lowest, average, highest;

    public PriceShades(double[] prices) {
        lowest = Arrays.stream(prices).min().orElse(Double.NaN);
        average = Arrays.stream(prices).average().orElse(Double.NaN);
        highest = Arrays.stream(prices).max().orElse(Double.NaN);
    }

    /** From -1 to 1; NaN without a price. Prices beyond those in view are held at the ends. */
    public double shade(double price) {
        if (Double.isNaN(price)) return Double.NaN;
        if (Double.isNaN(average)) return 0;
        if (price < average) return average > lowest ? -Math.min(1, (average - price) / (average - lowest)) : 0;
        if (price > average) return highest > average ? Math.min(1, (price - average) / (highest - average)) : 0;
        return 0;
    }
}
