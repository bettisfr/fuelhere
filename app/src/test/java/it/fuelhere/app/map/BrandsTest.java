package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class BrandsTest {
    @Test public void shortensTheMainBrands() {
        assertEquals("Eni", Brands.of("Agip Eni").name());
        assertEquals("#ffd100", Brands.of("Agip Eni").color());
        assertEquals("IP", Brands.of("Api-Ip").name());
        assertEquals("Q8", Brands.of(" q8 ").name());
        assertEquals("Tamoil", Brands.of("Tamoil").name());
    }

    @Test public void unbrandedStationsHaveNoName() {
        assertNull(Brands.of("Pompe Bianche").name());
        assertNull(Brands.of("").name());
    }

    @Test public void otherBrandsKeepTheirNameAndASteadyColour() {
        assertEquals("Keropetrol", Brands.of("KEROPETROL").name());
        assertEquals("Sarni Oil", Brands.of("Sarni Oil").name());
        assertEquals("BC", Brands.of("BC").name());
        assertEquals("Ego", Brands.of("Ego").name());
        assertEquals(Brands.of("Europam").color(), Brands.of("Europam").color());
        assertEquals("San Marco Petroli", Brands.displayName("SAN MARCO PETROLI"));
    }
}
