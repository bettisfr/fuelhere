package it.fuelhere.app.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Every product name found in the MIMIT prices of 12 December 2026, with its category. */
public class FuelTypeTest {
    private static void check(FuelType expected, String... labels) {
        for (String label : labels) assertEquals(label, expected, FuelType.classify(label));
    }

    @Test public void classifiesEveryMimitProduct() {
        check(FuelType.GASOLINE, "Benzina");
        check(FuelType.DIESEL, "Gasolio");
        check(FuelType.LPG, "GPL");
        check(FuelType.CNG, "Metano", "L-GNC");
        check(FuelType.LNG, "GNL");
        check(FuelType.HVO, "HVOlution", "HVO", "HVO100", "REHVO", "Diesel HVO", "Gasolio Bio HVO", "BCHVO",
                "Gasolio HVO", "HVO eco diesel", "HVO Future", "Diesel HVO Energy", "HVO Energy Diesel",
                "HVOvolution", "GASOLIO HVO");
        check(FuelType.PREMIUM_DIESEL, "Blue Diesel", "Supreme Diesel", "Hi-Q Diesel", "Gasolio speciale",
                "Gasolio Premium", "Diesel Shell V Power", "DieselMax", "Gasolio artico", "S-Diesel",
                "Excellium Diesel", "Gasolio Oro Diesel", "Gasolio Artico", "Gasolio Energy D", "E-DIESEL",
                "Gasolio Alpino", "GP DIESEL", "Gasolio Ecoplus", "Gasolio Gelo", "Blu Diesel Alpino",
                "Excellium diesel", "Gasolio Artico Igloo", "Gasolio Plus", "Gasolio Prestazionale", "V-Power Diesel");
        check(FuelType.PREMIUM_GASOLINE, "Blue Super", "HiQ Perform+", "Benzina speciale", "Benzina WR 100",
                "Benzina Shell V Power", "F101", "Benzina Energy 98 ottani", "Benzina Plus 98", "V-Power",
                "HiQ Perform B100 Ottani", "Benzina Speciale 98 Ottani", "Verde speciale", "F-101",
                "Benzina 100 ottani", "Benzina 102 Ottani");
        check(FuelType.OTHER, "AdBlue");
    }
}
