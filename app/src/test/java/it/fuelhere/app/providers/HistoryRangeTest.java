package it.fuelhere.app.providers;

import java.time.LocalDate;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HistoryRangeTest {
    @Test public void excludesCurrentQuarterAndIncludesTheBoundaryDay() {
        LocalDate day = LocalDate.of(2026, 12, 13);
        assertTrue(MimitArchive.quarters(day, 30).isEmpty());
        assertTrue(MimitArchive.quarters(day, 74).isEmpty());
        assertEquals(List.of(LocalDate.of(2026, 7, 1)), MimitArchive.quarters(day, 75));
    }

    @Test public void downloadsAllIntersectingQuartersNewestFirst() {
        assertEquals(List.of(LocalDate.of(2024, 1, 1), LocalDate.of(2023, 10, 1)),
                MimitArchive.quarters(LocalDate.of(2024, 4, 1), 93));
        assertEquals(8, MimitArchive.quarters(LocalDate.of(2026, 12, 13), 730).size());
    }
}
