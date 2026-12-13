package it.fuelhere.app.data;

import java.util.Locale;

/**
 * The fuel categories prices are compared within. Stations sell dozens of branded products;
 * each one belongs to the category a driver would fill up with instead.
 */
public enum FuelType {
    GASOLINE, PREMIUM_GASOLINE, DIESEL, PREMIUM_DIESEL, HVO, LPG, CNG, LNG, OTHER;

    /** The category of a product as stations name it, such as "Benzina", "Blue Diesel" or "HVOlution". */
    public static FuelType classify(String label) {
        String name = label.trim().toLowerCase(Locale.ROOT);
        if (name.contains("hvo")) return HVO;
        if (name.equals("gpl")) return LPG;
        if (name.equals("metano") || name.contains("gnc")) return CNG;
        if (name.equals("gnl")) return LNG;
        if (name.equals("benzina")) return GASOLINE;
        if (name.equals("gasolio")) return DIESEL;
        if (name.contains("diesel") || name.contains("gasolio")) return PREMIUM_DIESEL;
        if (name.contains("benzina") || name.contains("super") || name.contains("perform")
                || name.contains("power") || name.contains("ottani") || name.contains("verde")
                || name.matches("f-?101")) return PREMIUM_GASOLINE;
        return OTHER;
    }
}
