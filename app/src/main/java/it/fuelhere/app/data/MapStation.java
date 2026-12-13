package it.fuelhere.app.data;

/**
 * A station on the map with its price for the chosen fuel and mode: the lowest matching price, whether it is
 * self-service, and when it was reported in epoch seconds. {@code price} is NaN when the station has none.
 */
public record MapStation(long id, double latitude, double longitude, String brand, String name, String address,
                         String municipality, boolean motorway, double price, boolean self, long reportedAt) {
    public boolean priced() {
        return !Double.isNaN(price);
    }
}
