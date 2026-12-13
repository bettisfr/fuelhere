package it.fuelhere.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.widget.CheckBox;
import android.widget.EditText;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.webkit.WebView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;

import it.fuelhere.app.data.Favorites;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.OpeningHours;
import it.fuelhere.app.data.StationLists;
import it.fuelhere.app.map.Brands;
import it.fuelhere.app.map.PlausiblePrices;
import it.fuelhere.app.providers.MimitHours;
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
    private static final double NEAREST_KM = 25;
    private static final double CHEAPEST_KM = 10;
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
        findViewById(R.id.open_filters).setOnClickListener(view -> chooseFilters());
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
        TextView averageLabel = findViewById(R.id.average_label);
        stationMap.onAverageChanged(text -> {
            averageLabel.setText(text);
            averageLabel.setVisibility(text != null ? View.VISIBLE : View.GONE);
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
        if (requestCode == SETTINGS && (appliedTheme != FuelTheme.preference(this)
                || appliedLanguage != FuelLanguage.preference(this))) recreate();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == LOCATION_PERMISSION) currentLocation(false);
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
        locationState = LocationState.FINDING;
        render();
        phoneLocation.request(fix -> {
            latitude = fix.latitude();
            longitude = fix.longitude();
            placeName = null;
            placeChosen = false;
            locationState = LocationState.FOUND;
            stationMap.setLocation(latitude, longitude);
            stationMap.centerOn(latitude, longitude);
            render();
            refreshList();
            phoneLocation.resolve(latitude, longitude, appLocale(), place -> {
                placeName = place.name();
                render();
            });
        }, () -> {
            locationState = LocationState.UNAVAILABLE;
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
        Background.IO.execute(() -> {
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
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(padding, padding / 2, padding, 0);
        RadioGroup fuels = radioGroup(form, R.string.fuel_choice_title);
        for (int i = 0; i < FUELS.length; i++) radio(fuels, i, getString(fuelName(FUELS[i])), FUELS[i] == fuel);
        RadioGroup modes = radioGroup(form, R.string.mode_choice_title);
        FuelMode[] modeValues = FuelMode.values();
        for (int i = 0; i < modeValues.length; i++) radio(modes, i, getString(modeName(modeValues[i])), modeValues[i] == mode);
        RadioGroup roads = radioGroup(form, R.string.roads_title);
        MapFilter.Roads[] roadValues = MapFilter.Roads.values();
        int[] roadNames = {R.string.roads_all, R.string.roads_no_highways, R.string.roads_highways_only};
        for (int i = 0; i < roadValues.length; i++) radio(roads, i, getString(roadNames[i]), roadValues[i] == filter.roads());
        heading(form, R.string.price_title);
        CheckBox belowAverage = checkBox(form, R.string.filter_below_average, filter.belowAverage());
        CheckBox recent = checkBox(form, R.string.filter_recent, filter.recentOnly());
        heading(form, R.string.hours_title);
        CheckBox hideClosed = checkBox(form, R.string.filter_hide_closed, filter.hideClosed());
        heading(form, R.string.brands_title);
        java.util.Set<String> chosenBrands = new java.util.LinkedHashSet<>(filter.brands());
        chosenBrands.retainAll(brandKeys(listedBrands));
        TextView brandRow = new TextView(this, null, 0, R.style.FuelText_SearchRow);
        brandRow.setText(brandSummary(chosenBrands));
        brandRow.setOnClickListener(view -> chooseBrands(listedBrands, chosenBrands,
                () -> brandRow.setText(brandSummary(chosenBrands))));
        form.addView(brandRow);
        ScrollView scrolling = new ScrollView(this);
        scrolling.addView(form);
        new AlertDialog.Builder(this).setTitle(R.string.filters_title).setView(scrolling)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    fuel = FUELS[fuels.getCheckedRadioButtonId()];
                    mode = modeValues[modes.getCheckedRadioButtonId()];
                    filter = new MapFilter(roadValues[roads.getCheckedRadioButtonId()], belowAverage.isChecked(),
                            recent.isChecked(), chosenBrands, hideClosed.isChecked());
                    applyFilters();
                })
                .setNeutralButton(R.string.filters_reset, (dialog, which) -> {
                    mode = FuelMode.LOWEST;
                    filter = MapFilter.NONE;
                    applyFilters();
                })
                .setNegativeButton(android.R.string.cancel, null).show();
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

    private String brandSummary(java.util.Set<String> chosen) {
        if (chosen.isEmpty()) return getString(R.string.brands_all) + "  ›";
        List<String> names = new java.util.ArrayList<>();
        for (String key : chosen) names.add(brandLabel(key));
        return String.join(", ", names) + "  ›";
    }

    /** Several brands at once; none chosen means every brand. */
    private void chooseBrands(List<String> listedBrands, java.util.Set<String> chosen, Runnable changed) {
        List<String> keys = new java.util.ArrayList<>(brandKeys(listedBrands));
        String[] labels = new String[keys.size()];
        boolean[] checked = new boolean[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            labels[i] = brandLabel(keys.get(i));
            checked[i] = chosen.contains(keys.get(i));
        }
        new AlertDialog.Builder(this).setTitle(R.string.brands_title)
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    chosen.clear();
                    for (int i = 0; i < keys.size(); i++) if (checked[i]) chosen.add(keys.get(i));
                    changed.run();
                })
                .setNeutralButton(R.string.brands_all, (dialog, which) -> {
                    chosen.clear();
                    changed.run();
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void heading(LinearLayout form, int title) {
        TextView heading = new TextView(this, null, 0, R.style.SettingsText_SectionTitle);
        heading.setText(title);
        form.addView(heading);
    }

    private CheckBox checkBox(LinearLayout form, int label, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextSize(16);
        box.setMinHeight(Math.round(44 * getResources().getDisplayMetrics().density));
        box.setChecked(checked);
        form.addView(box);
        return box;
    }

    private RadioGroup radioGroup(LinearLayout form, int title) {
        TextView heading = new TextView(this, null, 0, R.style.SettingsText_SectionTitle);
        heading.setText(title);
        form.addView(heading);
        RadioGroup group = new RadioGroup(this);
        form.addView(group);
        return group;
    }

    private void radio(RadioGroup group, int id, String label, boolean checked) {
        RadioButton button = new RadioButton(this);
        button.setId(id);
        button.setText(label);
        button.setTextSize(16);
        button.setMinHeight(Math.round(44 * getResources().getDisplayMetrics().density));
        group.addView(button);
        if (checked) group.check(id);
    }

    private void applyFilters() {
        getPreferences(MODE_PRIVATE).edit().putString("fuel", fuel.name()).putString("mode", mode.name())
                .putString("filter", filter.encode()).apply();
        stationMap.setFilters(fuel, mode, filter);
        render();
    }

    static int fuelName(FuelType type) {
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
        for (Tab each : Tab.values()) tabViews[each.ordinal()].setSelected(tab == each);
        placeHeader.setText(placeName != null ? placeName : getString(R.string.current_location));
        placeHeader.setCompoundDrawablesRelativeWithIntrinsicBounds(
                placeChosen ? R.drawable.ic_place : R.drawable.ic_current_location, 0, 0, 0);
        boolean onMap = tab == Tab.MAP;
        mapPanel.setVisibility(onMap ? View.VISIBLE : View.GONE);
        scroll.setVisibility(onMap ? View.GONE : View.VISIBLE);
        if (!onMap) renderList();
        String label = getString(R.string.filter_label, getString(fuelName(fuel)), getString(modeName(mode)));
        if (filter.active() > 0) label = getString(R.string.filter_label_more, label, filter.active());
        filterLabel.setText(label);
        String status = null;
        if (data == null && dataFailed) status = getString(R.string.data_failed) + " " + getString(R.string.retry);
        else if (data == null && dataLoading) status = getString(R.string.data_loading);
        else if (note != null) status = note;
        mapStatus.setVisibility(status != null ? View.VISIBLE : View.GONE);
        if (status != null) mapStatus.setText(status);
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
                    tab == Tab.NEAREST ? NEAREST_KM : CHEAPEST_KM), place) + "\n" + filters : filters;
            if (listAverage != null) detail += " · " + listAverage;
            addCard(heading, detail, null);
            if (listRows == null) {
                addMuted(getString(R.string.list_loading));
            } else if (listRows.isEmpty()) {
                addMuted(getString(tab == Tab.FAVORITES ? R.string.favorites_empty : R.string.list_empty));
            } else {
                for (StationLists.Ranked row : listRows) content.addView(stationRow(row));
            }
        }
        addMuted(dataText());
    }

    private void addMuted(String text) {
        TextView line = new TextView(this, null, 0, R.style.FuelText_Body_Muted);
        line.setText(text);
        int padding = Math.round(8 * getResources().getDisplayMetrics().density);
        line.setPadding(padding, padding, padding, padding * 2);
        content.addView(line);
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
        ((TextView) view.findViewById(R.id.row_brand)).setText((favorite ? "★ " : "")
                + (brand != null ? brand : getString(R.string.brands_unbranded)));
        ((TextView) view.findViewById(R.id.row_address)).setText(station.address() + ", " + station.municipality());
        ((TextView) view.findViewById(R.id.row_distance)).setText(Double.isNaN(row.km()) ? "" : distance(row.km()));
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
        java.util.Set<Long> starred = Favorites.all(this);
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            List<StationLists.Ranked> rows;
            String average = null;
            if (which == Tab.FAVORITES) {
                List<MapStation> stations = db.stationsWithIds(starred, type, prices);
                if (located) {
                    rows = StationLists.byDistance(stations, lat, lon);
                } else {
                    rows = new java.util.ArrayList<>();
                    for (MapStation station : stations) rows.add(new StationLists.Ranked(station, Double.NaN));
                }
            } else if (!located) {
                rows = List.of();
            } else {
                double km = which == Tab.NEAREST ? NEAREST_KM : CHEAPEST_KM;
                double dLat = km / 111.2;
                double dLon = dLat / Math.cos(Math.toRadians(lat));
                List<MapStation> stations = db.stationsIn(lat - dLat, lon - dLon, lat + dLat, lon + dLon, type, prices);
                java.util.Set<String> listed = new java.util.HashSet<>(db.mainBrands(StationMap.LISTED_BRAND_MINIMUM));
                stations = chosen.keep(stations, listed, System.currentTimeMillis() / 1000);
                double[] priced = stations.stream().filter(MapStation::priced).mapToDouble(MapStation::price).toArray();
                PlausiblePrices believable = new PlausiblePrices(priced);
                double mean = java.util.Arrays.stream(believable.filter(priced)).average().orElse(Double.NaN);
                if (!Double.isNaN(mean)) average = getString(R.string.map_average, String.format(appLocale(), "%.3f", mean));
                if (chosen.belowAverage()) stations = MapFilter.belowAverage(stations, believable::test);
                rows = which == Tab.NEAREST ? StationLists.nearest(stations, lat, lon, km, LIST_SIZE)
                        : StationLists.cheapest(stations, lat, lon, km, LIST_SIZE, believable::test);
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

    /** A station's details: price, address, declared hours and services, directions, map and star. */
    private void showDetails(StationLists.Ranked row) {
        MapStation station = row.station();
        String brand = Brands.name(station.brand());
        String title = brand != null ? brand : getString(R.string.brands_unbranded);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padding, padding / 2, padding, 0);
        detailLine(body, station.name(), R.style.FuelText_Subhead);
        detailLine(body, station.address() + ", " + station.municipality(), R.style.FuelText_Subhead_Muted);
        if (station.priced()) {
            Locale locale = appLocale();
            detailLine(body, getString(R.string.map_price_line, String.format(locale, "%.3f", station.price()),
                    getString(station.self() ? R.string.fuel_self : R.string.fuel_attended)), R.style.FuelText_RowPrice);
            detailLine(body, getString(R.string.map_reported, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(locale).withZone(java.time.ZoneId.of("Europe/Rome"))
                    .format(java.time.Instant.ofEpochSecond(station.reportedAt()))), R.style.FuelText_Body_Muted);
        } else {
            detailLine(body, getString(R.string.map_no_price), R.style.FuelText_Body_Muted);
        }
        if (!Double.isNaN(row.km())) detailLine(body, distance(row.km()), R.style.FuelText_Body_Muted);
        TextView hours = detailLine(body, getString(R.string.list_loading), R.style.FuelText_Subhead);
        hours.setText("…");
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            String text;
            try {
                OpeningHours declared = MimitHours.load(db, station.id());
                java.time.ZonedDateTime now = HoursText.now();
                StringBuilder lines = new StringBuilder(HoursText.status(this, declared.status(now)));
                for (String line : new String[]{HoursText.today(this, declared, now), HoursText.services(this, declared),
                        HoursText.phone(this, declared)}) {
                    if (line != null) lines.append('\n').append(line);
                }
                text = lines.toString();
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Opening hours of " + station.id() + " failed: " + error);
                text = getString(R.string.hours_unknown);
            }
            String result = text;
            runOnUiThread(() -> hours.setText(result));
        });
        boolean favorite = Favorites.contains(this, station.id());
        ScrollView scrolling = new ScrollView(this);
        scrolling.addView(body);
        new AlertDialog.Builder(this).setTitle(title).setView(scrolling)
                .setPositiveButton(R.string.directions, (dialog, which) ->
                        Directions.open(this, station.latitude(), station.longitude(), title + " " + station.name()))
                .setNeutralButton(R.string.show_on_map, (dialog, which) -> {
                    selectTab(Tab.MAP);
                    stationMap.showStation(station.latitude(), station.longitude());
                })
                .setNegativeButton(favorite ? "★ " + getString(R.string.favorite_remove)
                        : "☆ " + getString(R.string.favorite_add), (dialog, which) -> {
                    Favorites.toggle(this, station.id());
                    stationMap.reload();
                    refreshList();
                }).show();
    }

    private TextView detailLine(LinearLayout body, String text, int style) {
        TextView line = new TextView(this, null, 0, style);
        line.setText(text);
        line.setPadding(0, 0, 0, Math.round(8 * getResources().getDisplayMetrics().density));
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
