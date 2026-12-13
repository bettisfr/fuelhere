package it.fuelhere.app.map;

import java.util.Arrays;

/**
 * Operators sometimes report a price with a typo, such as 1.116 for 1.916. Prices far from the median of
 * those in view are treated as doubtful: they are still shown, but they set no colour band and no group minimum.
 */
public final class PlausiblePrices {
    static final double LOW = 0.88;
    static final double HIGH = 1.4;
    private final double median;

    public PlausiblePrices(double[] prices) {
        double[] sorted = prices.clone();
        Arrays.sort(sorted);
        median = sorted.length == 0 ? Double.NaN : sorted.length % 2 == 1 ? sorted[sorted.length / 2]
                : (sorted[sorted.length / 2 - 1] + sorted[sorted.length / 2]) / 2;
    }

    public boolean test(double price) {
        if (Double.isNaN(price)) return false;
        return Double.isNaN(median) || (price >= median * LOW && price <= median * HIGH);
    }

    /** The prices {@link #test} accepts. */
    public double[] filter(double[] prices) {
        return Arrays.stream(prices).filter(this::test).toArray();
    }
}
