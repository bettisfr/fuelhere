package it.fuelhere.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import it.fuelhere.app.map.StationMap;
import it.fuelhere.app.data.Favorites;
import it.fuelhere.app.providers.FranceProvider;
import it.fuelhere.app.providers.DenmarkProvider;
import it.fuelhere.app.providers.RomaniaProvider;
import it.fuelhere.app.providers.SpainProvider;
import it.fuelhere.app.providers.PortugalProvider;
import it.fuelhere.app.providers.UnitedKingdomProvider;
import it.fuelhere.app.providers.SloveniaProvider;
import it.fuelhere.app.providers.PumperlyProvider;
import it.fuelhere.app.providers.DailyPrices;
import it.fuelhere.app.providers.HistoryCache;
import it.fuelhere.app.providers.MimitCsv;
import it.fuelhere.app.ui.SettingRow;
import it.fuelhere.app.update.GitHubUpdates;

public final class SettingsActivity extends Activity {
    private ScrollView overview;
    private int overviewOffset;
    private boolean inSubpage;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(FuelTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_OK);
        FuelTheme.applySystemBars(this);
        showOverview();
    }

    private void showOverview() {
        inSubpage = false;
        View screen = getLayoutInflater().inflate(R.layout.activity_settings, null);
        bindHeader(screen, getString(R.string.settings));
        overview = screen.findViewById(R.id.settings_scroll);
        roundSections(screen);

        choice(screen, R.id.setting_theme, new String[]{
                getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)
        }, () -> FuelTheme.preference(this), index -> {
            FuelTheme.savePreference(this, index);
            recreate();
        });
        choice(screen, R.id.setting_language, new String[]{
                getString(R.string.theme_system), getString(R.string.language_italian), getString(R.string.language_english)
        }, () -> FuelLanguage.preference(this), index -> {
            FuelLanguage.savePreference(this, index);
            recreate();
        });
        // In the order of StationMap.MAP_STYLES.
        choice(screen, R.id.setting_map_style, new String[]{getString(R.string.map_style_standard),
                getString(R.string.map_style_soft), getString(R.string.map_style_gray)},
                () -> StationMap.mapStyle(this), index -> {
            StationMap.saveMapStyle(this, index);
            showOverview();
        });
        choice(screen, R.id.setting_light_map_in_dark_theme,
                new String[]{getString(R.string.map_dark_tiles), getString(R.string.map_light_tiles)},
                () -> StationMap.lightMapInDarkTheme(this) ? 1 : 0, index -> {
            StationMap.saveLightMapInDarkTheme(this, index == 1);
            showOverview();
        });
        // In the order of MapClusters.Grouping.
        choice(screen, R.id.setting_group, new String[]{getString(R.string.group_off), getString(R.string.group_light),
                getString(R.string.group_normal), getString(R.string.group_strong)},
                () -> it.fuelhere.app.map.StationMap.grouping(this).ordinal(), index -> {
            it.fuelhere.app.map.StationMap.saveGrouping(this, it.fuelhere.app.map.MapClusters.Grouping.values()[index]);
            showOverview();
        });
        choice(screen, R.id.setting_favorites_order, new String[]{
                getString(R.string.favorites_order_distance), getString(R.string.favorites_order_price),
                getString(R.string.favorites_order_custom)
        }, () -> Favorites.order(this).ordinal(), index -> {
            Favorites.saveOrder(this, Favorites.Order.values()[index]);
            showOverview();
        });
        subpage(screen, R.id.setting_nearest_radius,
                getString(R.string.distance_km, String.valueOf(it.fuelhere.app.data.ListRadius.nearest(this))),
                panel -> addRadius(panel, R.string.radius_nearest, it.fuelhere.app.data.ListRadius.nearest(this),
                        km -> it.fuelhere.app.data.ListRadius.saveNearest(this, km)));
        subpage(screen, R.id.setting_cheapest_radius,
                getString(R.string.distance_km, String.valueOf(it.fuelhere.app.data.ListRadius.cheapest(this))),
                panel -> addRadius(panel, R.string.radius_cheapest, it.fuelhere.app.data.ListRadius.cheapest(this),
                        km -> it.fuelhere.app.data.ListRadius.saveCheapest(this, km)));
        bindHistoryCache(screen.findViewById(R.id.setting_history_cache));
        subpage(screen, R.id.setting_about, null, this::showAbout);
        subpage(screen, R.id.setting_credits, null, this::addCredits);
        setContentView(screen);
        overview.post(() -> overview.scrollTo(0, overviewOffset));
    }

    private void bindHistoryCache(SettingRow row) {
        long bytes = HistoryCache.size(getCacheDir());
        String size = Formatter.formatShortFileSize(this, bytes);
        row.setValue(size);
        row.setEnabled(bytes > 0);
        row.onClick(() -> new AlertDialog.Builder(this)
                .setTitle(R.string.history_cache_clear)
                .setMessage(getString(R.string.history_cache_confirm, size))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.history_cache_delete, (dialog, which) -> {
                    boolean cleared = HistoryCache.clear(getCacheDir());
                    Toast.makeText(this, cleared ? R.string.history_cache_cleared : R.string.history_cache_failed,
                            Toast.LENGTH_SHORT).show();
                    bindHistoryCache(row);
                })
                .show());
    }

    private void back() {
        if (inSubpage) showOverview();
        else finish();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        back();
    }

    private void bindHeader(View screen, CharSequence heading) {
        View header = screen.findViewById(R.id.settings_header);
        ((TextView) header.findViewById(R.id.header_title)).setText(heading);
        View back = header.findViewById(R.id.header_back);
        back.setContentDescription(getString(R.string.settings_back));
        back.setOnClickListener(view -> back());
    }

    /** Clips the rows' ripples to the rounded corners of each settings section. */
    private static void roundSections(View view) {
        if ("section".equals(view.getTag())) view.setClipToOutline(true);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) roundSections(group.getChildAt(i));
        }
    }

    private void choice(View screen, int row, String[] values, IntSupplier selected, IntConsumer save) {
        subpage(screen, row, values[selected.getAsInt()], panel -> addChoices(panel, values, selected, save));
    }

    /** Shows {@code value} on the overview row and opens a page filled by {@code populate} when it is tapped. */
    private void subpage(View screen, int id, String value, Consumer<LinearLayout> populate) {
        SettingRow row = screen.findViewById(id);
        row.setValue(value);
        row.onClick(() -> {
            overviewOffset = overview.getScrollY();
            inSubpage = true;
            View page = getLayoutInflater().inflate(R.layout.settings_page, null);
            bindHeader(page, row.title().getText());
            populate.accept(page.findViewById(R.id.settings_panel));
            setContentView(page);
        });
    }

    private void addChoices(LinearLayout panel, String[] values, IntSupplier selected, IntConsumer save) {
        RadioGroup options = new RadioGroup(this);
        options.setOrientation(RadioGroup.VERTICAL);
        for (String value : values) {
            RadioButton option = (RadioButton) getLayoutInflater().inflate(R.layout.settings_choice, options, false);
            option.setId(View.generateViewId());
            option.setText(value);
            options.addView(option);
        }
        options.check(options.getChildAt(selected.getAsInt()).getId());
        options.setOnCheckedChangeListener((group, checkedId) -> {
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0 && index != selected.getAsInt()) save.accept(index);
        });
        panel.addView(options);
    }

    /** A radius in kilometers, shown above a slider that saves it as it moves. */
    private void addRadius(LinearLayout panel, int title, int current, IntConsumer save) {
        View page = getLayoutInflater().inflate(R.layout.settings_radius, panel, false);
        panel.addView(page);
        SettingRow row = page.findViewById(R.id.radius_row);
        row.setTitle(title);
        android.widget.SeekBar slider = page.findViewById(R.id.radius_slider);
        slider.setId(View.generateViewId());
        row.title().setLabelFor(slider.getId());
        slider.setMin(it.fuelhere.app.data.ListRadius.MIN_KM);
        slider.setMax(it.fuelhere.app.data.ListRadius.MAX_KM);
        slider.setProgress(current);
        row.setValue(getString(R.string.distance_km, String.valueOf(current)));
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar view, int km, boolean fromUser) {
                row.setValue(getString(R.string.distance_km, String.valueOf(km)));
                if (fromUser) save.accept(km);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar view) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar view) {}
        });
    }

    private void showAbout(LinearLayout panel) {
        View card = getLayoutInflater().inflate(R.layout.settings_about, panel, false);
        panel.addView(card);
        Locale locale = Locale.forLanguageTag(getString(R.string.app_language_tag));
        String date = LocalDate.parse(getString(R.string.fuel_version_date))
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale));
        ((TextView) card.findViewById(R.id.about_version))
                .setText(getString(R.string.app_version, getString(R.string.fuel_version_name), date));
        ((TextView) card.findViewById(R.id.about_author))
                .setText(getString(R.string.app_author, "Francesco Betti Sorbelli"));
        if (getResources().getBoolean(R.bool.check_for_release_updates)) {
            SettingRow updates = card.findViewById(R.id.about_updates);
            updates.setVisibility(View.VISIBLE);
            updates.onClick(() -> GitHubUpdates.checkManually(this));
        }
    }

    private void addCredits(LinearLayout panel) {
        LinearLayout links = (LinearLayout) getLayoutInflater().inflate(R.layout.settings_section, panel, false);
        links.setClipToOutline(true);
        panel.addView(links);
        addCredit(links, R.string.fuel_data_credit, MimitCsv.SOURCE);
        addCredit(links, R.string.france_credit, FranceProvider.SOURCE);
        addCredit(links, R.string.denmark_credit, DenmarkProvider.SOURCE);
        addCredit(links, R.string.romania_credit, RomaniaProvider.SOURCE);
        addCredit(links, R.string.spain_credit, SpainProvider.SOURCE);
        addCredit(links, R.string.portugal_credit, PortugalProvider.SOURCE);
        addCredit(links, R.string.slovenia_credit, SloveniaProvider.SOURCE);
        addCredit(links, R.string.slovenia_mirror_credit, SloveniaProvider.MIRROR);
        addCredit(links, R.string.pumperly_credit, PumperlyProvider.SOURCE);
        addCredit(links, R.string.uk_credit, UnitedKingdomProvider.SOURCE);
        addCredit(links, R.string.uk_ogl_credit, "https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/");
        addCredit(links, R.string.daily_credit, DailyPrices.SOURCE);
        addCredit(links, R.string.place_search_credit, it.fuelhere.app.providers.PlaceSearch.SOURCE);
        addCredit(links, R.string.font_credit, "https://github.com/googlefonts/roboto-classic");
    }

    private void addCredit(LinearLayout links, int title, String url) {
        links.addView(new SettingRow(this).setTitle(title).setUrl(url));
    }
}
