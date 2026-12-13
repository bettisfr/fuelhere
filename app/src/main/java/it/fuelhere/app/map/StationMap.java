package it.fuelhere.app.map;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import it.fuelhere.app.FuelTheme;
import it.fuelhere.app.R;
import it.fuelhere.app.ui.LivePriceText;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.OpeningHours;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.MimitHours;
import it.fuelhere.app.data.Favorites;
import it.fuelhere.app.ui.Directions;
import it.fuelhere.app.ui.HoursText;

/**
 * The Leaflet station map in a WebView. The page reports the visible area through the FuelHere bridge;
 * this queries the stations there, groups them when there are many, and sends them back to draw.
 */
public final class StationMap {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String PAGE = ORIGIN + "/map/index.html";
    private static final double[] ITALY = {42.4, 12.6};
    private static final double ITALY_ZOOM = 5.5;
    private static final double LOCAL_ZOOM = 13;
    private static final ZoneId ITALIAN_TIME = ZoneId.of("Europe/Rome");
    /** Opening hours are asked for only close to the ground, for at most this many stations in view. */
    private static final double HOURS_ZOOM = 13;
    private static final int HOURS_LIMIT = 40;

    private final Activity activity;
    private final WebView web;
    private final StationDatabase db;
    private final AtomicInteger generation = new AtomicInteger();
    private final Locale locale;
    /**
     * The portal turns away requests that come too close together (429, or 404 from a phone), so records are
     * fetched one at a time with a pause between them, and a refused one is asked again a little later.
     */
    private final ExecutorService hoursPool = Executors.newSingleThreadExecutor();
    private static final long HOURS_GAP_MS = 250;
    private static final long HOURS_BACKOFF_MS = 3_000;
    private static final long HOURS_RETRY_MS = 20_000;
    private final Set<Long> hoursPending = ConcurrentHashMap.newKeySet();
    /** When each refused station may be asked again, in milliseconds since the epoch. */
    private final java.util.Map<Long, Long> hoursRetryAt = new ConcurrentHashMap<>();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable retryHours = () -> {
        retryScheduled = false;
        reload();
    };
    private boolean retryScheduled;
    private volatile FuelType fuel;
    private volatile FuelMode mode;
    private volatile MapFilter filter;
    /** The brands offered one by one in the filters; read again after new data arrives. */
    private volatile Set<String> listedBrands;
    /** Stations with at least this many outlets are offered one by one in the brand filter. */
    public static final int LISTED_BRAND_MINIMUM = 50;
    private volatile double[] viewport;
    private boolean ready;
    private double[] location;
    private boolean centeredOnLocation;
    private double[] focus;
    /** Told when the user stars or unstars a station on the map. */
    private Runnable favoritesChanged;
    private java.util.function.Consumer<String> averageChanged;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"}) // Only the app's own page is loaded.
    public StationMap(Activity activity, WebView web, FuelType fuel, FuelMode mode, MapFilter filter) {
        this.filter = filter;
        this.activity = activity;
        this.web = web;
        this.fuel = fuel;
        this.mode = mode;
        db = StationDatabase.get(activity);
        locale = Locale.forLanguageTag(activity.getString(R.string.app_language_tag));
        web.setBackgroundColor(activity.getColor(R.color.fuel_background));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " FuelHere/"
                + activity.getString(R.string.fuel_version_name) + " (+https://github.com/bettisfr/fuelhere)");
        web.addJavascriptInterface(new Bridge(), "FuelHere");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (!"https".equals(url.getScheme()) || !"appassets.androidplatform.net".equals(url.getHost())) return null;
                String type = assetType(url.getPath());
                if (type == null) return null;
                try {
                    return new WebResourceResponse(type, "UTF-8", activity.getAssets().open(url.getPath().substring(1)));
                } catch (IOException error) {
                    return null;
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                boolean dial = "tel".equals(uri.getScheme());
                if (request.isForMainFrame() && ("https".equals(uri.getScheme()) || dial)) {
                    try {
                        activity.startActivity(new Intent(dial ? Intent.ACTION_DIAL : Intent.ACTION_VIEW, uri));
                    } catch (android.content.ActivityNotFoundException ignored) { }
                }
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (!PAGE.equals(url) || activity.isFinishing()) return;
                ready = true;
                view.evaluateJavascript("initialize(" + options() + ")", null);
            }
        });
        web.loadUrl(PAGE);
    }

    /** The served types of the map's own files; anything else under the origin is refused. */
    static String assetType(String path) {
        if (path == null || !path.startsWith("/map/") || path.contains("..") || path.indexOf('/', 5) >= 0) return null;
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        return null;
    }

    private String options() {
        try {
            JSONObject options = new JSONObject();
            options.put("dark", FuelTheme.isDark(activity));
            options.put("language", activity.getString(R.string.app_language_tag));
            options.put("dataCredit", activity.getString(R.string.map_data_credit));
            double[] center = focus != null ? focus : location != null ? location : ITALY;
            options.put("center", new JSONArray().put(center[0]).put(center[1]));
            options.put("zoom", center != ITALY ? LOCAL_ZOOM : ITALY_ZOOM);
            if (location != null) options.put("location", new JSONArray().put(location[0]).put(location[1]));
            if (location != null || focus != null) centeredOnLocation = true;
            return options.toString();
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    /** Shows the phone's position; the first fix also centers the map on it. */
    public void setLocation(double latitude, double longitude) {
        location = new double[]{latitude, longitude};
        if (!ready) return;
        boolean center = !centeredOnLocation;
        centeredOnLocation = true;
        web.evaluateJavascript("setLocation(" + latitude + "," + longitude + "," + center + ")", null);
    }

    public void setFilters(FuelType fuel, FuelMode mode, MapFilter filter) {
        this.fuel = fuel;
        this.mode = mode;
        this.filter = filter;
        reload();
    }

    /** Moves the map to a place chosen by search, or back to the phone's position. */
    public void centerOn(double latitude, double longitude) {
        centeredOnLocation = true;
        if (ready) web.evaluateJavascript("centerOn(" + latitude + "," + longitude + ")", null);
        else focus = new double[]{latitude, longitude};
    }

    /** Told the average price in view, or null when there is none, each time the map is drawn. */
    public void onAverageChanged(java.util.function.Consumer<String> listener) {
        averageChanged = listener;
    }

    public void onFavoritesChanged(Runnable listener) {
        favoritesChanged = listener;
    }

    /** Shows one station close up, for "show on map" in the lists. */
    public void showStation(double latitude, double longitude) {
        centeredOnLocation = true;
        if (ready) web.evaluateJavascript("showStation(" + latitude + "," + longitude + ")", null);
        else focus = new double[]{latitude, longitude};
    }

    /** Queries the visible area again, for example after new prices arrive. */
    public void reload() {
        listedBrands = null;
        double[] area = viewport;
        if (area != null) query(area);
    }

    public void destroy() {
        generation.incrementAndGet();
        main.removeCallbacks(retryHours);
        hoursPool.shutdownNow();
        web.destroy();
    }

    private final class Bridge {
        /** Opens the phone's maps app with directions to a station. */
        @JavascriptInterface public void directions(double latitude, double longitude, String label) {
            activity.runOnUiThread(() -> Directions.open(activity, latitude, longitude, label));
        }

        /** Stars or unstars a station; returns whether it is a favorite now. */
        @JavascriptInterface public boolean toggleFavorite(long id) {
            boolean favorite = Favorites.toggle(activity, id);
            if (favoritesChanged != null) activity.runOnUiThread(favoritesChanged);
            return favorite;
        }

        @JavascriptInterface public void history(long id, String address) {
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed()) it.fuelhere.app.ui.HistorySheet.show(activity, id, address, fuel, mode,
                        activity.getString(it.fuelhere.app.MainActivity.fuelName(fuel)));
            });
        }

        @JavascriptInterface public void checkPrice(long id, long dailyReported, int token, String selection) {
            FuelType type = fuel;
            FuelMode service = mode;
            if (!selection.equals(type.name() + "/" + service.name())) return;
            Background.IO.execute(() -> {
                String result = LivePriceText.lookup(activity, db, id, type, service, dailyReported, locale);
                String script = "showLivePrice(" + id + "," + token + "," + safe(JSONObject.quote(result)) + ")";
                activity.runOnUiThread(() -> {
                    if (!activity.isDestroyed() && !hoursPool.isShutdown()) web.evaluateJavascript(script, null);
                });
            });
        }

        @JavascriptInterface public void viewport(double south, double west, double north, double east, double zoom) {
            double[] area = {south, west, north, east, zoom};
            viewport = area;
            query(area);
        }
    }

    private void query(double[] area) {
        int request = generation.incrementAndGet();
        FuelType type = fuel;
        FuelMode prices = mode;
        MapFilter chosen = filter;
        Background.IO.execute(() -> {
            if (request != generation.get()) return;
            Set<String> listed = listedBrands;
            if (listed == null) listedBrands = listed = new java.util.HashSet<>(db.mainBrands(LISTED_BRAND_MINIMUM));
            // A margin around the view keeps stations at the edges from popping in while panning.
            double latMargin = (area[2] - area[0]) * 0.15;
            double lonMargin = (area[3] - area[1]) * 0.15;
            List<MapStation> stations = db.stationsIn(area[0] - latMargin, area[1] - lonMargin,
                    area[2] + latMargin, area[3] + lonMargin, type, prices);
            stations = chosen.keep(stations, listed, System.currentTimeMillis() / 1000);
            Payload data = json(stations, area[4], chosen, type, prices);
            activity.runOnUiThread(() -> {
                if (request == generation.get() && !activity.isDestroyed()) {
                    web.evaluateJavascript("showStations(" + data.json() + ")", null);
                    if (averageChanged != null) averageChanged.accept(data.average());
                }
            });
            fetchHours(data.missingHours(), request);
        });
    }

    /** Draws the view again once refused stations may be asked again, so their lights fill in by themselves. */
    private void scheduleRetry() {
        if (retryScheduled || activity.isDestroyed()) return;
        retryScheduled = true;
        main.postDelayed(retryHours, HOURS_RETRY_MS + 500);
    }

    /** What the page draws, and the stations in it whose opening hours should be fetched. */
    private record Payload(String json, List<Long> missingHours, String average) {}

    /** Fetches the records of {@code ids} from the portal a few at a time, updating each marker as it arrives. */
    private void fetchHours(List<Long> ids, int request) {
        for (long id : ids) {
            if (!hoursPending.add(id)) continue;
            try {
                hoursPool.execute(() -> {
                    try {
                        // The view moved on: its own query asks for what it still needs.
                        if (request != generation.get()) return;
                        String body = MimitHours.fetch(id);
                        OpeningHours hours = OpeningHours.parse(body);
                        db.putHours(id, System.currentTimeMillis() / 1000, body);
                        hoursRetryAt.remove(id);
                        String update = safe(hoursJson(hours).put("id", id).toString());
                        activity.runOnUiThread(() -> {
                            if (!activity.isDestroyed()) web.evaluateJavascript("updateHours(" + update + ")", null);
                        });
                        Thread.sleep(HOURS_GAP_MS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    } catch (Exception error) {
                        android.util.Log.w("FuelHere", "Opening hours of " + id + " failed: " + error);
                        hoursRetryAt.put(id, System.currentTimeMillis() + HOURS_RETRY_MS);
                        activity.runOnUiThread(this::scheduleRetry);
                        try {
                            Thread.sleep(HOURS_BACKOFF_MS);
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                        }
                    } finally {
                        hoursPending.remove(id);
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException closed) {
                hoursPending.remove(id);
                return;
            }
        }
    }

    /** The marker light and popup lines for a station's declared hours, right now in Italy. */
    private JSONObject hoursJson(OpeningHours hours) throws JSONException {
        ZonedDateTime now = HoursText.now();
        JSONObject item = new JSONObject();
        OpeningHours.Status status = hours.status(now);
        item.put("open", status.name().toLowerCase(Locale.ROOT));
        item.put("openText", HoursText.status(activity, status));
        String today = HoursText.today(activity, hours, now);
        if (today != null) item.put("hoursToday", today);
        if (!hours.services().isEmpty()) item.put("services", new JSONArray(hours.services()));
        if (hours.phone() != null) item.put("phone", hours.phone());
        return item;
    }

    /** JSON allows U+2028 and U+2029 inside strings; older JavaScript does not. */
    private static String safe(String json) {
        return json.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    private Payload json(List<MapStation> stations, double zoom, MapFilter chosen, FuelType type, FuelMode service) {
        double[] prices = stations.stream().filter(MapStation::priced).mapToDouble(MapStation::price).toArray();
        PlausiblePrices plausible = new PlausiblePrices(prices);
        double[] believable = plausible.filter(prices);
        PriceBands bands = new PriceBands(believable);
        double average = java.util.Arrays.stream(believable).average().orElse(Double.NaN);
        // The colors keep comparing with every station in view; the filter only hides the dearer half.
        if (chosen.belowAverage()) stations = MapFilter.belowAverage(stations, plausible::test);
        MapClusters.Result result = MapClusters.build(stations, zoom, plausible::test);
        DateTimeFormatter day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                .withZone(ZoneId.of("Europe/Rome"));
        boolean withHours = zoom >= HOURS_ZOOM && result.singles().size() <= HOURS_LIMIT;
        Map<Long, StationDatabase.StoredHours> stored = Map.of();
        if (withHours) {
            List<Long> ids = new ArrayList<>();
            for (MapStation station : result.singles()) ids.add(station.id());
            stored = db.hours(ids);
        }
        long now = System.currentTimeMillis() / 1000;
        List<Long> missing = new ArrayList<>();
        Set<Long> favorites = Favorites.all(activity);
        try {
            JSONArray singles = new JSONArray();
            for (MapStation station : result.singles()) {
                JSONObject item = new JSONObject();
                item.put("id", station.id());
                if (withHours) {
                    StationDatabase.StoredHours hours = stored.get(station.id());
                    if (hours != null) {
                        try {
                            JSONObject declared = hoursJson(OpeningHours.parse(hours.body()));
                            if (chosen.hideClosed() && "closed".equals(declared.optString("open"))) continue;
                            for (java.util.Iterator<String> keys = declared.keys(); keys.hasNext(); ) {
                                String key = keys.next();
                                item.put(key, declared.get(key));
                            }
                        } catch (JSONException broken) {
                            hours = null;
                        }
                    }
                    boolean stale = hours == null || now - hours.fetched() > MimitHours.FRESH_SECONDS;
                    Long retryAt = hoursRetryAt.get(station.id());
                    if (stale && (retryAt == null || retryAt <= System.currentTimeMillis())) missing.add(station.id());
                }
                item.put("lat", station.latitude());
                item.put("lng", station.longitude());
                String brand = Brands.name(station.brand());
                item.put("brand", brand != null ? brand : activity.getString(R.string.brand_unbranded));
                item.put("name", station.name());
                item.put("address", station.address() + ", " + station.municipality());
                item.put("highway", station.highway());
                item.put("directionsText", activity.getString(R.string.directions));
                item.put("dailyReported", station.reportedAt());
                item.put("selection", type.name() + "/" + service.name());
                item.put("unit", LivePriceText.unit(type));
                item.put("favorite", favorites.contains(station.id()));
                if (station.priced()) {
                    item.put("price", price(station.price()));
                    item.put("band", plausible.test(station.price()) ? bands.band(station.price()) : -1);
                    item.put("service", activity.getString(station.self() ? R.string.fuel_self : R.string.fuel_attended));
                    item.put("reported", activity.getString(R.string.map_reported,
                            day.format(Instant.ofEpochSecond(station.reportedAt()))));
                } else {
                    item.put("noPrice", activity.getString(R.string.map_no_price));
                }
                singles.put(item);
            }
            JSONArray clusters = new JSONArray();
            for (MapClusters.Cluster cluster : result.clusters()) {
                JSONObject item = new JSONObject();
                item.put("lat", cluster.latitude());
                item.put("lng", cluster.longitude());
                item.put("count", cluster.count());
                item.put("countText", String.format(locale, "%,d", cluster.count()));
                if (!Double.isNaN(cluster.lowest())) item.put("price", price(cluster.lowest()));
                item.put("band", bands.band(cluster.lowest()));
                clusters.put(item);
            }
            return new Payload(safe(new JSONObject().put("stations", singles).put("clusters", clusters)
                    .put("history", activity.getString(R.string.history))
                    .put("checkPrice", activity.getString(R.string.live_check))
                    .put("checking", activity.getString(R.string.live_loading))
                    .put("hideClosed", chosen.hideClosed())
                    .put("favoriteOn", activity.getString(R.string.favorite_remove))
                    .put("favoriteOff", activity.getString(R.string.favorite_add)).toString()),
                    missing, Double.isNaN(average) ? null : activity.getString(R.string.map_average, price(average)));
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    private String price(double value) {
        return String.format(locale, "%.3f", value);
    }
}
