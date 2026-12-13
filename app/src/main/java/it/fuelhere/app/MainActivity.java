package it.fuelhere.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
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
import java.util.Locale;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.map.StationMap;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.MimitRefresh;
import it.fuelhere.app.update.GitHubUpdates;

/**
 * The dashboard: the phone's place at the top, the Map and Nearby tabs, and settings.
 * The Map tab shows the stations and their prices for the chosen fuel; Nearby summarises the location and
 * the MIMIT data on the phone until the station list arrives.
 */
public final class MainActivity extends Activity {
    private static final int LOCATION_PERMISSION = 1;
    private static final int SETTINGS = 2;

    private enum Tab { MAP, NEARBY }

    /** The fuels offered above the map, in menu order. */
    private static final FuelType[] FUELS = {FuelType.PETROL, FuelType.DIESEL, FuelType.LPG, FuelType.CNG,
            FuelType.HVO, FuelType.PREMIUM_PETROL, FuelType.PREMIUM_DIESEL, FuelType.LNG};

    private enum LocationState { FINDING, FOUND, PERMISSION_OFF, UNAVAILABLE }

    private PhoneLocation phoneLocation;
    private TextView placeHeader;
    private LinearLayout content;
    private ScrollView scroll;
    private View mapTab;
    private View nearbyTab;
    private View mapPanel;
    private TextView mapStatus;
    private TextView filterLabel;
    private StationMap stationMap;
    private FuelType fuel;
    private FuelMode mode;
    private Tab tab = Tab.MAP;
    private LocationState locationState = LocationState.FINDING;
    private double latitude = Double.NaN;
    private double longitude = Double.NaN;
    private String placeName;
    private StationDatabase.Summary data;
    private boolean dataLoading;
    private boolean dataFailed;
    private int nearbyStations = -1;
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
        nearbyTab = findViewById(R.id.tab_nearby);
        mapPanel = findViewById(R.id.map_panel);
        mapStatus = findViewById(R.id.map_status);
        filterLabel = findViewById(R.id.filter_label);
        SharedPreferences choices = getPreferences(MODE_PRIVATE);
        fuel = enumValue(FuelType.class, choices.getString("fuel", null), FuelType.PETROL);
        mode = enumValue(FuelMode.class, choices.getString("mode", null), FuelMode.LOWEST);
        filterLabel.setOnClickListener(view -> chooseFilters());
        findViewById(R.id.open_filters).setOnClickListener(view -> chooseFilters());
        mapStatus.setOnClickListener(view -> {
            if (dataFailed) loadData(true);
        });
        stationMap = new StationMap(this, (WebView) findViewById(R.id.map_web), fuel, mode);
        placeHeader.setOnClickListener(view -> currentLocation(true));
        findViewById(R.id.open_settings).setOnClickListener(view ->
                startActivityForResult(new Intent(this, SettingsActivity.class), SETTINGS));
        mapTab.setOnClickListener(view -> selectTab(Tab.MAP));
        nearbyTab.setOnClickListener(view -> selectTab(Tab.NEARBY));

