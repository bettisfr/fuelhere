package it.fuelhere.app.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoublePredicate;

/** The nearest and the cheapest stations around a place, for the lists beside the map. */
public final class StationLists {
    private static final double EARTH_KM = 6371.0088;

    /** A station and how far it is from the place, in kilometers. */
    public record Ranked(MapStation station, double km) {}

    private StationLists() {}

    /** Great-circle distance in kilometers. */
    public static double km(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_KM * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** {@code stations} with their distance from the place, nearest first. */
    public static List<Ranked> byDistance(List<MapStation> stations, double latitude, double longitude) {
        List<Ranked> ranked = new ArrayList<>(stations.size());
        for (MapStation station : stations) {
            ranked.add(new Ranked(station, km(latitude, longitude, station.latitude(), station.longitude())));
        }
        ranked.sort(Comparator.comparingDouble(Ranked::km));
        return ranked;
    }

    /** The {@code limit} nearest stations within {@code radiusKm}, with or without a price. */
    public static List<Ranked> nearest(List<MapStation> stations, double latitude, double longitude,
                                       double radiusKm, int limit) {
        List<Ranked> ranked = new ArrayList<>();
        for (Ranked entry : byDistance(stations, latitude, longitude)) {
            if (entry.km() > radiusKm || ranked.size() == limit) break;
            ranked.add(entry);
        }
        return ranked;
    }

    /** The {@code limit} cheapest believable prices within {@code radiusKm}; equal prices, nearer first. */
    public static List<Ranked> cheapest(List<MapStation> stations, double latitude, double longitude,
                                        double radiusKm, int limit, DoublePredicate believable) {
        List<Ranked> ranked = new ArrayList<>();
        for (Ranked entry : byDistance(stations, latitude, longitude)) {
            if (entry.km() > radiusKm) break;
            if (entry.station().priced() && believable.test(entry.station().price())) ranked.add(entry);
        }
        ranked.sort(Comparator.comparingDouble((Ranked entry) -> entry.station().price()).thenComparingDouble(Ranked::km));
        return ranked.size() > limit ? new ArrayList<>(ranked.subList(0, limit)) : ranked;
    }
}
