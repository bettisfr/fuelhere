package it.fuelhere.app.ui;

import it.fuelhere.app.R;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.FuelMode;

/** Resource names for the fuel and service selections. */
public final class FuelLabels {
    private FuelLabels() {}

    public static int fuelName(FuelType type) {
        return switch (type) {
            case GASOLINE -> R.string.fuel_gasoline;
            case PREMIUM_GASOLINE -> R.string.fuel_premium_gasoline;
            case DIESEL -> R.string.fuel_diesel;
            case PREMIUM_DIESEL -> R.string.fuel_premium_diesel;
            case HVO -> R.string.fuel_hvo;
            case LPG -> R.string.fuel_lpg;
            case CNG -> R.string.fuel_cng;
            case LNG, OTHER -> R.string.fuel_lng;
        };
    }

    public static int modeName(FuelMode mode) {
        return switch (mode) {
            case LOWEST -> R.string.mode_any;
            case SELF -> R.string.mode_self_only;
            case ATTENDED -> R.string.mode_full_only;
        };
    }

}
