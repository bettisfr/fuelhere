package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class BrandsTest {
    @Test public void shortensTheMainBrands() {
        assertEquals("Eni", Brands.name("Agip Eni"));
        assertEquals("IP", Brands.name("Api-Ip"));
        assertEquals("Q8", Brands.name(" q8 "));
        assertEquals("Tamoil", Brands.name("Tamoil"));
    }

    @Test public void unbrandedStationsHaveNoName() {
        assertNull(Brands.name("Pompe Bianche"));
        assertNull(Brands.name(""));
    }

    @Test public void otherBrandsKeepTheirName() {
        assertEquals("Keropetrol", Brands.name("KEROPETROL"));
        assertEquals("Sarni Oil", Brands.name("Sarni Oil"));
        assertEquals("BC", Brands.name("BC"));
        assertEquals("San Marco Petroli", Brands.displayName("SAN MARCO PETROLI"));
    }
}
