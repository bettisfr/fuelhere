package it.fuelhere.app.ui;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;
import android.widget.SeekBar;
import android.widget.LinearLayout;
import android.view.Gravity;
import java.time.format.DateTimeFormatter;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import it.fuelhere.app.R;
import it.fuelhere.app.data.*;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.MimitArchive;

public final class HistorySheet {
    private final Activity host;
    private final Sheet sheet;
    private final StationDatabase db;
    private final long id;
    private final FuelType type;
    private final PriceChart chart;
    private final TextView stats, status;
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Rome"));
    private static final int[] DAYS = {7, 30, 90, 180, 365, 548, 730};
    private static final int INITIAL_RANGE = 3; // 180 days always reaches the previous quarter.
    private final SeekBar range;
    private final TextView interval, load;
    private final DateTimeFormatter dates;
    private int generation, estimate;
    private volatile boolean closed;
    private FuelMode mode;

    public static void show(Activity host, long id, String address, FuelType type, FuelMode mode, String fuel) {
        new HistorySheet(host, id, address, type, mode, fuel);
    }

    private HistorySheet(Activity host, long id, String address, FuelType type, FuelMode mode, String fuel) {
        this.host = host;
        this.id = id;
        this.type = type;
        this.mode = mode;
        db = StationDatabase.get(host);
        sheet = new Sheet(host, host.getString(R.string.history) + " · " + fuel);
        line().setText(address);
        FlowLayout services = sheet.chips();
        List<TextView> choices = new ArrayList<>();
        for (FuelMode option : FuelMode.values()) {
            int label = option == FuelMode.LOWEST ? R.string.history_best :
                    option == FuelMode.SELF ? R.string.fuel_self : R.string.fuel_attended;
            choices.add(sheet.chip(services, host.getString(label), option == mode, v -> {
                this.mode = option;
                for (TextView choice : choices) choice.setSelected(choice == v);
                refresh();
            }));
        }
        Locale locale = Locale.forLanguageTag(host.getString(R.string.app_language_tag));
        dates = DateTimeFormatter.ofPattern("d MMM yyyy", locale);
        interval = new TextView(host, null, 0, R.style.FuelText_Subhead);
        interval.setPadding(0, sheet.dp(12), 0, 0);
        sheet.body().addView(interval);
        range = new SeekBar(host);
        range.setMax(DAYS.length - 1);
        range.setProgress(INITIAL_RANGE);
        sheet.body().addView(range, -1, sheet.dp(44));
        LinearLayout marks = new LinearLayout(host);
        for (int i = 0; i < DAYS.length; i++) {
            TextView mark = new TextView(host, null, 0, R.style.FuelText_Body_Muted);
            mark.setText(host.getString(R.string.history_days, DAYS[i]));
            mark.setTextSize(12);
            mark.setGravity(Gravity.CENTER);
            int position = i;
            mark.setOnClickListener(v -> { if (range.isEnabled()) range.setProgress(position); });
            marks.addView(mark, new LinearLayout.LayoutParams(0, -2, 1));
        }
        sheet.body().addView(marks);
        chart = new PriceChart(host, locale);
        sheet.body().addView(chart, -1, sheet.dp(158));
        stats = line();
        stats.setText(R.string.live_loading);
        line().setText(R.string.history_note);
        sheet.section(R.string.history_archive);
        status = line();
        load = sheet.button(host.getString(R.string.history_load), true, 1, this::loadSelected);
        range.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!bar.isEnabled()) return;
                updateRange(false);
                refresh();
            }
        });
        sheet.onDismiss(() -> closed = true);
        sheet.show();
        updateRange(true);
        Background.IO.execute(() -> {
            db.track(id);
            host.runOnUiThread(this::refresh);
        });
    }

    private TextView line() {
        TextView text = new TextView(host, null, 0, R.style.FuelText_Body_Muted);
        text.setPadding(0, sheet.dp(5), 0, sheet.dp(7));
        sheet.body().addView(text);
        return text;
    }

    private void refresh() {
        if (!stats.isAttachedToWindow()) return;
        int request = ++generation;
        int days = DAYS[range.getProgress()];
        FuelMode service = mode;
        Background.IO.execute(() -> {
            PriceHistory data = PriceHistory.of(db.history(id, type, service), today.toEpochDay(), days);
            host.runOnUiThread(() -> {
                if (request != generation || !stats.isAttachedToWindow()) return;
                chart.show(data);
                if (data.points().isEmpty()) {
                    stats.setText(R.string.history_empty);
                    return;
                }
                String summary = host.getString(R.string.history_summary, data.points().size(), days,
                        data.min(), data.mean(), data.max(), LivePriceText.unit(type));
                if (Double.isFinite(data.change())) summary += host.getString(R.string.history_change,
                        data.change(), data.previousCount(), days);
                else summary += host.getString(R.string.history_no_comparison);
                stats.setText(summary);
            });
        });
    }

    private List<LocalDate> pending = new ArrayList<>();
    private boolean expandRange;

    private String importedKey(LocalDate start) {
        return "history:" + id + ":" + start;
    }

    private void updateRange(boolean opening) {
        int days = DAYS[range.getProgress()];
        String label = host.getString(R.string.history_range, dates.format(today.minusDays(days - 1L)), days);
        interval.setText(label);
        range.setContentDescription(label);
        List<LocalDate> starts = MimitArchive.quarters(today, days);
        expandRange = starts.isEmpty();
        if (expandRange) starts.add(MimitArchive.quarters(today, DAYS[INITIAL_RANGE]).get(0));
        int request = ++estimate;
        load.setEnabled(false);
        load.setVisibility(View.VISIBLE);
        status.setText(R.string.live_loading);
        Background.IO.execute(() -> {
            List<LocalDate> needed = new ArrayList<>();
            for (LocalDate start : starts) {
                if (db.meta(importedKey(start)) == null) needed.add(start);
            }
            int missing = (int) needed.stream().filter(d -> !MimitArchive.cached(host.getCacheDir(), d)).count();
            android.net.ConnectivityManager network = host.getSystemService(android.net.ConnectivityManager.class);
            LocalDate latest = starts.get(0);
            List<LocalDate> automatic = new ArrayList<>();
            if (opening) {
                for (LocalDate start : needed) {
                    if (MimitArchive.cached(host.getCacheDir(), start) ||
                            (start.equals(latest) && network != null && !network.isActiveNetworkMetered())) {
                        automatic.add(start);
                    }
                }
            }
            host.runOnUiThread(() -> {
                if (closed || request != estimate) return;
                pending = needed;
                if (!automatic.isEmpty()) {
                    download(automatic);
                    return;
                }
                load.setEnabled(true);
                if (needed.isEmpty()) {
                    load.setVisibility(expandRange ? View.VISIBLE : View.GONE);
                    load.setText(R.string.history_expand);
                    status.setText(expandRange ? R.string.history_local : R.string.history_loaded);
                    return;
                }
                load.setText(missing == 0 ? R.string.history_cache : R.string.history_load);
                String size = missing == 0 ? host.getString(R.string.history_cached)
                        : host.getString(R.string.history_size, missing, missing * 50);
                status.setText(expandRange ? host.getString(R.string.history_local) + " " + size : size);
            });
        });
    }

    private void loadSelected() {
        List<LocalDate> selected = pending;
        if (expandRange) range.setProgress(INITIAL_RANGE);
        if (!selected.isEmpty()) download(selected);
    }

    private void download(List<LocalDate> starts) {
        ++estimate;
        load.setVisibility(View.VISIBLE);
        load.setText(R.string.history_busy);
        range.setEnabled(false);
        load.setEnabled(false);
        Background.IO.execute(() -> {
            int failed = 0;
            for (int i = 0; i < starts.size() && !closed; i++) {
                LocalDate start = starts.get(i);
                String label = host.getString(R.string.history_quarter, (start.getMonthValue()-1)/3+1, start.getYear());
                String progress = host.getString(R.string.history_loading, label, i + 1, starts.size());
                host.runOnUiThread(() -> { if (!closed) status.setText(progress); });
                try {
                    var days = MimitArchive.load(host.getCacheDir(), start, id);
                    db.importHistory(id, days);
                    db.setMeta(importedKey(start), "1");
                    host.runOnUiThread(() -> { if (!closed) refresh(); });
                } catch (Exception error) {
                    android.util.Log.w("FuelHere", "Archive " + label, error);
                    failed++;
                }
            }
            int failures = failed;
            host.runOnUiThread(() -> {
                if (closed) return;
                range.setEnabled(true);
                load.setEnabled(true);
                if (failures == 0) {
                    updateRange(false);
                } else {
                    pending = starts;
                    load.setText(R.string.history_load);
                    status.setText(host.getString(R.string.history_failed, failures, starts.size()));
                }
                refresh();
            });
        });
    }
}
