package it.fuelhere.app;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.data.StationLists;
import it.fuelhere.app.map.Brands;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.PlaceSearch;

final class PlaceSearchPanel {
    record State(double latitude, double longitude, FuelType fuel, FuelMode mode) {}
    private final Activity activity;
    private final Supplier<State> state;
    private final Runnable currentLocation;
    private final Consumer<PlaceSearch.Place> choosePlace;
    private final Consumer<StationLists.Ranked> showDetails;
    private final DoubleFunction<String> distance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private View headerRow, searchPanel;
    private EditText searchEntry;
    private LinearLayout searchResults;
    private Runnable pendingSearch;

    PlaceSearchPanel(Activity activity, Supplier<State> state,
                            Runnable currentLocation, Consumer<PlaceSearch.Place> choosePlace,
                            Consumer<StationLists.Ranked> showDetails,
                            DoubleFunction<String> distance) {
        this.activity = activity;
        this.state = state;
        this.currentLocation = currentLocation;
        this.choosePlace = choosePlace;
        this.showDetails = showDetails;
        this.distance = distance;
    }

    boolean isOpen() { return searchPanel.getVisibility() == View.VISIBLE; }
    void destroy() { main.removeCallbacksAndMessages(null); }
    void bind() {
        headerRow = activity.findViewById(R.id.header_row);
        searchPanel = activity.findViewById(R.id.search_panel);
        searchEntry = activity.findViewById(R.id.search_entry);
        searchResults = activity.findViewById(R.id.search_results);
        View clear = activity.findViewById(R.id.search_clear);
        View current = activity.findViewById(R.id.search_current);
        activity.findViewById(R.id.search_back).setOnClickListener(view -> closeSearch());
        clear.setOnClickListener(view -> searchEntry.setText(""));
        current.setOnClickListener(view -> {
            closeSearch();
            currentLocation.run();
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

    void openSearch() {
        headerRow.setVisibility(View.GONE);
        searchPanel.setVisibility(View.VISIBLE);
        searchEntry.setText("");
        searchEntry.requestFocus();
        searchEntry.post(() -> activity.getSystemService(InputMethodManager.class)
                .showSoftInput(searchEntry, InputMethodManager.SHOW_IMPLICIT));
    }

    void closeSearch() {
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(searchEntry.getWindowToken(), 0);
        searchPanel.setVisibility(View.GONE);
        headerRow.setVisibility(View.VISIBLE);
    }

    private void searchPlaces(String query) {
        searchResults.removeAllViews();
        searchResults.addView(searchRow(activity.getString(R.string.searching), null, 0));
        String language = Locale.forLanguageTag(activity.getString(R.string.app_language_tag)).getLanguage();
        State snapshot = state.get();
        double fromLatitude = snapshot.latitude(), fromLongitude = snapshot.longitude();
        FuelType searchFuel = snapshot.fuel();
        FuelMode searchMode = snapshot.mode();
        Background.IO.execute(() -> {
            // Stations by brand, name or address: around the place shown when there is one, else anywhere.
            boolean located = !Double.isNaN(fromLatitude);
            double[] box = located ? new double[]{fromLatitude - 0.6, fromLongitude - 0.8,
                    fromLatitude + 0.6, fromLongitude + 0.8} : null;
            List<StationLists.Ranked> stations = new ArrayList<>();
            for (MapStation station : StationDatabase.get(activity).search(query, box, searchFuel, searchMode)) {
                stations.add(new StationLists.Ranked(station, located ? StationLists.km(fromLatitude, fromLongitude,
                        station.latitude(), station.longitude()) : Double.NaN));
            }

            if (located) stations.sort(Comparator.comparingDouble(StationLists.Ranked::km));
            List<StationLists.Ranked> nearestFound = stations.subList(0, Math.min(5, stations.size()));
            List<PlaceSearch.Place> places;
            try {
                places = PlaceSearch.search(query, language);
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Place search failed", error);
                places = null;
            }

            List<PlaceSearch.Place> found = places;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !query.equals(searchEntry.getText().toString().trim())) return;
                searchResults.removeAllViews();
                if (!nearestFound.isEmpty()) {
                    searchResults.addView(searchRow(activity.getString(R.string.search_stations), null, 0));
                    for (StationLists.Ranked ranked : nearestFound) {
                        MapStation station = ranked.station();
                        String brand = Brands.name(station.brand());
                        String detail = activity.getString(R.string.station_address_line, station.address(), station.municipality())
                                + (Double.isNaN(ranked.km()) ? "" : " · " + distance.apply(ranked.km()));
                        TextView row = searchRow(brand != null ? brand : activity.getString(R.string.brands_unbranded), detail,
                                R.drawable.ic_place);
                        row.setOnClickListener(view -> {
                            closeSearch();
                            showDetails.accept(ranked);
                        });
                        searchResults.addView(row);
                    }

                    if (found != null && !found.isEmpty()) {
                        searchResults.addView(searchRow(activity.getString(R.string.search_places), null, 0));
                    }

                }

                if (found == null) {
                    searchResults.addView(searchRow(activity.getString(R.string.search_unavailable), null, 0));
                } else if (found.isEmpty()) {
                    searchResults.addView(searchRow(activity.getString(R.string.no_places_found), null, 0));
                }

                if (found != null) for (PlaceSearch.Place place : found) {
                    TextView row = searchRow(place.name(), place.detail(), R.drawable.ic_place);
                    row.setOnClickListener(view -> choosePlace.accept(place));
                    searchResults.addView(row);
                }

            });
        });
    }

    private TextView searchRow(String title, String detail, int icon) {
        TextView row = new TextView(activity, null, 0, R.style.FuelText_SearchRow);
        SpannableStringBuilder text = new SpannableStringBuilder(title);
        if (detail != null && !detail.isEmpty()) {
            int start = text.length() + 1;
            text.append('\n').append(detail);
            text.setSpan(new ForegroundColorSpan(activity.getColor(R.color.fuel_muted)), start, text.length(),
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

}
