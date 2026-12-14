package it.fuelhere.app.map;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import it.fuelhere.app.data.MapStation;

/**
 * Keeps the map readable: with many stations in view, stations closer than a cell of the screen are drawn as
 * one group with their number and lowest price; with fewer, only stations whose price labels would overlap
 * are grouped, and close up every station gets its own label.
 */
public final class MapClusters {
    /** Up to this many stations in view, only those whose labels would cover each other are grouped. */
    public static final int SINGLES = 400;
    /** The side of a grouping cell, in screen pixels at the map's zoom. */
    static final double CELL_PIXELS = 110;
    /**
     * How eagerly labels are grouped, a choice in the settings; off by default. A price pin is about 54 by 30
     * screen pixels; two pins closer than a level's distances are grouped.
     */
    public enum Grouping {
        OFF(0, 0), LIGHT(26, 14), NORMAL(40, 22), STRONG(56, 30);

        final double width, height;

        Grouping(double width, double height) {
            this.width = width;
            this.height = height;
        }
    }
    /** From this zoom on every station is drawn one by one. */
    public static final double ALL_SINGLES_ZOOM = 16;

    public record Cluster(double latitude, double longitude, int count, double lowest) {}

    public record Result(List<MapStation> singles, List<Cluster> clusters) {}

    private MapClusters() {}

    /** Groups {@code stations}; a group's lowest price counts only prices {@code plausible} accepts. */
    public static Result build(List<MapStation> stations, double zoom, java.util.function.DoublePredicate plausible) {
        return buildWithStationFilter(stations, zoom, station -> plausible.test(station.price()));
    }

    public static Result buildWithStationFilter(List<MapStation> stations, double zoom,
                                                java.util.function.Predicate<MapStation> eligible) {
        return buildWithStationFilter(stations, zoom, eligible, Grouping.NORMAL);
    }

    /**
     * As above, grouping overlapping labels as eagerly as {@code grouping} says; with {@link Grouping#OFF} stations
     * are grouped only when there are too many in view to draw one by one.
     */
    public static Result buildWithStationFilter(List<MapStation> stations, double zoom,
                                                java.util.function.Predicate<MapStation> eligible,
                                                Grouping grouping) {
        if (zoom >= ALL_SINGLES_ZOOM) return new Result(stations, List.of());
        if (stations.size() <= SINGLES) {
            return grouping == Grouping.OFF ? new Result(stations, List.of())
                    : byOverlap(stations, zoom, eligible, grouping);
        }
        double middle = 0;
        for (MapStation station : stations) middle += station.latitude();
        middle /= stations.size();
        // Web Mercator: 256 · 2^zoom pixels span 360° of longitude; a degree of latitude is longer by 1 / cos φ.
        double lonCell = CELL_PIXELS * 360 / (256 * Math.pow(2, zoom));
        double latCell = lonCell * Math.cos(Math.toRadians(middle));
        Map<Long, List<MapStation>> cells = new LinkedHashMap<>();
        for (MapStation station : stations) {
            long column = (long) Math.floor(station.longitude() / lonCell);
            long row = (long) Math.floor(station.latitude() / latCell);
            cells.computeIfAbsent(column * 1_000_003L + row, key -> new ArrayList<>()).add(station);
        }
        return result(cells.values(), eligible);
    }

    /** Groups stations whose labels would overlap; the cheapest station of each group is placed first. */
    private static Result byOverlap(List<MapStation> stations, double zoom,
                                    java.util.function.Predicate<MapStation> eligible, Grouping grouping) {
        double scale = 256 * Math.pow(2, zoom);
        List<MapStation> ordered = new ArrayList<>(stations);
        ordered.sort(java.util.Comparator.comparingDouble(
                station -> station.priced() && eligible.test(station) ? station.price() : Double.MAX_VALUE));
        List<double[]> seeds = new ArrayList<>();
        List<List<MapStation>> groups = new ArrayList<>();
        for (MapStation station : ordered) {
            double x = station.longitude() / 360 * scale;
            double sin = Math.sin(Math.toRadians(station.latitude()));
            double y = -Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI) * scale;
            int joined = -1;
            for (int i = 0; i < seeds.size() && joined < 0; i++) {
                if (Math.abs(seeds.get(i)[0] - x) < grouping.width && Math.abs(seeds.get(i)[1] - y) < grouping.height) {
                    joined = i;
                }
            }
            if (joined >= 0) {
                groups.get(joined).add(station);
            } else {
                seeds.add(new double[]{x, y});
                groups.add(new ArrayList<>(List.of(station)));
            }
        }
        return result(groups, eligible);
    }

    private static Result result(java.util.Collection<List<MapStation>> groups,
                                 java.util.function.Predicate<MapStation> eligible) {
        List<MapStation> singles = new ArrayList<>();
        List<Cluster> clusters = new ArrayList<>();
        for (List<MapStation> cell : groups) {
            if (cell.size() == 1) {
                singles.add(cell.get(0));
                continue;
            }
            double latitude = 0, longitude = 0, lowest = Double.NaN;
            for (MapStation station : cell) {
                latitude += station.latitude();
                longitude += station.longitude();
                if (station.priced() && eligible.test(station) && !(station.price() >= lowest)) {
                    lowest = station.price();
                }
            }
            clusters.add(new Cluster(latitude / cell.size(), longitude / cell.size(), cell.size(), lowest));
        }
        return new Result(singles, clusters);
    }
}
