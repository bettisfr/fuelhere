package it.fuelhere.app.data;

import java.util.NavigableMap;

public record PriceHistory(long first, long last, NavigableMap<Long,Double> points,
                           double min, double max, double mean, double change, int previousCount) {
    public static PriceHistory of(NavigableMap<Long,Double> prices, long end, int days) {
        long start = end - days + 1;
        var current = prices.subMap(start, true, end, true);
        var previous = prices.subMap(start - days, true, start, false);
        var stats = current.values().stream().mapToDouble(Double::doubleValue).summaryStatistics();
        double before = previous.values().stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        double change = current.isEmpty() || !(before > 0) ? Double.NaN : 100 * (stats.getAverage() / before - 1);
        return new PriceHistory(start, end, current, stats.getMin(), stats.getMax(), stats.getAverage(),
                change, previous.size());
    }
}
