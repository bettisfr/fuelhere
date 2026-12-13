package it.fuelhere.app.map;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.providers.StationProvider;

/** Compares reported pump prices only within the same currency. */
public final class PriceComparison {
    private record Scale(PlausiblePrices plausible, PriceBands bands, double average) {}

    private final Map<Long, StationProvider.Source> sources;
    private final Map<String, Scale> scales = new HashMap<>();
    private final long now;

    public PriceComparison(List<MapStation> stations, Map<Long, StationProvider.Source> sources, long now) {
        this.sources = sources;
        this.now = now;
        Map<String, List<Double>> byCurrency = new HashMap<>();
        for (MapStation station : stations) {
            if (isComparable(station)) {
                byCurrency.computeIfAbsent(currency(station), ignored -> new ArrayList<>()).add(station.price());
            }
        }
        for (var entry : byCurrency.entrySet()) {
            double[] values = entry.getValue().stream().mapToDouble(Double::doubleValue).toArray();
            PlausiblePrices plausible = new PlausiblePrices(values);
            double[] accepted = plausible.filter(values);
            double average = java.util.Arrays.stream(accepted).average().orElse(Double.NaN);
            scales.put(entry.getKey(), new Scale(plausible, new PriceBands(accepted), average));
        }
    }

    private boolean isComparable(MapStation station) {
        StationProvider.Source source = sources.get(station.id());
        return station.priced() && station.reportedAt() > 0
                && now - station.reportedAt() <= MapFilter.RECENT_SECONDS
                && (source == null || !source.indicativePrices());
    }

    public String currency(MapStation station) {
        StationProvider.Source source = sources.get(station.id());
        return source == null ? "EUR" : source.currency();
    }

    public boolean eligible(MapStation station) {
        if (!isComparable(station)) return false;
        Scale scale = scales.get(currency(station));
        return scale != null && scale.plausible().test(station.price());
    }

    public int band(MapStation station) {
        return eligible(station) ? band(station.price(), currency(station)) : -1;
    }

    public int band(double price, String currency) {
        Scale scale = scales.get(currency);
        return scale == null ? -1 : scale.bands().band(price);
    }

    public boolean belowAverage(MapStation station) {
        return eligible(station) && station.price() < average(currency(station));
    }

    public double average(String currency) {
        Scale scale = scales.get(currency);
        return scale == null ? Double.NaN : scale.average();
    }
}
