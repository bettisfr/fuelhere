package it.fuelhere.app.providers;

import java.io.BufferedReader;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.Station;

/**
 * Reads the two daily files of MIMIT's Osservaprezzi carburanti: the registry of active stations and the
 * prices in force at 8:00. Both are pipe-separated and start with an "Estrazione del" line and a header.
 */
public final class MimitCsv {
    public static final String STATIONS = "https://www.mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv";
    public static final String PRICES = "https://www.mimit.gov.it/images/exportCSV/prezzo_alle_8.csv";
    public static final String SOURCE =
            "https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti";

    private static final Pattern EXTRACTION = Pattern.compile("Estrazione del (\\d{4}-\\d{2}-\\d{2})");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final DateTimeFormatter REPORTED = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");
    private static final int STATION_FIELDS = 10;
    // Generous bounds around Italy, San Marino and the Vatican, to catch swapped or missing coordinates.
    private static final double SOUTH = 35, NORTH = 48, WEST = 6, EAST = 19;

    private MimitCsv() {}

    /** Reads the registry, passing each station with usable coordinates to {@code station}; returns the extraction date. */
    public static LocalDate readStations(BufferedReader csv, Consumer<Station> station) throws IOException {
        LocalDate extraction = readPreamble(csv,
                "idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine");
        String line;
        while ((line = csv.readLine()) != null) {
            Station parsed = parseStation(line);
            if (parsed != null) station.accept(parsed);
        }
        return extraction;
    }

    /** Reads the prices, passing each positive price to {@code price}; returns the extraction date. */
    public static LocalDate readPrices(BufferedReader csv, Consumer<FuelPrice> price) throws IOException {
        LocalDate extraction = readPreamble(csv,
                "idImpianto|descCarburante|prezzo|isSelf|dtComu");
        String line;
        while ((line = csv.readLine()) != null) {
            FuelPrice parsed = parsePrice(line);
            if (parsed != null) price.accept(parsed);
        }
        return extraction;
    }

    private static LocalDate readPreamble(BufferedReader csv, String expected) throws IOException {
        String first = csv.readLine();
        Matcher date = first == null ? null : EXTRACTION.matcher(first);
        if (date == null || !date.find()) throw new IOException("Not a MIMIT export: " + first);
        String header = csv.readLine();
        if (header == null || !header.replaceAll("\\s+", "").equalsIgnoreCase(expected.replace(" ", ""))) {
            throw new IOException("Unexpected MIMIT columns");
        }
        return LocalDate.parse(date.group(1));
    }

    /**
     * idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine.
     * Some station names contain "|", so the name takes whatever lies between the first four and last five fields.
     */
    static Station parseStation(String line) {
        String[] fields = line.split("\\|", -1);
        if (fields.length < STATION_FIELDS) return null;
        int extra = fields.length - STATION_FIELDS;
        long id;
        try {
            id = Long.parseLong(fields[0].trim());
        } catch (NumberFormatException error) {
            return null;
        }
        double latitude = coordinate(fields[8 + extra]);
        double longitude = coordinate(fields[9 + extra]);
        if (outside(latitude, longitude)) {
            if (outside(longitude, latitude)) return null;
            double swap = latitude;
            latitude = longitude;
            longitude = swap;
        }
        String name = String.join("|", java.util.Arrays.copyOfRange(fields, 4, 5 + extra));
        return new Station(id, clean(fields[1]), clean(fields[2]), clean(name), clean(fields[5 + extra]),
                clean(fields[6 + extra]), clean(fields[7 + extra]).toUpperCase(java.util.Locale.ROOT),
                "Autostradale".equalsIgnoreCase(fields[3].trim()), latitude, longitude);
    }

    /** idImpianto|descCarburante|prezzo|isSelf|dtComu, with dtComu as dd/MM/yyyy HH:mm:ss in Italian time. */
    static FuelPrice parsePrice(String line) {
        String[] fields = line.split("\\|", -1);
        if (fields.length != 5) return null;
        try {
            long id = Long.parseLong(fields[0].trim());
            String label = clean(fields[1]);
            double price = Double.parseDouble(fields[2].trim().replace(',', '.'));
            if (label.isEmpty() || !(price > 0)) return null;
            long reported = LocalDateTime.parse(fields[4].trim(), REPORTED).atZone(ITALY).toEpochSecond();
            return new FuelPrice(id, label, FuelType.classify(label), "1".equals(fields[3].trim()), price, reported);
        } catch (NumberFormatException | DateTimeParseException error) {
            return null;
        }
    }

    private static double coordinate(String field) {
        try {
            return Double.parseDouble(field.trim().replace(',', '.'));
        } catch (NumberFormatException error) {
            return Double.NaN;
        }
    }

    private static boolean outside(double latitude, double longitude) {
        return !(latitude >= SOUTH && latitude <= NORTH && longitude >= WEST && longitude <= EAST);
    }

    /** Collapses the tabs and runs of spaces that some operators type into their station details. */
    static String clean(String field) {
        return SPACES.matcher(field).replaceAll(" ").trim();
    }
}