        if (state != null) {
            tab = Tab.values()[state.getInt("tab", 0)];
            latitude = state.getDouble("latitude", Double.NaN);
            longitude = state.getDouble("longitude", Double.NaN);
            placeName = state.getString("place");
        }
        if (Double.isNaN(latitude)) {
            SharedPreferences prefs = getPreferences(MODE_PRIVATE);
            currentLocation(!prefs.getBoolean("askedForLocation", false));
        } else {
            locationState = LocationState.FOUND;
            stationMap.setLocation(latitude, longitude);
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
            locationState = LocationState.FOUND;
            stationMap.setLocation(latitude, longitude);
            render();
            countNearby();
            phoneLocation.resolve(latitude, longitude, appLocale(), place -> {
                placeName = place.name();
                render();
            });
        }, () -> {
            locationState = LocationState.UNAVAILABLE;
            render();
        });
    }

    /** Brings the phone's copy of the MIMIT files up to date, downloading only what changed. */
    private void loadData(boolean force) {
        if (dataLoading) return;
        dataLoading = true;
        dataFailed = false;
        render();
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            StationDatabase.Summary summary;
            try {
                summary = MimitRefresh.refresh(db, force);
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "MIMIT refresh failed", error);
                summary = db.summary();
                if (summary.stations() == 0) summary = null;
            }
            StationDatabase.Summary result = summary;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                dataLoading = false;
                dataFailed = result == null;
                data = result;
                render();
                countNearby();
                stationMap.reload();
            });
        });
    }

    /** Counts the stations in a box of about 5 km around the phone. */
    private void countNearby() {
        if (data == null || locationState != LocationState.FOUND) return;
        double lat = latitude;
        double lon = longitude;
        double dLat = 5 / 111.2;
        double dLon = dLat / Math.cos(Math.toRadians(lat));
        StationDatabase db = StationDatabase.get(this);
        Background.IO.execute(() -> {
            int count = db.countIn(lat - dLat, lon - dLon, lat + dLat, lon + dLon);
            runOnUiThread(() -> {
                if (isDestroyed() || lat != latitude || lon != longitude) return;
                nearbyStations = count;
                render();
            });
        });
    }

    private String dataText() {
        if (dataLoading && data == null) return getString(R.string.data_loading);
        if (dataFailed || data == null) return getString(R.string.data_failed);
        Locale locale = appLocale();
        String date = data.pricesExtraction() == null ? "–" : LocalDate.parse(data.pricesExtraction())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale));
        String text = getString(R.string.data_summary, date, String.format(locale, "%,d", data.stations()),
                String.format(locale, "%,d", data.prices()));
        if (nearbyStations >= 0 && locationState == LocationState.FOUND) {
            text += "\n" + getString(R.string.data_nearby, String.format(locale, "%,d", nearbyStations));
        }
        return text;
    }

    /** The filters dialog: the fuel and which of its prices to show, applied together. */
    private void chooseFilters() {
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(padding, padding / 2, padding, 0);
        RadioGroup fuels = radioGroup(form, R.string.fuel_choice_title);
        for (int i = 0; i < FUELS.length; i++) radio(fuels, i, getString(fuelName(FUELS[i])), FUELS[i] == fuel);
        RadioGroup modes = radioGroup(form, R.string.mode_choice_title);
        FuelMode[] modeValues = FuelMode.values();
        for (int i = 0; i < modeValues.length; i++) radio(modes, i, getString(modeName(modeValues[i])), modeValues[i] == mode);
        ScrollView scrolling = new ScrollView(this);
        scrolling.addView(form);
        new AlertDialog.Builder(this).setTitle(R.string.filters_title).setView(scrolling)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    fuel = FUELS[fuels.getCheckedRadioButtonId()];
                    mode = modeValues[modes.getCheckedRadioButtonId()];
                    applyFuel();
                }).setNegativeButton(android.R.string.cancel, null).show();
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

    private void applyFuel() {
        getPreferences(MODE_PRIVATE).edit().putString("fuel", fuel.name()).putString("mode", mode.name()).apply();
        stationMap.setFuel(fuel, mode);
        render();
    }

    static int fuelName(FuelType type) {
        return switch (type) {
            case PETROL -> R.string.fuel_petrol;
            case PREMIUM_PETROL -> R.string.fuel_premium_petrol;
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
            case LOWEST -> R.string.fuel_mode_lowest;
            case SELF -> R.string.fuel_self;
            case ATTENDED -> R.string.fuel_attended;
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
        render();
        scroll.scrollTo(0, 0);
    }

    private void render() {
        mapTab.setSelected(tab == Tab.MAP);
        nearbyTab.setSelected(tab == Tab.NEARBY);
        placeHeader.setText(placeName != null ? placeName : getString(R.string.current_location));
        content.removeAllViews();
        switch (locationState) {
            case FINDING -> addCard(getString(R.string.current_location), getString(R.string.finding_location), null);
            case FOUND -> addCard(getString(R.string.current_location), coordinates(), null);
            case PERMISSION_OFF -> addCard(getString(R.string.current_location),
                    getString(R.string.location_permission_off), () -> currentLocation(true));
            case UNAVAILABLE -> addCard(getString(R.string.current_location),
                    getString(R.string.current_location_unavailable), () -> currentLocation(true));
        }
        addCard(getString(R.string.data_title), dataText(), dataFailed ? () -> loadData(true) : null);
        addCard(getString(R.string.nearby_coming_title), getString(R.string.nearby_coming_body), null);
        boolean onMap = tab == Tab.MAP;
        mapPanel.setVisibility(onMap ? View.VISIBLE : View.GONE);
        scroll.setVisibility(onMap ? View.GONE : View.VISIBLE);
        filterLabel.setText(getString(R.string.filter_label, getString(fuelName(fuel)), getString(modeName(mode))));
        boolean showStatus = data == null && (dataLoading || dataFailed);
        mapStatus.setVisibility(showStatus ? View.VISIBLE : View.GONE);
        if (showStatus) {
            mapStatus.setText(dataFailed ? getString(R.string.data_failed) + " " + getString(R.string.retry)
                    : getString(R.string.data_loading));
        }
    }

    private String coordinates() {
        Locale locale = appLocale();
        return getString(R.string.location_coordinates, String.format(locale, "%.4f", latitude),
                String.format(locale, "%.4f", longitude));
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
