package it.fuelhere.app.data;

import java.util.NavigableMap;

public record PriceHistory(long first, long last, NavigableMap<Long,Double> points,
                           double min, double max, double mean, double median, double standardDeviation, double change, int previousCount) {
    public static PriceHistory of(NavigableMap<Long,Double> prices, long end, int days) {
        long start = end - days + 1;
        var current = prices.subMap(start, true, end, true);
        var previous = prices.subMap(start - days, true, start, false);
        var stats = current.values().stream().mapToDouble(Double::doubleValue).summaryStatistics();
        double before = previous.values().stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        double change = current.isEmpty() || !(before > 0) ? Double.NaN : 100 * (stats.getAverage() / before - 1);
        double[] sorted = current.values().stream().mapToDouble(Double::doubleValue).sorted().toArray();
        int mid = sorted.length / 2;
        double median = sorted.length == 0 ? Double.NaN : (sorted[(sorted.length - 1) / 2] + sorted[mid]) / 2;
        double mean = stats.getAverage();
        double deviation = Math.sqrt(current.values().stream().mapToDouble(price -> {
            double difference = price - mean;
            return difference * difference;
        }).average().orElse(Double.NaN));
        return new PriceHistory(start, end, current, stats.getMin(), stats.getMax(), stats.getAverage(),
                median, deviation, change, previous.size());
    }
}
