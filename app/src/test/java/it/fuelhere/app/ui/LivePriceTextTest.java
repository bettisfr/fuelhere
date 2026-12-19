package it.fuelhere.app.ui;

import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.data.FuelType;
import org.junit.Test;
import static org.junit.Assert.*;

public class LivePriceTextTest {
    private FuelPrice offer(boolean self, double price, long reported) {
        return new FuelPrice(1, "Gasolio", FuelType.DIESEL, self, price, reported);
    }

    @Test public void identicalOfferIsUnchanged() {
        assertEquals(LivePriceText.Status.UNCHANGED,
                LivePriceText.compare(offer(true, 1.839, 100), 100, 1.839, true).status());
    }

    @Test public void newReportPriceOrServiceIsAChange() {
        assertEquals(LivePriceText.Status.CHANGED,
                LivePriceText.compare(offer(true, 1.839, 101), 100, 1.839, true).status());
        assertEquals(LivePriceText.Status.CHANGED,
                LivePriceText.compare(offer(true, 1.849, 100), 100, 1.839, true).status());
        assertEquals(LivePriceText.Status.CHANGED,
                LivePriceText.compare(offer(false, 1.839, 100), 100, 1.839, true).status());
    }

    @Test public void missingOrStaleOfferCannotConfirmCurrentData() {
        assertEquals(LivePriceText.Status.UNAVAILABLE,
                LivePriceText.compare(null, 100, 1.839, true).status());
        assertEquals(LivePriceText.Status.UNAVAILABLE,
                LivePriceText.compare(offer(true, 1.839, 99), 100, 1.839, true).status());
    }
}
