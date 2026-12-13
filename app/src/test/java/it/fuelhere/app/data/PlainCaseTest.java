package it.fuelhere.app.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlainCaseTest {
    @Test public void writesCapitalsAsOrdinaryText() {
        assertEquals("Del Popolo 13/A 06083, Bastia Umbra", PlainCase.of("DEL POPOLO 13/A 06083, BASTIA UMBRA"));
        assertEquals("Via Gustavo Benucci - Loc. Balanzano 238 06087, Perugia",
                PlainCase.of("VIA GUSTAVO BENUCCI - LOC. BALANZANO 238 06087, PERUGIA"));
        assertEquals("Via della Valtiera 181", PlainCase.of("VIA DELLA VALTIERA 181"));
        assertEquals("Via dell'Artigianato SNC", PlainCase.of("VIA DELL'ARTIGIANATO SNC"));
        assertEquals("SS 75 km 12", PlainCase.of("SS 75 KM 12"));
        assertEquals("Via Pio XII", PlainCase.of("VIA PIO XII"));
        assertEquals("Acton 1Q - Bastia Umbra", PlainCase.of("ACTON 1Q - BASTIA UMBRA"));
    }

    @Test public void keepsTextThatHasSmallLetters() {
        assertEquals("Statale 318 di Valfabbrica, Km. 4+100", PlainCase.of("Statale 318 di Valfabbrica, Km. 4+100"));
        assertEquals("", PlainCase.of(""));
        assertEquals(null, PlainCase.of(null));
    }
}
