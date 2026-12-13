package it.fuelhere.app.providers;

import java.util.List;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;

/** Adapts a station dataset to the map. External IDs occupy distinct negative ranges. */
public interface StationProvider {
    record Bounds(double south, double west, double north, double east) {
        public boolean intersects(Bounds other) {
            return south <= other.north && north >= other.south && west <= other.east && east >= other.west;
        }

        public boolean contains(double latitude, double longitude) {
            return latitude >= south && latitude <= north && longitude >= west && longitude <= east;
        }
    }

    record Source(String name, String currency, boolean observationDate, boolean roadTypeKnown,
                  boolean indicativePrices) {
        public Source(String name, String currency, boolean observationDate) {
            this(name, currency, observationDate, false, false);
        }

        public Source(String name, String currency) {
            this(name, currency, false, false, false);
        }
    }

    Source source();

    Bounds coverage();

    List<MapStation> cachedStations(Bounds bounds, FuelType fuel, FuelMode mode);

    boolean needsRefresh(FuelType fuel, FuelMode mode);

    List<MapStation> stations(Bounds bounds, FuelType fuel, FuelMode mode) throws Exception;
}
