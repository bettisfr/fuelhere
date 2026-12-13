package it.fuelhere.app.data;

import java.io.IOException;

/** Sanity checks for nationwide Italian exports, applied before committing SQLite changes. */
final class ImportGuard {
    static final int MIN_PRICES = 30_000;

    private ImportGuard() {}

    static void validate(String table, int previous, int current) throws IOException {
        // Conservative first-load floors, then allow up to a 10% drop between imports.
        int floor = switch (table) {
            case "station" -> 15_000;
            case "price" -> MIN_PRICES;
            default -> throw new IllegalArgumentException(table);
        };
        if (current < floor || current * 10L < previous * 9L) {
            throw new IOException("Incomplete " + table + " import (" + current + ", previously " + previous + ")");
        }
    }
}
