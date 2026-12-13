package it.fuelhere.app.data;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.assertThrows;

public class ImportGuardTest {
    @Test public void rejectsEmptyOrTruncatedFirstLoad() {
        assertThrows(IOException.class, () -> ImportGuard.validate("station", 0, 0));
        assertThrows(IOException.class, () -> ImportGuard.validate("price", 0, 100));
    }

    @Test public void detectsLargeLossEvenAboveFloor() {
        assertThrows(IOException.class, () -> ImportGuard.validate("station", 23000, 20000));
        assertThrows(IOException.class, () -> ImportGuard.validate("price", 90000, 80999));
    }

    @Test public void permitsNormalChanges() throws IOException {
        ImportGuard.validate("station", 0, 23000);
        ImportGuard.validate("price", 90000, 81000);
        ImportGuard.validate("station", 23000, 23100);
    }
}
