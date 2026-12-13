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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import it.fuelhere.app.FuelTheme;
import it.fuelhere.app.R;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.net.Background;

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

    private final Activity activity;
    private final WebView web;
    private final StationDatabase db;
    private final AtomicInteger generation = new AtomicInteger();
    private final Locale locale;
    private volatile FuelType fuel;
    private volatile FuelMode mode;
    private volatile double[] viewport;
    private boolean ready;
    private double[] location;
    private boolean centeredOnLocation;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"}) // Only the app's own page is loaded.
    public StationMap(Activity activity, WebView web, FuelType fuel, FuelMode mode) {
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
                if (request.isForMainFrame() && "https".equals(uri.getScheme())) {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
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
            double[] center = location != null ? location : ITALY;
            options.put("center", new JSONArray().put(center[0]).put(center[1]));
            options.put("zoom", location != null ? LOCAL_ZOOM : ITALY_ZOOM);
            if (location != null) {
                options.put("location", new JSONArray().put(location[0]).put(location[1]));
                centeredOnLocation = true;
            }
            return options.toString();
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    /** Shows the phone's position; the first fix also centres the map on it. */
    public void setLocation(double latitude, double longitude) {
        location = new double[]{latitude, longitude};
        if (!ready) return;
        boolean center = !centeredOnLocation;
        centeredOnLocation = true;
        web.evaluateJavascript("setLocation(" + latitude + "," + longitude + "," + center + ")", null);
    }

    public void setFuel(FuelType fuel, FuelMode mode) {
        this.fuel = fuel;
        this.mode = mode;
        reload();
    }

    /** Queries the visible area again, for example after new prices arrive. */
    public void reload() {
        double[] area = viewport;
        if (area != null) query(area);
    }

    public void destroy() {
        generation.incrementAndGet();
        web.destroy();
    }

    private final class Bridge {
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
        Background.IO.execute(() -> {
            if (request != generation.get()) return;
            // A margin around the view keeps stations at the edges from popping in while panning.
            double latMargin = (area[2] - area[0]) * 0.15;
            double lonMargin = (area[3] - area[1]) * 0.15;
            List<MapStation> stations = db.stationsIn(area[0] - latMargin, area[1] - lonMargin,
                    area[2] + latMargin, area[3] + lonMargin, type, prices);
            String data = json(stations, area[4]);
            activity.runOnUiThread(() -> {
                if (request == generation.get() && !activity.isDestroyed()) {
                    web.evaluateJavascript("showStations(" + data + ")", null);
                }
            });
        });
    }

    private String json(List<MapStation> stations, double zoom) {
        double[] prices = stations.stream().filter(MapStation::priced).mapToDouble(MapStation::price).toArray();
        PlausiblePrices plausible = new PlausiblePrices(prices);
        PriceBands bands = new PriceBands(plausible.filter(prices));
        MapClusters.Result result = MapClusters.build(stations, zoom, plausible::test);
        DateTimeFormatter day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                .withZone(ZoneId.of("Europe/Rome"));
        try {
            JSONArray singles = new JSONArray();
            for (MapStation station : result.singles()) {
                JSONObject item = new JSONObject();
                item.put("lat", station.latitude());
                item.put("lng", station.longitude());
                Brands.Brand brand = Brands.of(station.brand());
                item.put("brand", brand.name() != null ? brand.name() : activity.getString(R.string.brand_unbranded));
                item.put("brandColor", brand.color());
                item.put("name", station.name());
                item.put("address", station.address() + ", " + station.municipality());
                item.put("motorway", station.motorway());
                if (station.priced()) {
                    item.put("price", price(station.price()));
                    item.put("band", plausible.test(station.price()) ? bands.band(station.price()) : -1);
                    item.put("priceLine", activity.getString(R.string.map_price_line, price(station.price()),
                            activity.getString(station.self() ? R.string.fuel_self : R.string.fuel_attended)));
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
            // JSON allows U+2028 and U+2029 inside strings; older JavaScript does not.
            return new JSONObject().put("stations", singles).put("clusters", clusters).toString()
                    .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        } catch (JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    private String price(double value) {
        return String.format(locale, "%.3f", value);
    }
}
