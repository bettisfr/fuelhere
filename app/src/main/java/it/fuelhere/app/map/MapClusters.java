package it.fuelhere.app.map;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import it.fuelhere.app.data.MapStation;

/**
 * Keeps the map responsive: with up to {@link #SINGLES} stations in view each one gets its price label; with
 * more, as over a whole region, stations closer than a cell of the screen are drawn as one group with their
 * number and lowest price.
 */
public final class MapClusters {
    /** Up to this many stations in view are all shown one by one, even when their labels overlap. */
    public static final int SINGLES = 400;
    /** The side of a grouping cell, in screen pixels at the map's zoom. */
    static final double CELL_PIXELS = 110;

    public record Cluster(double latitude, double longitude, int count, double lowest) {}

    public record Result(List<MapStation> singles, List<Cluster> clusters) {}

    private MapClusters() {}

    /** Groups {@code stations}; a group's lowest price counts only prices {@code plausible} accepts. */
    public static Result build(List<MapStation> stations, double zoom, java.util.function.DoublePredicate plausible) {
        return buildWithStationFilter(stations, zoom, station -> plausible.test(station.price()));
    }

    public static Result buildWithStationFilter(List<MapStation> stations, double zoom,
                                                java.util.function.Predicate<MapStation> eligible) {
        if (stations.size() <= SINGLES) return new Result(stations, List.of());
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
