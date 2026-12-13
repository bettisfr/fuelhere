package it.fuelhere.app.map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoublePredicate;

import it.fuelhere.app.data.MapStation;

/**
 * The map filters besides fuel and service: which roads, which brands, how recent and how cheap the prices,
 * and whether to hide stations declared closed.
 */
public record MapFilter(Roads roads, boolean belowAverage, boolean recentOnly, Set<String> brands,
                        boolean hideClosed) {
    public enum Roads { ALL, NO_HIGHWAYS, HIGHWAYS_ONLY }

    /** Prices reported longer ago than this are left out by {@link #recentOnly}. */
    public static final long RECENT_SECONDS = 7 * 24 * 3600;
    /** In {@link #brands}, the brands not listed one by one. */
    public static final String OTHER_BRANDS = "*";
    public static final MapFilter NONE = new MapFilter(Roads.ALL, false, false, Set.of(), false);

    /** {@code brands} empty means every brand. */
    public MapFilter {
        brands = Collections.unmodifiableSet(new LinkedHashSet<>(brands));
    }

    /** How many filters are on, for the label over the map. */
    public int active() {
        return (roads != Roads.ALL ? 1 : 0) + (belowAverage ? 1 : 0) + (recentOnly ? 1 : 0)
                + (brands.isEmpty() ? 0 : 1) + (hideClosed ? 1 : 0);
    }

    /**
     * The stations the road, brand and price age filters keep. {@code listedBrands} are the brands offered one
     * by one; any other brand counts as {@link #OTHER_BRANDS}. {@code now} is in epoch seconds.
     */
    public List<MapStation> keep(List<MapStation> stations, Set<String> listedBrands, long now) {
        return keep(stations, listedBrands, now, station -> true);
    }

    public List<MapStation> keep(List<MapStation> stations, Set<String> listedBrands, long now,
                                 java.util.function.Predicate<MapStation> roadTypeKnown) {
        if (roads == Roads.ALL && brands.isEmpty() && !recentOnly) return stations;
        List<MapStation> kept = new ArrayList<>(stations.size());
        for (MapStation station : stations) {
            if (roads != Roads.ALL && roadTypeKnown.test(station)) {
                if (roads == Roads.NO_HIGHWAYS && station.highway()) continue;
                if (roads == Roads.HIGHWAYS_ONLY && !station.highway()) continue;
            }
            if (!brands.isEmpty()) {
                String brand = station.brand() == null ? "" : station.brand();
                String key = listedBrands.contains(brand) ? brand : OTHER_BRANDS;
                if (!brands.contains(key)) continue;
            }
            if (recentOnly && station.priced() && now - station.reportedAt() > RECENT_SECONDS) continue;
            kept.add(station);
        }
        return kept;
    }

    /** The priced stations below the mean of the believable prices among {@code stations}. */
    public static List<MapStation> belowAverage(List<MapStation> stations, DoublePredicate believable) {
        double sum = 0;
        int count = 0;
        for (MapStation station : stations) {
            if (station.priced() && believable.test(station.price())) {
                sum += station.price();
                count++;
            }
        }
        if (count == 0) return List.of();
        double mean = sum / count;
        List<MapStation> kept = new ArrayList<>();
        for (MapStation station : stations) {
            if (station.priced() && believable.test(station.price()) && station.price() < mean) kept.add(station);
        }
        return kept;
    }

    /** One line for the preferences: roads, the three switches, then the brands separated by tabs. */
    public String encode() {
        StringBuilder text = new StringBuilder(roads.name()).append('|').append(belowAverage ? 1 : 0)
                .append(recentOnly ? 1 : 0).append(hideClosed ? 1 : 0).append('|');
        text.append(String.join("\t", brands));
        return text.toString();
    }

    public static MapFilter decode(String text) {
        if (text == null) return NONE;
        String[] parts = text.split("\\|", 3);
        if (parts.length != 3 || parts[1].length() != 3) return NONE;
        Roads roads;
        try {
            roads = Roads.valueOf(parts[0]);
        } catch (IllegalArgumentException unknown) {
            return NONE;
        }
        Set<String> brands = new LinkedHashSet<>();
        for (String brand : parts[2].split("\t")) if (!brand.isEmpty()) brands.add(brand);
        return new MapFilter(roads, parts[1].charAt(0) == '1', parts[1].charAt(1) == '1', brands,
                parts[1].charAt(2) == '1');
    }
}
