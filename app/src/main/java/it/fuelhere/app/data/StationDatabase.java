package it.fuelhere.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Stations and prices on the phone, replaced as a whole whenever MIMIT publishes a new extraction. */
public final class StationDatabase extends SQLiteOpenHelper {
    private static final String NAME = "stations.db";
    private static final int VERSION = 7;

    /** Fills a table inside an open transaction; an exception rolls the whole import back. */
    public interface Import {
        void run(Sink sink) throws IOException;
    }

    /** Receives the rows of an import. */
    public interface Sink {
        void station(Station station);
        void price(FuelPrice price);
    }

    public record Summary(int stations, int prices, String stationsExtraction, String pricesExtraction) {}

    private static StationDatabase instance;

    public static synchronized StationDatabase get(Context context) {
        if (instance == null) instance = new StationDatabase(context.getApplicationContext());
        return instance;
    }

    private StationDatabase(Context context) {
        super(context, NAME, null, VERSION);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE station (id INTEGER PRIMARY KEY, operator TEXT, brand TEXT, name TEXT, address TEXT,"
                + " municipality TEXT, province TEXT, highway INTEGER NOT NULL, latitude REAL NOT NULL,"
                + " longitude REAL NOT NULL)");
        db.execSQL("CREATE INDEX station_position ON station (latitude, longitude)");
        db.execSQL("CREATE TABLE price (station_id INTEGER NOT NULL, label TEXT NOT NULL, type TEXT NOT NULL,"
                + " self INTEGER NOT NULL, price REAL NOT NULL, reported_at INTEGER NOT NULL,"
                + " PRIMARY KEY (station_id, label, self))");
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT)");
        createHours(db);
        createHistory(db);
        createLiveHistory(db);
    }

    private static void createHistory(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracked (id INTEGER PRIMARY KEY)");
        db.execSQL("CREATE TABLE history (id INTEGER, day INTEGER, type TEXT, self INTEGER, price REAL,"
                + " PRIMARY KEY(id,day,type,self)) WITHOUT ROWID");
    }

    private static void createLiveHistory(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS history_live (id INTEGER, day INTEGER, type TEXT, self INTEGER, price REAL,"
                + " PRIMARY KEY(id,day,type,self)) WITHOUT ROWID");
    }

    private static void snapshot(SQLiteDatabase db, String date) {
        if (date == null) return;
        long day = java.time.LocalDate.parse(date).toEpochDay();
        db.execSQL("INSERT OR REPLACE INTO history SELECT station_id, ?, type, self, MIN(price)"
                + " FROM price WHERE station_id IN (SELECT id FROM tracked) GROUP BY station_id,type,self",
                new Object[]{day});
        db.execSQL("DELETE FROM history WHERE day < ?", new Object[]{day - 1460});
        db.execSQL("DELETE FROM history_live WHERE day < ?", new Object[]{day - 1460});
    }

    public void track(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR IGNORE INTO tracked VALUES(?)", new Object[]{id});
            snapshot(db, meta("prices_extraction"));
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void importHistory(long id, java.util.Map<Long,List<FuelPrice>> days) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try (SQLiteStatement put = db.compileStatement("INSERT OR REPLACE INTO history VALUES(?,?,?,?,?)")) {
            for (var entry : days.entrySet()) {
                for (FuelPrice p : entry.getValue()) {
                    put.bindLong(1, id);
                    put.bindLong(2, entry.getKey());
                    put.bindString(3, p.type().name());
                    put.bindLong(4, p.self() ? 1 : 0);
                    put.bindDouble(5, p.price());
                    put.executeInsert();
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void importLiveHistory(long id, long day, FuelType type, List<FuelPrice> offers) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try (SQLiteStatement put = db.compileStatement("INSERT OR REPLACE INTO history_live VALUES(?,?,?,?,?)")) {
            db.delete("history_live", "id=? AND day=? AND type=?",
                    new String[]{Long.toString(id), Long.toString(day), type.name()});
            for (FuelPrice offer : offers) {
                put.bindLong(1, id);
                put.bindLong(2, day);
                put.bindString(3, type.name());
                put.bindLong(4, offer.self() ? 1 : 0);
                put.bindDouble(5, offer.price());
                put.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public java.util.TreeMap<Long,Double> history(long id, FuelType type, FuelMode mode) {
        var result = new java.util.TreeMap<Long,Double>();
        String service = mode == FuelMode.LOWEST ? "" : mode == FuelMode.SELF ? " AND self=1" : " AND self=0";
        String today = Long.toString(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome")).toEpochDay());
        String matching = "l.id=h.id AND l.day=h.day AND l.type=h.type AND l.self=h.self";
        // Prefer live observations today, daily snapshots for earlier dates, and live as a fallback.
        String observations = "SELECT h.* FROM history h WHERE h.id=? AND h.type=? AND NOT (h.day=? AND EXISTS"
                + " (SELECT 1 FROM history_live l WHERE " + matching + ")) UNION ALL "
                + "SELECT l.* FROM history_live l WHERE l.id=? AND l.type=? AND (l.day=? OR NOT EXISTS"
                + " (SELECT 1 FROM history h WHERE " + matching + "))";
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT day,MIN(price) FROM (" + observations + ") WHERE 1=1"
                + service + " GROUP BY day", new String[]{Long.toString(id), type.name(), today,
                Long.toString(id), type.name(), today})) {
            while (rows.moveToNext()) result.put(rows.getLong(0), rows.getDouble(1));
        }
        return result;
    }

    /** Station records fetched one by one from the MIMIT portal, for their opening hours. */
    private static void createHours(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS hours (station_id INTEGER PRIMARY KEY, fetched INTEGER NOT NULL, body TEXT NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 6) {
            createLiveHistory(db);
            return;
        }
        if (oldVersion >= 3) {
            if (oldVersion == 3) createHistory(db);
            // Older versions may have pruned rows while retaining markers that block a reimport.
            db.execSQL("DELETE FROM meta WHERE key LIKE 'history:%' OR key LIKE 'daily:%'");
            createHours(db);
            createLiveHistory(db);
            return;
        }
        db.execSQL("DROP TABLE IF EXISTS hours");
        db.execSQL("DROP TABLE IF EXISTS station");
        db.execSQL("DROP TABLE IF EXISTS price");
        db.execSQL("DROP TABLE IF EXISTS meta");
        onCreate(db);
    }

    /** Replaces every station with those {@code source} passes, and drops the prices of stations no longer listed. */
    public int replaceStations(Import source) throws IOException {
        SQLiteDatabase db = getWritableDatabase();
        int[] count = {0};
        db.beginTransaction();
        try (SQLiteStatement insert = db.compileStatement("INSERT OR REPLACE INTO station (id, operator, brand, name,"
                + " address, municipality, province, highway, latitude, longitude) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
            int previous = count(db, "station");
            db.delete("station", null, null);
            source.run(new Sink() {
                @Override public void station(Station station) {
                    insert.clearBindings();
                    insert.bindLong(1, station.id());
                    bindText(insert, 2, station.operator());
                    bindText(insert, 3, station.brand());
                    bindText(insert, 4, station.name());
                    bindText(insert, 5, station.address());
                    bindText(insert, 6, station.municipality());
                    bindText(insert, 7, station.province());
                    insert.bindLong(8, station.highway() ? 1 : 0);
                    insert.bindDouble(9, station.latitude());
                    insert.bindDouble(10, station.longitude());
                    insert.executeInsert();
                    count[0]++;
                }
                @Override public void price(FuelPrice price) {}
            });
            ImportGuard.validate("station", previous, count(db, "station"));
            int previousPrices = count(db, "price");
            db.execSQL("DELETE FROM price WHERE station_id NOT IN (SELECT id FROM station)");
            if (previousPrices >= ImportGuard.MIN_PRICES) {
                ImportGuard.validate("price", previousPrices, count(db, "price"));
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return count[0];
    }

    /**
     * Replaces every price with those {@code source} passes. Prices of unknown stations are skipped, and when a
     * file lists the same product twice the most recently reported price wins.
     */
    public int replacePrices(Import source, java.util.function.Supplier<String> extraction) throws IOException {
        SQLiteDatabase db = getWritableDatabase();
        Set<Long> stations = stationIds(db);
        int[] count = {0};
        db.beginTransaction();
        try (SQLiteStatement insert = db.compileStatement("INSERT OR REPLACE INTO price (station_id, label, type,"
                + " self, price, reported_at) SELECT ?1, ?2, ?3, ?4, ?5, ?6 WHERE NOT EXISTS (SELECT 1 FROM price"
                + " WHERE station_id = ?1 AND label = ?2 AND self = ?4 AND reported_at > ?6)")) {
            int previous = count(db, "price");
            db.delete("price", null, null);
            source.run(new Sink() {
                @Override public void station(Station station) {}
                @Override public void price(FuelPrice price) {
                    if (!stations.contains(price.stationId())) return;
                    insert.clearBindings();
                    insert.bindLong(1, price.stationId());
                    insert.bindString(2, price.label());
                    insert.bindString(3, price.type().name());
                    insert.bindLong(4, price.self() ? 1 : 0);
                    insert.bindDouble(5, price.price());
                    insert.bindLong(6, price.reportedAt());
                    insert.executeInsert();
                    count[0]++;
                }
            });
            ImportGuard.validate("price", previous, count(db, "price"));
            String date = extraction.get();
            setMeta("prices_extraction", date);
            snapshot(db, date);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return count[0];
    }

    private static Set<Long> stationIds(SQLiteDatabase db) {
        Set<Long> ids = new HashSet<>();
        try (Cursor rows = db.rawQuery("SELECT id FROM station", null)) {
            while (rows.moveToNext()) ids.add(rows.getLong(0));
        }
        return ids;
    }

    /** The number of stations within a box, such as the visible map area. */
    public int countIn(double south, double west, double north, double east) {
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM station WHERE latitude BETWEEN ? AND ?"
                + " AND longitude BETWEEN ? AND ?", new String[]{
                Double.toString(south), Double.toString(north), Double.toString(west), Double.toString(east)})) {
            return rows.moveToFirst() ? rows.getInt(0) : 0;
        }
    }

    /**
     * The stations inside a box with their lowest price for {@code type} under {@code mode}. Stations without
     * that fuel come with a NaN price. SQLite takes the bare columns of a MIN() query from the row with the minimum.
     */
    public List<MapStation> stationsIn(double south, double west, double north, double east, FuelType type,
                                       FuelMode mode) {
        return stations("s.latitude BETWEEN ? AND ? AND s.longitude BETWEEN ? AND ?", type, mode,
                Double.toString(south), Double.toString(north), Double.toString(west), Double.toString(east));
    }

    /** Stations in the national MIMIT dataset, priced like the local map. */
    public List<MapStation> nationalStations(FuelType type, FuelMode mode) {
        return stations("1", type, mode);
    }

    /** The stations with these ids, priced like {@link #stationsIn}. */
    public List<MapStation> stationsWithIds(java.util.Collection<Long> ids, FuelType type, FuelMode mode) {
        if (ids.isEmpty()) return new ArrayList<>();
        StringBuilder list = new StringBuilder();
        for (long id : ids) list.append(list.length() == 0 ? "" : ",").append(id);
        return stations("s.id IN (" + list + ")", type, mode);
    }

    /**
     * Stations whose brand, name, address or town contain every word of {@code query}, within the box when one
     * is given ({@code south, west, north, east}).
     */
    public List<MapStation> search(String query, double[] box, FuelType type, FuelMode mode) {
        List<String> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("1");
        for (String word : query.trim().split("\\s+")) {
            String bare = word.replace("%", "").replace("_", "");
            if (bare.isEmpty()) continue;
            where.append(" AND (s.brand LIKE ? OR s.name LIKE ? OR s.address LIKE ? OR s.municipality LIKE ?)");
            for (int i = 0; i < 4; i++) args.add("%" + bare + "%");
        }
        if (box != null) {
            where.append(" AND s.latitude BETWEEN ? AND ? AND s.longitude BETWEEN ? AND ?");
            for (int i : new int[]{0, 2, 1, 3}) args.add(String.valueOf(box[i]));
        }
        return stations(where.toString(), type, mode, args.toArray(new String[0]));
    }

    /** Few enough rows to fit one 2 MB cursor window even when each has opening hours of several KB. */
    private static final int PAGE = 300;

    /**
     * Reads the stations in pages by id. A cursor over all of them spans several windows and runs its query
     * again for each one; if an import commits in between, the next row may be missing and reading it throws.
     */
    private List<MapStation> stations(String where, FuelType type, FuelMode mode, String... whereArgs) {
        List<MapStation> stations = new ArrayList<>();
        long after = Long.MIN_VALUE;
        int read;
        do {
            read = addStations(stations, after, where, type, mode, whereArgs);
            if (read > 0) after = stations.get(stations.size() - 1).id();
        } while (read == PAGE);
        return stations;
    }

    /** Adds the next page of stations with an id above {@code after}; returns how many there were. */
    private int addStations(List<MapStation> stations, long after, String where, FuelType type, FuelMode mode,
                            String... whereArgs) {
        String self = switch (mode) {
            case SELF -> " AND p.self = 1";
            case ATTENDED -> " AND p.self = 0";
            case LOWEST -> "";
        };
        String[] args = new String[whereArgs.length + 1];
        args[0] = type.name();
        System.arraycopy(whereArgs, 0, args, 1, whereArgs.length);
        int before = stations.size();
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT s.id, s.latitude, s.longitude, s.brand, s.name,"
                + " s.address, s.municipality, s.highway, MIN(p.price), p.self, p.reported_at, h.body FROM station s"
                + " LEFT JOIN price p ON p.station_id = s.id AND p.type = ?" + self
                + " LEFT JOIN hours h ON h.station_id = s.id"
                + " WHERE s.id > " + after + " AND (" + where + ") GROUP BY s.id ORDER BY s.id LIMIT " + PAGE, args)) {
            long now = System.currentTimeMillis() / 1000;
            while (rows.moveToNext()) {
                boolean priced = !rows.isNull(8);
                long reported = priced ? rows.getLong(10) : 0;
                FuelPrice live = rows.isNull(11) ? null : it.fuelhere.app.providers.MimitLive.cachedOffer(
                        rows.getString(11), rows.getLong(0), type, mode, now);
                boolean useLive = live != null && live.reportedAt() >= reported;
                stations.add(new MapStation(rows.getLong(0), rows.getDouble(1), rows.getDouble(2), rows.getString(3),
                        PlainCase.of(rows.getString(4)), PlainCase.of(rows.getString(5)),
                        PlainCase.of(rows.getString(6)), rows.getInt(7) == 1,
                        useLive ? live.price() : priced ? rows.getDouble(8) : Double.NaN,
                        useLive ? live.self() : priced && rows.getInt(9) == 1,
                        useLive ? live.reportedAt() : reported));
            }
        }
        return stations.size() - before;
    }

    public Summary summary() {
        SQLiteDatabase db = getReadableDatabase();
        return new Summary(count(db, "station"), count(db, "price"), meta("stations_extraction"), meta("prices_extraction"));
    }

    private static int count(SQLiteDatabase db, String table) {
        try (Cursor rows = db.rawQuery("SELECT COUNT(*) FROM " + table, null)) {
            return rows.moveToFirst() ? rows.getInt(0) : 0;
        }
    }

    /** The brands with at least {@code minimum} stations, most stations first; "" for stations without one. */
    public List<String> mainBrands(int minimum) {
        List<String> brands = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT IFNULL(brand, ''), COUNT(*) FROM station"
                + " GROUP BY IFNULL(brand, '') HAVING COUNT(*) >= ? ORDER BY COUNT(*) DESC",
                new String[]{Integer.toString(minimum)})) {
            while (rows.moveToNext()) brands.add(rows.getString(0));
        }
        return brands;
    }

    /** A station record and when it was fetched, in epoch seconds. */
    public record StoredHours(long fetched, String body) {}

    /** The stored records of the stations in {@code ids}. */
    public java.util.Map<Long, StoredHours> hours(java.util.Collection<Long> ids) {
        java.util.Map<Long, StoredHours> found = new java.util.HashMap<>();
        if (ids.isEmpty()) return found;
        StringBuilder list = new StringBuilder();
        for (long id : ids) list.append(list.length() == 0 ? "" : ",").append(id);
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT station_id, fetched, body FROM hours"
                + " WHERE station_id IN (" + list + ")", null)) {
            while (rows.moveToNext()) found.put(rows.getLong(0), new StoredHours(rows.getLong(1), rows.getString(2)));
        }
        return found;
    }

    public void putHours(long stationId, long fetched, String body) {
        ContentValues row = new ContentValues();
        row.put("station_id", stationId);
        row.put("fetched", fetched);
        row.put("body", body);
        getWritableDatabase().insertWithOnConflict("hours", null, row, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String meta(String key) {
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT value FROM meta WHERE key = ?", new String[]{key})) {
            return rows.moveToFirst() ? rows.getString(0) : null;
        }
    }

    public void setMeta(String key, String value) {
        ContentValues row = new ContentValues();
        row.put("key", key);
        row.put("value", value);
        getWritableDatabase().insertWithOnConflict("meta", null, row, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static void bindText(SQLiteStatement statement, int index, String value) {
        if (value == null) statement.bindNull(index);
        else statement.bindString(index, value);
    }
}
