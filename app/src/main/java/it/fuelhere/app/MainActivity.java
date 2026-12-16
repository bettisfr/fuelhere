package it.fuelhere.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.webkit.WebView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;

import it.fuelhere.app.data.Favorites;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.PriceAge;
import it.fuelhere.app.data.OpeningHours;
import it.fuelhere.app.data.StationLists;
import it.fuelhere.app.map.Brands;
import it.fuelhere.app.map.PriceComparison;
import it.fuelhere.app.providers.MimitHours;
import it.fuelhere.app.ui.LivePriceText;
import it.fuelhere.app.ui.HistorySheet;
import it.fuelhere.app.ui.Sheet;
import it.fuelhere.app.ui.FlowLayout;
import it.fuelhere.app.ui.Directions;
import it.fuelhere.app.ui.HoursText;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.map.MapFilter;
import it.fuelhere.app.map.StationMap;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.MimitRefresh;
import it.fuelhere.app.providers.PlaceSearch;
import it.fuelhere.app.update.GitHubUpdates;

/**
 * The dashboard: the place at the top, with search and filters; the Map, Nearest, Cheapest and Favorites
 * tabs; and settings. The lists use the map's filters, and each station opens its details and directions.
 */
public final class MainActivity extends Activity {
    private static final int LOCATION_PERMISSION = 1;
    private static final int SETTINGS = 2;

    private enum Tab { MAP, NEAREST, CHEAPEST, FAVORITES }

    /** The Nearest list looks this far, the Cheapest list this far, and each shows at most LIST_SIZE. */
    private static final int LIST_SIZE = 30;

    /** The fuels offered above the map, in menu order. */
    private static final FuelType[] FUELS = {FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG, FuelType.CNG,
            FuelType.HVO, FuelType.PREMIUM_GASOLINE, FuelType.PREMIUM_DIESEL, FuelType.LNG};

    private enum LocationState { FINDING, FOUND, PERMISSION_OFF, UNAVAILABLE }

    private PhoneLocation phoneLocation;
    private TextView placeHeader;
    private LinearLayout content;
    private ScrollView scroll;
    private View mapTab;
    private View[] tabViews;
    private List<StationLists.Ranked> listRows;
    private String listAverage;
    private int listGeneration;
    private View mapPanel;
    private TextView mapStatus;
    private TextView filterLabel;
    private TextView averageLabel;
    private String nationalAverage;
    private String visibleAverage;
    private int nationalAverageRequest;
    private StationMap stationMap;
    private FuelType fuel;
    private FuelMode mode;
    private MapFilter filter;
    private Tab tab = Tab.MAP;
    private LocationState locationState = LocationState.FINDING;
    private double latitude = Double.NaN;
    private double longitude = Double.NaN;
    private String placeName;
    /** The place was chosen by search rather than found by the phone. */
    private boolean placeChosen;
    private View headerRow;
    private View searchPanel;
    private EditText searchEntry;
    private LinearLayout searchResults;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private StationDatabase.Summary data;
    private boolean dataLoading;
    private boolean dataFailed;
    private int appliedTheme;
    private int appliedLanguage;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(FuelTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FuelTheme.applySystemBars(this);
        appliedTheme = FuelTheme.preference(this);
        appliedLanguage = FuelLanguage.preference(this);
        phoneLocation = new PhoneLocation(this, Background.IO);
        setContentView(R.layout.main_dashboard);
        placeHeader = findViewById(R.id.place_header);
        content = findViewById(R.id.dashboard_content);
        scroll = findViewById(R.id.dashboard_scroll);
        mapTab = findViewById(R.id.tab_map);
        tabViews = new View[]{mapTab, findViewById(R.id.tab_nearest), findViewById(R.id.tab_cheapest),
                findViewById(R.id.tab_favorites)};
        mapPanel = findViewById(R.id.map_panel);
        mapStatus = findViewById(R.id.map_status);
        filterLabel = findViewById(R.id.filter_label);
        SharedPreferences choices = getPreferences(MODE_PRIVATE);
        fuel = enumValue(FuelType.class, choices.getString("fuel", null), FuelType.GASOLINE);
        mode = enumValue(FuelMode.class, choices.getString("mode", null), FuelMode.LOWEST);
        filter = MapFilter.decode(choices.getString("filter", null));
        filterLabel.setOnClickListener(view -> chooseFilters());
        findViewById(R.id.active_filters).setOnClickListener(view -> chooseFilters());
        findViewById(R.id.open_filters).setOnClickListener(view -> chooseFilters());
        // Downloads the stations and prices again, even when they were checked a moment ago.
        findViewById(R.id.refresh_data).setOnClickListener(view -> loadData(true));
        mapStatus.setOnClickListener(view -> {
            if (dataFailed) loadData(true);
        });
        stationMap = new StationMap(this, (WebView) findViewById(R.id.map_web), fuel, mode, filter);
        placeHeader.setOnClickListener(view -> openSearch());
        findViewById(R.id.locate_me).setOnClickListener(view -> currentLocation(true));
        setUpSearch();
        findViewById(R.id.open_settings).setOnClickListener(view ->
                startActivityForResult(new Intent(this, SettingsActivity.class), SETTINGS));
        for (Tab each : Tab.values()) tabViews[each.ordinal()].setOnClickListener(view -> selectTab(each));
        stationMap.onFavoritesChanged(this::refreshList);
        stationMap.onLoadingChanged(loading -> {
            foreignPricesLoading = loading;
            updateMapProgress();
        });
        averageLabel = findViewById(R.id.average_label);
        stationMap.onVisibleAverageChanged(text -> {
            visibleAverage = text;
            renderMapAverages();
        });

        if (state != null) {
            tab = Tab.values()[state.getInt("tab", 0)];
            latitude = state.getDouble("latitude", Double.NaN);
            longitude = state.getDouble("longitude", Double.NaN);
            placeName = state.getString("place");
            placeChosen = state.getBoolean("placeChosen");
        }
        if (Double.isNaN(latitude)) {
            SharedPreferences prefs = getPreferences(MODE_PRIVATE);
            // Start where the phone was last time, already close up; the new fix then moves the map.
            if (prefs.contains("lastLatitude")) {
                latitude = Double.longBitsToDouble(prefs.getLong("lastLatitude", 0));
                longitude = Double.longBitsToDouble(prefs.getLong("lastLongitude", 0));
                placeName = prefs.getString("lastPlace", null);
                locationState = LocationState.FOUND;
                stationMap.setLocation(latitude, longitude);
            }
            currentLocation(!prefs.getBoolean("askedForLocation", false));
        } else {
            locationState = LocationState.FOUND;
            if (placeChosen) stationMap.centerOn(latitude, longitude);
            else stationMap.setLocation(latitude, longitude);
            render();
        }
        loadData(false);
        if (getResources().getBoolean(R.bool.check_for_release_updates)) GitHubUpdates.checkAutomatically(this);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab.ordinal());
        if (locationState == LocationState.FOUND) {
            state.putDouble("latitude", latitude);
            state.putDouble("longitude", longitude);
            state.putString("place", placeName);
            state.putBoolean("placeChosen", placeChosen);
        }
    }

    @Override protected void onDestroy() {
        phoneLocation.cancel();
        stationMap.destroy();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation") // Activity results without AndroidX.
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SETTINGS) return;
        if (appliedTheme != FuelTheme.preference(this) || appliedLanguage != FuelLanguage.preference(this)) recreate();
        else {
            // The map style, the grouping or the list radii may have changed.
            stationMap.applyMapStyle();
            stationMap.reload();
            refreshList();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == LOCATION_PERMISSION) currentLocation(false);
    }

    /** Keeps the phone's last position and its name, so the next start opens the map there. */
    private void rememberLocation() {
        getPreferences(MODE_PRIVATE).edit()
                .putLong("lastLatitude", Double.doubleToRawLongBits(latitude))
                .putLong("lastLongitude", Double.doubleToRawLongBits(longitude))
                .putString("lastPlace", placeName).apply();
    }

    private void currentLocation(boolean askPermission) {
        phoneLocation.cancel();
        if (!phoneLocation.hasPermission()) {
            if (askPermission) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("askedForLocation", true).apply();
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION);
            } else {
                locationState = LocationState.PERMISSION_OFF;
                render();
            }
            return;
        }
        // With a position already shown, keep it while the new fix comes.
        if (locationState != LocationState.FOUND) locationState = LocationState.FINDING;
        render();
        phoneLocation.request(fix -> {
            latitude = fix.latitude();
            longitude = fix.longitude();
            placeName = null;
            placeChosen = false;
            locationState = LocationState.FOUND;
            stationMap.setLocation(latitude, longitude);
            stationMap.centerOn(latitude, longitude);
            rememberLocation();
            render();
            refreshList();
            phoneLocation.resolve(latitude, longitude, appLocale(), place -> {
                placeName = place.name();
                rememberLocation();
                render();
            });
        }, () -> {
            if (locationState != LocationState.FOUND) locationState = LocationState.UNAVAILABLE;
            render();
        });
    }

    private void setUpSearch() {
        headerRow = findViewById(R.id.header_row);
        searchPanel = findViewById(R.id.search_panel);
        searchEntry = findViewById(R.id.search_entry);
        searchResults = findViewById(R.id.search_results);
        View clear = findViewById(R.id.search_clear);
        View current = findViewById(R.id.search_current);
        findViewById(R.id.search_back).setOnClickListener(view -> closeSearch());
        clear.setOnClickListener(view -> searchEntry.setText(""));
        current.setOnClickListener(view -> {
            closeSearch();
            currentLocation(true);
        });
        searchEntry.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                String query = text.toString().trim();
                clear.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                current.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                searchResults.removeAllViews();
                if (query.length() < 2) return;
                pendingSearch = () -> searchPlaces(query);
                main.postDelayed(pendingSearch, 300);
            }
        });
        searchEntry.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            if (pendingSearch != null) main.removeCallbacks(pendingSearch);
            String query = searchEntry.getText().toString().trim();
            if (query.length() >= 2) searchPlaces(query);
            return true;
        });
    }

    private void openSearch() {
        headerRow.setVisibility(View.GONE);
        searchPanel.setVisibility(View.VISIBLE);
        searchEntry.setText("");
        searchEntry.requestFocus();
        searchEntry.post(() -> getSystemService(InputMethodManager.class)
                .showSoftInput(searchEntry, InputMethodManager.SHOW_IMPLICIT));
    }

    private void closeSearch() {
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(searchEntry.getWindowToken(), 0);
        searchPanel.setVisibility(View.GONE);
        headerRow.setVisibility(View.VISIBLE);
    }

    @SuppressWarnings("deprecation") // Back handling without AndroidX; the panel is part of this activity.
    @Override public void onBackPressed() {
        if (searchPanel.getVisibility() == View.VISIBLE) closeSearch();
        else super.onBackPressed();
    }

    private void searchPlaces(String query) {
        searchResults.removeAllViews();
        searchResults.addView(searchRow(getString(R.string.searching), null, 0));
        String language = appLocale().getLanguage();
        double fromLatitude = latitude, fromLongitude = longitude;
        FuelType searchFuel = fuel;
        FuelMode searchMode = mode;
        Background.IO.execute(() -> {
            // Stations by brand, name or address: around the place shown when there is one, else anywhere.
            boolean located = !Double.isNaN(fromLatitude);
            double[] box = located ? new double[]{fromLatitude - 0.6, fromLongitude - 0.8,
                    fromLatitude + 0.6, fromLongitude + 0.8} : null;
            List<StationLists.Ranked> stations = new java.util.ArrayList<>();
            for (MapStation station : StationDatabase.get(this).search(query, box, searchFuel, searchMode)) {
                stations.add(new StationLists.Ranked(station, located ? StationLists.km(fromLatitude, fromLongitude,
                        station.latitude(), station.longitude()) : Double.NaN));
            }
            if (located) stations.sort(java.util.Comparator.comparingDouble(StationLists.Ranked::km));
            List<StationLists.Ranked> nearestFound = stations.subList(0, Math.min(5, stations.size()));
            List<PlaceSearch.Place> places;
            try {
                places = PlaceSearch.search(query, language);
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Place search failed", error);
                places = null;
            }
            List<PlaceSearch.Place> found = places;
            runOnUiThread(() -> {
                if (isDestroyed() || !query.equals(searchEntry.getText().toString().trim())) return;
                searchResults.removeAllViews();
                if (!nearestFound.isEmpty()) {
                    searchResults.addView(searchRow(getString(R.string.search_stations), null, 0));
                    for (StationLists.Ranked ranked : nearestFound) {
                        MapStation station = ranked.station();
                        String brand = Brands.name(station.brand());
                        String detail = getString(R.string.station_address_line, station.address(), station.municipality())
                                + (Double.isNaN(ranked.km()) ? "" : " · " + distance(ranked.km()));
                        TextView row = searchRow(brand != null ? brand : getString(R.string.brands_unbranded), detail,
                                R.drawable.ic_place);
                        row.setOnClickListener(view -> {
                            closeSearch();
                            showDetails(ranked);
                        });
                        searchResults.addView(row);
                    }
                    if (found != null && !found.isEmpty()) {
                        searchResults.addView(searchRow(getString(R.string.search_places), null, 0));
                    }
                }
                if (found == null) {
                    searchResults.addView(searchRow(getString(R.string.search_unavailable), null, 0));
                } else if (found.isEmpty()) {
                    searchResults.addView(searchRow(getString(R.string.no_places_found), null, 0));
                }
                if (found != null) for (PlaceSearch.Place place : found) {
                    TextView row = searchRow(place.name(), place.detail(), R.drawable.ic_place);
                    row.setOnClickListener(view -> choosePlace(place));
                    searchResults.addView(row);
                }
            });
        });
    }

    private TextView searchRow(String title, String detail, int icon) {
        TextView row = new TextView(this, null, 0, R.style.FuelText_SearchRow);
        SpannableStringBuilder text = new SpannableStringBuilder(title);
        if (detail != null && !detail.isEmpty()) {
            int start = text.length() + 1;
            text.append('\n').append(detail);
            text.setSpan(new ForegroundColorSpan(getColor(R.color.fuel_muted)), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.RelativeSizeSpan(0.85f), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        row.setText(text);
        row.setFocusable(icon != 0);
        if (icon == 0) row.setBackground(null);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        return row;
    }

    /** Shows the stations around a place found by search; the phone's position stays on the map. */
    private void choosePlace(PlaceSearch.Place place) {
        phoneLocation.cancel();
        closeSearch();
        latitude = place.latitude();
        longitude = place.longitude();
        placeName = place.name();
        placeChosen = true;
        locationState = LocationState.FOUND;
        stationMap.centerOn(latitude, longitude);
        render();
        refreshList();
    }

    /**
     * Shows the stations already on the phone at once, then brings them up to date in the background,
     * downloading only files MIMIT changed; a note at the bottom of the map tells how that went.
     */
    private void loadData(boolean force) {
        if (dataLoading) return;
        dataLoading = true;
        dataFailed = false;
        render();
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            StationDatabase.Summary stored = db.summary();
            boolean haveData = stored.stations() > 0;
            boolean check = force || MimitRefresh.due(db);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (haveData) {
                    data = stored;
                    refreshNationalAverage();
                    stationMap.reload();
                    refreshList();
                }
                if (check && haveData) showNote(getString(R.string.data_updating), 0);
                render();
            });
            if (!check) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    dataLoading = false;
                    render();
                });
                return;
            }
            StationDatabase.Summary summary;
            boolean failed = false;
            try {
                summary = MimitRefresh.refresh(db, force);
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "MIMIT refresh failed", error);
                failed = true;
                summary = db.summary();
                if (summary.stations() == 0) summary = null;
            }
            StationDatabase.Summary result = summary;
            boolean refreshFailed = failed;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                dataLoading = false;
                dataFailed = result == null;
                boolean changed = result != null && !result.equals(stored);
                data = result;
                if (changed) {
                    refreshNationalAverage();
                    stationMap.reload();
                    refreshList();
                }
                if (result != null && haveData) {
                    String day = pricesDay(result);
                    showNote(getString(refreshFailed ? R.string.data_update_failed : R.string.data_updated, day),
                            NOTE_MS);
                }
                render();
            });
        });
    }

    private static final long NOTE_MS = 2500;
    private String note;
    private final Runnable hideNote = () -> {
        note = null;
        render();
    };

    /** A short note over the map, such as "Updating prices…"; it stays until replaced when {@code ms} is 0. */
    private void showNote(String text, long ms) {
        main.removeCallbacks(hideNote);
        note = text;
        if (ms > 0) main.postDelayed(hideNote, ms);
    }

    private String pricesDay(StationDatabase.Summary summary) {
        return summary.pricesExtraction() == null ? "–" : LocalDate.parse(summary.pricesExtraction())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(appLocale()));
    }

    private String dataText() {
        if (dataLoading && data == null) return getString(R.string.data_loading);
        if (dataFailed || data == null) return getString(R.string.data_failed);
        Locale locale = appLocale();
        String date = data.pricesExtraction() == null ? "–" : LocalDate.parse(data.pricesExtraction())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale));
        String text = getString(R.string.data_summary, date, String.format(locale, "%,d", data.stations()),
                String.format(locale, "%,d", data.prices()));
        return text;
    }

    /** The filters dialog: fuel, service, roads, prices, opening hours and brands, applied together. */
    private void chooseFilters() {
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            List<String> brands = db.mainBrands(StationMap.LISTED_BRAND_MINIMUM);
            runOnUiThread(() -> {
                if (!isDestroyed()) showFilters(brands);
            });
        });
    }

    private void showFilters(List<String> listedBrands) {
        Sheet sheet = new Sheet(this, getString(R.string.filters_title));
        FuelType[] chosenFuel = {fuel};
        FuelMode[] chosenMode = {mode};
        MapFilter.Roads[] chosenRoads = {filter.roads()};
        boolean[] switches = {filter.belowAverage(), filter.recentOnly(), filter.hideClosed()};
        java.util.Set<String> chosenBrands = new java.util.LinkedHashSet<>(filter.brands());
        chosenBrands.retainAll(brandKeys(listedBrands));

        sheet.section(R.string.fuel_choice_title);
        single(sheet, FUELS, chosenFuel, each -> getString(fuelName(each)));
        sheet.section(R.string.mode_choice_title);
        single(sheet, FuelMode.values(), chosenMode, each -> getString(modeName(each)));
        sheet.section(R.string.roads_title);
        int[] roadNames = {R.string.roads_all, R.string.roads_no_highways, R.string.roads_highways_only};
        single(sheet, MapFilter.Roads.values(), chosenRoads, each -> getString(roadNames[each.ordinal()]));

        sheet.section(R.string.price_title);
        FlowLayout prices = sheet.chips();
        toggle(sheet, prices, R.string.filter_below_average, switches, 0);
        toggle(sheet, prices, R.string.filter_recent, switches, 1);
        sheet.section(R.string.hours_title);
        toggle(sheet, sheet.chips(), R.string.filter_hide_closed, switches, 2);

        sheet.section(R.string.brands_title);
        FlowLayout brands = sheet.chips();
        TextView all = sheet.chip(brands, getString(R.string.brands_all), chosenBrands.isEmpty(), null);
        List<TextView> brandChips = new java.util.ArrayList<>();
        for (String key : brandKeys(listedBrands)) {
            TextView chip = sheet.chip(brands, brandLabel(key), chosenBrands.contains(key), view -> {
                if (!chosenBrands.remove(key)) chosenBrands.add(key);
                view.setSelected(chosenBrands.contains(key));
                all.setSelected(chosenBrands.isEmpty());
            });
            brandChips.add(chip);
        }
        all.setOnClickListener(view -> {
            chosenBrands.clear();
            for (TextView chip : brandChips) chip.setSelected(false);
            all.setSelected(true);
        });

        sheet.button(getString(R.string.filters_reset), false, 1, () -> {
            sheet.dismiss();
            mode = FuelMode.LOWEST;
            filter = MapFilter.NONE;
            applyFilters();
        });
        sheet.button(getString(R.string.filters_apply), true, 1, () -> {
            sheet.dismiss();
            fuel = chosenFuel[0];
            mode = chosenMode[0];
            filter = new MapFilter(chosenRoads[0], switches[0], switches[1], chosenBrands, switches[2]);
            applyFilters();
        });
        sheet.show();
    }

    /** Chips of which exactly one is chosen, kept in {@code chosen[0]}. */
    private <T> void single(Sheet sheet, T[] values, T[] chosen, java.util.function.Function<T, String> label) {
        FlowLayout row = sheet.chips();
        List<TextView> chips = new java.util.ArrayList<>();
        for (T value : values) {
            chips.add(sheet.chip(row, label.apply(value), value == chosen[0], view -> {
                chosen[0] = value;
                for (TextView chip : chips) chip.setSelected(chip == view);
            }));
        }
    }

    /** A chip that switches {@code switches[index]} on and off. */
    private void toggle(Sheet sheet, FlowLayout row, int label, boolean[] switches, int index) {
        sheet.chip(row, getString(label), switches[index], view -> {
            switches[index] = !switches[index];
            view.setSelected(switches[index]);
        });
    }

    /** The keys the brand choice offers: the listed brands and the rest together. */
    private static java.util.Set<String> brandKeys(List<String> listedBrands) {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>(listedBrands);
        keys.add(MapFilter.OTHER_BRANDS);
        return keys;
    }

    private String brandLabel(String key) {
        if (key.equals(MapFilter.OTHER_BRANDS)) return getString(R.string.brands_other);
        String name = it.fuelhere.app.map.Brands.name(key);
        return name != null ? name : getString(R.string.brands_unbranded);
    }

    private void refreshNationalAverage() {
        int request = ++nationalAverageRequest;
        FuelType type = fuel;
        FuelMode service = mode;
        Background.IO.execute(() -> {
            List<MapStation> stations = StationDatabase.get(this).nationalStations(type, service);
            double average = new PriceComparison(stations, java.util.Map.of(),
                    System.currentTimeMillis() / 1000).average("EUR");
            runOnUiThread(() -> {
                if (isDestroyed() || request != nationalAverageRequest) return;
                nationalAverage = Double.isFinite(average)
                        ? getString(R.string.map_national_average, String.format(appLocale(), "%.3f", average),
                                LivePriceText.unit(type))
                        : null;
                renderMapAverages();
            });
        });
    }

    private void renderMapAverages() {
        String text = nationalAverage == null ? visibleAverage : visibleAverage == null ? nationalAverage
                : getString(R.string.map_average_pair, nationalAverage, visibleAverage);
        averageLabel.setText(text);
        averageLabel.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    private void applyFilters() {
        getPreferences(MODE_PRIVATE).edit().putString("fuel", fuel.name()).putString("mode", mode.name())
                .putString("filter", filter.encode()).apply();
        stationMap.setFilters(fuel, mode, filter);
        listRows = null;
        listAverage = null;
        refreshList();
        nationalAverage = null;
        visibleAverage = null;
        renderMapAverages();
        refreshNationalAverage();
        render();
    }

    /** Each fuel's color on the map's fuel chip, distinct at a glance. */
    public static int fuelColor(FuelType type) {
        return switch (type) {
            case GASOLINE -> 0xff2fa65a;
            case PREMIUM_GASOLINE -> 0xff1f7a43;
            case DIESEL -> 0xffe0a020;
            case PREMIUM_DIESEL -> 0xffc07a10;
            case HVO -> 0xff7aa83a;
            case LPG -> 0xff2f80d0;
            case CNG -> 0xff3aa8b8;
            case LNG, OTHER -> 0xff7a6ad0;
        };
    }

    public static int fuelName(FuelType type) {
        return switch (type) {
            case GASOLINE -> R.string.fuel_gasoline;
            case PREMIUM_GASOLINE -> R.string.fuel_premium_gasoline;
            case DIESEL -> R.string.fuel_diesel;
            case PREMIUM_DIESEL -> R.string.fuel_premium_diesel;
            case HVO -> R.string.fuel_hvo;
            case LPG -> R.string.fuel_lpg;
            case CNG -> R.string.fuel_cng;
            case LNG, OTHER -> R.string.fuel_lng;
        };
    }

    static int modeName(FuelMode mode) {
        return switch (mode) {
            case LOWEST -> R.string.mode_any;
            case SELF -> R.string.mode_self_only;
            case ATTENDED -> R.string.mode_full_only;
        };
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String name, E fallback) {
        if (name == null) return fallback;
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException error) {
            return fallback;
        }
    }

    private void selectTab(Tab selected) {
        if (tab == selected) return;
        tab = selected;
        listRows = null;
        refreshList();
        render();
        scroll.scrollTo(0, 0);
    }

    private void render() {
        View refresh = findViewById(R.id.refresh_data);
        refresh.setEnabled(!dataLoading);
        refresh.setAlpha(dataLoading ? 0.4f : 1f);
        for (Tab each : Tab.values()) tabViews[each.ordinal()].setSelected(tab == each);
        placeHeader.setText(placeName != null ? placeName : getString(R.string.current_location));
        placeHeader.setCompoundDrawablesRelativeWithIntrinsicBounds(
                placeChosen ? R.drawable.ic_place : R.drawable.ic_current_location, 0, R.drawable.ic_search, 0);
        boolean onMap = tab == Tab.MAP;
        mapPanel.setVisibility(onMap ? View.VISIBLE : View.GONE);
        scroll.setVisibility(onMap ? View.GONE : View.VISIBLE);
        if (!onMap) renderList();
        findViewById(R.id.active_filters).setVisibility(
                filter.active() > 0 || mode != FuelMode.LOWEST ? View.VISIBLE : View.GONE);
        filterLabel.setText(fuelName(fuel));
        filterLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_pump, 0, 0, 0);
        filterLabel.setCompoundDrawablePadding(Math.round(6 * getResources().getDisplayMetrics().density));
        filterLabel.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(fuelColor(fuel)));
        String status = null;
        if (data == null && dataFailed) status = getString(R.string.data_failed) + " " + getString(R.string.retry);
        else if (data == null && dataLoading) status = getString(R.string.data_loading);
        else if (note != null) status = note;
        mapStatus.setVisibility(status != null ? View.VISIBLE : View.GONE);
        if (status != null) mapStatus.setText(status);
        updateMapProgress();
    }

    private boolean foreignPricesLoading;

    private void updateMapProgress() {
        findViewById(R.id.map_download_progress).setVisibility(
                dataLoading || foreignPricesLoading ? View.VISIBLE : View.GONE);
    }

    /** The Nearest, Cheapest or Favorites list, with the filters in use and the data's date at the end. */
    private void renderList() {
        content.removeAllViews();
        boolean needsPlace = tab != Tab.FAVORITES;
        String place = placeName != null ? placeName : getString(R.string.current_location);
        if (needsPlace && locationState != LocationState.FOUND) {
            boolean retry = locationState == LocationState.PERMISSION_OFF || locationState == LocationState.UNAVAILABLE;
            addCard(getString(tab == Tab.NEAREST ? R.string.tab_nearest : R.string.tab_cheapest),
                    locationState == LocationState.FINDING ? getString(R.string.finding_location)
                            : getString(R.string.list_needs_place), retry ? () -> currentLocation(true) : null);
        } else {
            String heading = getString(tabName(tab));
            String filters = getString(R.string.filter_label, getString(fuelName(fuel)), getString(modeName(mode)));
            if (filter.active() > 0) filters = getString(R.string.filter_label_more, filters, filter.active());
            String detail = needsPlace ? getString(R.string.list_within, String.format(appLocale(), "%.0f",
                    (double) listRadius(tab)), place) + "\n" + filters : filters;
            if (listAverage != null) detail += " · " + listAverage;
            addCard(heading, detail, null);
            if (tab == Tab.FAVORITES && Favorites.order(this) == Favorites.Order.CUSTOM
                    && Favorites.all(this).size() > 1) {
                TextView reorder = new TextView(this, null, 0, R.style.FuelText_OutlinedButton);
                reorder.setText(R.string.favorites_reorder);
                reorder.setOnClickListener(v -> openFavoriteOrder());
                content.addView(reorder, new LinearLayout.LayoutParams(-1, -2));
            }
            if (listRows == null) {
                addMuted(getString(R.string.list_loading));
            } else if (listRows.isEmpty()) {
                addMuted(getString(tab == Tab.FAVORITES && Favorites.all(this).isEmpty()
                        ? R.string.favorites_empty : R.string.list_empty));
            } else {
                for (StationLists.Ranked row : listRows) content.addView(stationRow(row));
            }
        }
        addMuted(dataText());
    }

    private void openFavoriteOrder() {
        var ids = Favorites.orderedIds(this);
        FuelType type = fuel;
        FuelMode service = mode;
        Background.IO.execute(() -> {
            var stations = StationDatabase.get(this).stationsWithIds(ids, type, service);
            var byId = new java.util.HashMap<Long, MapStation>();
            for (MapStation station : stations) byId.put(station.id(), station);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || tab != Tab.FAVORITES) return;
                Sheet sheet = new Sheet(this, getString(R.string.favorites_reorder));
                drawFavoriteOrder(sheet, byId);
                sheet.show();
            });
        });
    }

    private void drawFavoriteOrder(Sheet sheet, java.util.Map<Long, MapStation> stations) {
        var ids = Favorites.orderedIds(this);
        LinearLayout body = sheet.body();
        body.removeAllViews();
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.get(i);
            MapStation station = stations.get(id);
            if (station == null) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this, null, 0, R.style.FuelText_Subhead);
            String brand = Brands.name(station.brand());
            label.setText((brand == null ? getString(R.string.brands_unbranded) : brand)
                    + "\n" + getString(R.string.station_address_line, station.address(), station.municipality()));
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            favoriteMoveButton(row, sheet, stations, id, -1, i > 0);
            favoriteMoveButton(row, sheet, stations, id, 1, i + 1 < ids.size());
            body.addView(row);
        }
    }

    private void favoriteMoveButton(LinearLayout row, Sheet sheet, java.util.Map<Long, MapStation> stations,
                                    long id, int step, boolean enabled) {
        TextView button = new TextView(this, null, 0, R.style.FuelText_Button);
        button.setText(step < 0 ? "↑" : "↓");
        button.setTextSize(20);
        button.setContentDescription(getString(step < 0 ? R.string.favorites_move_up : R.string.favorites_move_down));
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.35f);
        button.setOnClickListener(v -> {
            Favorites.move(this, id, step);
            drawFavoriteOrder(sheet, stations);
            refreshList();
        });
        row.addView(button, new LinearLayout.LayoutParams(sheet.dp(48), sheet.dp(48)));
    }

    private void addMuted(String text) {
        TextView line = new TextView(this, null, 0, R.style.FuelText_Body_Muted);
        line.setText(text);
        int padding = Math.round(8 * getResources().getDisplayMetrics().density);
        line.setPadding(padding, padding, padding, padding * 2);
        content.addView(line);
    }

    /** The radius of the Nearest or Cheapest list, from the settings. */
    private int listRadius(Tab list) {
        return list == Tab.NEAREST ? it.fuelhere.app.data.ListRadius.nearest(this)
                : it.fuelhere.app.data.ListRadius.cheapest(this);
    }

    private static int tabName(Tab tab) {
        return switch (tab) {
            case MAP -> R.string.tab_map;
            case NEAREST -> R.string.tab_nearest;
            case CHEAPEST -> R.string.tab_cheapest;
            case FAVORITES -> R.string.tab_favorites;
        };
    }

    private View stationRow(StationLists.Ranked row) {
        MapStation station = row.station();
        View view = getLayoutInflater().inflate(R.layout.station_row, content, false);
        Locale locale = appLocale();
        ((TextView) view.findViewById(R.id.row_price)).setText(station.priced()
                ? String.format(locale, "%.3f", station.price()) : "–");
        ((TextView) view.findViewById(R.id.row_service)).setText(station.priced()
                ? getString(station.self() ? R.string.fuel_self : R.string.fuel_attended) : "");
        String brand = Brands.name(station.brand());
        boolean favorite = Favorites.contains(this, station.id());
        String label = brand != null ? brand : getString(R.string.brands_unbranded);
        ((TextView) view.findViewById(R.id.row_brand)).setText(favorite ? getString(R.string.favorite_brand, label) : label);
        ((TextView) view.findViewById(R.id.row_address)).setText(
                getString(R.string.station_address_line, station.address(), station.municipality()));
        ((TextView) view.findViewById(R.id.row_distance)).setText(Double.isNaN(row.km()) ? "" : distance(row.km()));
        TextView age = view.findViewById(R.id.row_age);
        if (station.priced() && station.reportedAt() > 0) {
            long days = PriceAge.days(station.reportedAt(), System.currentTimeMillis() / 1000);
            age.setText(days <= 0 ? getString(R.string.price_age_today) : days == 1
                    ? getString(R.string.price_age_yesterday) : getString(R.string.price_age_days, (int) days));
            // Older than a few days: the price may have changed since.
            if (days > PriceAge.FRESH_DAYS) age.setTextColor(getColor(R.color.fuel_warning));
        }
        view.setOnClickListener(clicked -> showDetails(row));
        return view;
    }

    private String distance(double km) {
        if (km < 1) return getString(R.string.distance_m, (int) Math.round(km * 1000 / 10) * 10);
        return getString(R.string.distance_km, String.format(appLocale(), km < 10 ? "%.1f" : "%.0f", km));
    }

    /** Reads the open list again in the background: after a move, a new filter, new data or a new star. */
    private void refreshList() {
        if (tab == Tab.MAP) return;
        int request = ++listGeneration;
        Tab which = tab;
        boolean located = locationState == LocationState.FOUND;
        double lat = latitude;
        double lon = longitude;
        FuelType type = fuel;
        FuelMode prices = mode;
        MapFilter chosen = filter;
        List<Long> starred = Favorites.orderedIds(this);
        Favorites.Order favoriteOrder = Favorites.order(this);
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            List<StationLists.Ranked> rows;
            String average = null;
            if (which == Tab.FAVORITES) {
                List<MapStation> stations = matchingListStations(db.stationsWithIds(starred, type, prices), db, chosen);
                if (chosen.belowAverage()) {
                    PriceComparison comparison = new PriceComparison(stations, java.util.Map.of(),
                            System.currentTimeMillis() / 1000);
                    stations = stations.stream().filter(comparison::belowAverage)
                            .collect(java.util.stream.Collectors.toList());
                }
                if (located) {
                    rows = StationLists.byDistance(stations, lat, lon);
                } else {
                    rows = new java.util.ArrayList<>();
                    for (MapStation station : stations) rows.add(new StationLists.Ranked(station, Double.NaN));
                }
                var positions = new java.util.HashMap<Long, Integer>();
                for (int i = 0; i < starred.size(); i++) positions.put(starred.get(i), i);
                java.util.Comparator<StationLists.Ranked> manual = java.util.Comparator.comparingInt(
                        row -> positions.get(row.station().id()));
                switch (favoriteOrder) {
                    case CUSTOM -> rows.sort(manual);
                    case PRICE -> rows.sort(java.util.Comparator
                            .comparingDouble((StationLists.Ranked row) -> row.station().price())
                            .thenComparingDouble(StationLists.Ranked::km).thenComparing(manual));
                    case DISTANCE -> rows.sort(java.util.Comparator.comparingDouble(StationLists.Ranked::km)
                            .thenComparing(manual));
                }
            } else if (!located) {
                rows = List.of();
            } else {
                double km = listRadius(which);
                double dLat = km / 111.2;
                double dLon = dLat / Math.cos(Math.toRadians(lat));
                List<MapStation> stations = db.stationsIn(lat - dLat, lon - dLon, lat + dLat, lon + dLon, type, prices);
                long now = System.currentTimeMillis() / 1000;
                stations = matchingListStations(stations, db, chosen);
                PriceComparison comparison = new PriceComparison(stations, java.util.Map.of(), now);
                double mean = comparison.average("EUR");
                if (!Double.isNaN(mean)) average = getString(R.string.map_average, String.format(appLocale(), "%.3f", mean));
                if (chosen.belowAverage()) {
                    stations = stations.stream().filter(comparison::belowAverage)
                            .collect(java.util.stream.Collectors.toList());
                }
                if (which == Tab.NEAREST) {
                    rows = StationLists.nearest(stations, lat, lon, km, LIST_SIZE);
                } else {
                    List<MapStation> comparable = stations.stream().filter(comparison::eligible)
                            .collect(java.util.stream.Collectors.toList());
                    rows = StationLists.cheapest(comparable, lat, lon, km, LIST_SIZE, price -> true);
                }
            }
            List<StationLists.Ranked> result = rows;
            String resultAverage = average;
            runOnUiThread(() -> {
                if (isDestroyed() || request != listGeneration) return;
                listRows = result;
                listAverage = resultAverage;
                render();
            });
        });
    }

    private List<MapStation> matchingListStations(List<MapStation> stations, StationDatabase db, MapFilter chosen) {
        java.util.Set<String> listed = new java.util.HashSet<>(db.mainBrands(StationMap.LISTED_BRAND_MINIMUM));
        return chosen.keep(stations, listed, System.currentTimeMillis() / 1000).stream()
                .filter(MapStation::priced).collect(java.util.stream.Collectors.toList());
    }

    /** A station's details: price, address, declared hours and services, directions, map and star. */
    private void showDetails(StationLists.Ranked row) {
        MapStation station = row.station();
        String brand = Brands.name(station.brand());
        String title = brand != null ? brand : getString(R.string.brands_unbranded);
        Sheet sheet = new Sheet(this, title);
        LinearLayout body = sheet.body();
        Locale locale = appLocale();
        String place = station.address() + ", " + station.municipality();
        if (station.name() != null && !station.name().isBlank()) detail(body, station.name(), R.style.FuelText_Subhead, 2);
        detail(body, place, R.style.FuelText_Body_Muted, 14);

        // The price, large, with its service and age beside it.
        LinearLayout price = new LinearLayout(this);
        price.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView value = new TextView(this, null, 0, R.style.FuelText_SheetTitle);
        value.setTextSize(30);
        value.setTextColor(getColor(R.color.fuel_accent));
        value.setText(station.priced() ? String.format(locale, "%.3f %s", station.price(),
                LivePriceText.unit(fuel)) : "–");
        price.addView(value);
        if (station.priced()) {
            TextView service = new TextView(this, null, 0, R.style.FuelText_Tag);
            service.setText(getString(station.self() ? R.string.fuel_self : R.string.fuel_attended));
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(sheet.dp(10));
            price.addView(service, gap);
        }
        body.addView(price);
        String when = station.priced() ? getString(R.string.map_reported, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale).withZone(java.time.ZoneId.of("Europe/Rome"))
                .format(java.time.Instant.ofEpochSecond(station.reportedAt()))) : getString(R.string.map_no_price);
        if (!Double.isNaN(row.km())) when += " · " + distance(row.km());
        detail(body, getString(fuelName(fuel)) + " · " + when, R.style.FuelText_Body_Muted, 4);

        addLiveCheck(sheet, station, fuel, mode, locale);
        sheet.section(R.string.hours_title);
        TextView status = detail(body, "…", R.style.FuelText_Subhead, 2);
        TextView today = detail(body, "", R.style.FuelText_Body_Muted, 8);
        FlowLayout services = new FlowLayout(this, sheet.dp(6));
        body.addView(services);
        TextView phone = detail(body, "", R.style.FuelText_Subhead, 0);
        phone.setTextColor(getColor(R.color.fuel_accent));
        phone.setPadding(0, sheet.dp(10), 0, 0);
        today.setVisibility(View.GONE);
        phone.setVisibility(View.GONE);
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            OpeningHours declared;
            try {
                declared = MimitHours.load(db, station.id());
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Opening hours of " + station.id() + " failed: " + error);
                declared = null;
            }
            OpeningHours hours = declared;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (hours == null) {
                    status.setText(R.string.hours_unknown);
                    return;
                }
                java.time.ZonedDateTime now = HoursText.now();
                OpeningHours.Status open = hours.status(now);
                String statusText = HoursText.status(this, open);
                status.setText(open == OpeningHours.Status.OPEN || open == OpeningHours.Status.CLOSED
                        ? getString(R.string.marked_status, statusText) : statusText);
                status.setTextColor(open == OpeningHours.Status.OPEN ? 0xff22a55a
                        : open == OpeningHours.Status.CLOSED ? 0xffe04040 : getColor(R.color.fuel_muted));
                String todayText = HoursText.today(this, hours, now);
                if (todayText != null) {
                    today.setText(todayText);
                    today.setVisibility(View.VISIBLE);
                }
                for (String name : hours.services()) {
                    TextView tag = new TextView(this, null, 0, R.style.FuelText_Tag);
                    tag.setText(name);
                    services.addView(tag);
                }
                if (hours.phone() != null) {
                    phone.setText(getString(R.string.hours_phone, hours.phone()));
                    phone.setVisibility(View.VISIBLE);
                    phone.setOnClickListener(view -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + hours.phone())));
                        } catch (android.content.ActivityNotFoundException ignored) { }
                    });
                }
            });
        });

        sheet.button(getString(R.string.directions_short), true, 1, () ->
                Directions.open(this, station.latitude(), station.longitude(), title + " " + station.name()));
        sheet.button(getString(R.string.show_on_map_short), false, 1, () -> {
            sheet.dismiss();
            selectTab(Tab.MAP);
            stationMap.showStation(station.latitude(), station.longitude());
        });
        TextView[] star = new TextView[1];
        star[0] = sheet.button(Favorites.contains(this, station.id()) ? "★" : "☆", false, 0, () -> {
            boolean now = Favorites.toggle(this, station.id());
            star[0].setText(now ? "★" : "☆");
            star[0].setContentDescription(getString(now ? R.string.favorite_remove : R.string.favorite_add));
            stationMap.reload();
            refreshList();
        });
        star[0].setTextSize(20);
        star[0].setContentDescription(getString(Favorites.contains(this, station.id())
                ? R.string.favorite_remove : R.string.favorite_add));
        sheet.show();
    }

    private void addLiveCheck(Sheet sheet, MapStation station, FuelType type, FuelMode service, Locale locale) {
        FlowLayout actions = sheet.chips();
        TextView message = detail(sheet.body(), "", R.style.FuelText_Body_Muted, 4);
        message.setVisibility(View.GONE);
        StationDatabase db = StationDatabase.get(this);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        priceAction(sheet, actions, R.drawable.ic_price_refresh, R.string.live_check, button -> {
            button.setEnabled(false);
            message.setVisibility(View.VISIBLE);
            message.setText(R.string.live_loading);
            Background.IO.execute(() -> {
                String result = LivePriceText.lookup(this, db, station.id(), type, service, station.reportedAt(), locale);
                runOnUiThread(stationMap::onPricesUpdated);
                runOnUiThread(() -> {
                    if (isDestroyed() || !button.isAttachedToWindow()) return;
                    button.setEnabled(true);
                    message.setText(result);
                });
            });
        });
        priceAction(sheet, actions, R.drawable.ic_price_history, R.string.history, v ->
                HistorySheet.show(this, station.id(), station.address(), type, service, getString(fuelName(type)),
                        stationMap::onPricesUpdated));
    }

    private void priceAction(Sheet sheet, FlowLayout row, int icon, int label, View.OnClickListener action) {
        android.widget.ImageButton button = new android.widget.ImageButton(this);
        button.setBackgroundResource(R.drawable.fuel_price_action);
        button.setImageResource(icon);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(sheet.dp(15), sheet.dp(10), sheet.dp(15), sheet.dp(10));
        button.setContentDescription(getString(label));
        button.setTooltipText(getString(label));
        button.setOnClickListener(action);
        row.addView(button, sheet.dp(48), sheet.dp(38));
    }

    private TextView detail(LinearLayout body, String text, int style, int bottomDp) {
        TextView line = new TextView(this, null, 0, style);
        line.setText(text);
        line.setPadding(0, 0, 0, Math.round(bottomDp * getResources().getDisplayMetrics().density));
        body.addView(line);
        return line;
    }

    private Locale appLocale() {
        return Locale.forLanguageTag(getString(R.string.app_language_tag));
    }

    /** Adds a card with {@code title} and {@code body}, and a Retry action when {@code retry} is not null. */
    private void addCard(String title, String body, Runnable retry) {
        View card = getLayoutInflater().inflate(R.layout.dashboard_card, content, false);
        ((TextView) card.findViewById(R.id.card_title)).setText(title);
        ((TextView) card.findViewById(R.id.card_body)).setText(body);
        if (retry != null) {
            TextView action = card.findViewById(R.id.card_action);
            action.setText(R.string.retry);
            action.setVisibility(View.VISIBLE);
            action.setOnClickListener(view -> retry.run());
        }
        content.addView(card);
    }
}
