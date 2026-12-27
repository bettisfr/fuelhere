package it.fuelhere.app.ui;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.SeekBar;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.net.ConnectivityManager;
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
import it.fuelhere.app.providers.DailyPrices;
import it.fuelhere.app.providers.MimitLive;
import java.util.Collections;

public final class HistorySheet {
    private final Activity host;
    private final Sheet sheet;
    private final StationDatabase db;
    private final long id;
    private final FuelType type;
    private final PriceChart chart;
    private final TextView stats, status, downloadStatus;
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Rome"));
    private static final int[] DAYS = {7, 30, 90, 180, 365, 548, 730};
    private static final int INITIAL_RANGE = 2;
    private final SeekBar range;
    private final TextView interval;
    private final DateTimeFormatter dates;
    private int generation;
    private volatile int estimate;
    private volatile boolean closed;
    private FuelMode mode;
    private final Runnable pricesChanged;
    private volatile boolean allowMetered;

    public static void show(Activity host, long id, String address, FuelType type, FuelMode mode, String fuel, Runnable pricesChanged) {
        new HistorySheet(host, id, address, type, mode, fuel, pricesChanged);
    }

    private HistorySheet(Activity host, long id, String address, FuelType type, FuelMode mode, String fuel, Runnable pricesChanged) {
        this.host = host;
        this.pricesChanged = pricesChanged;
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
        TextView selection = line();
        selection.setVisibility(View.GONE);
        selection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        chart = new PriceChart(host, locale, selection, LivePriceText.unit(type));
        sheet.body().addView(chart, sheet.body().indexOfChild(selection), new LinearLayout.LayoutParams(-1, sheet.dp(158)));
        stats = line();
        stats.setMinLines(4);
        stats.setText(R.string.live_loading);
        line().setText(R.string.history_note);
        sheet.section(R.string.history_archive);
        var preferences = host.getSharedPreferences("history_downloads", Activity.MODE_PRIVATE);
        allowMetered = preferences.getBoolean("allow_metered", false);
        CheckBox metered = new CheckBox(host);
        metered.setText(R.string.history_allow_metered);
        metered.setSingleLine(false);
        metered.setPadding(metered.getPaddingLeft(), sheet.dp(8),
                metered.getPaddingRight(), sheet.dp(8));
        metered.setChecked(allowMetered);
        sheet.body().addView(metered, new LinearLayout.LayoutParams(-1, -2));
        // The sheet is as tall as its content, so keep room for the longest message: otherwise it
        // jumps each time the download line comes and goes.
        FrameLayout updates = new FrameLayout(host);
        TextView room = line(updates);
        room.setText(R.string.history_waiting_network);
        room.setMinLines(3);
        room.setVisibility(View.INVISIBLE);
        LinearLayout messages = new LinearLayout(host);
        messages.setOrientation(LinearLayout.VERTICAL);
        updates.addView(messages);
        sheet.body().addView(updates);
        status = line(messages);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        downloadStatus = line(messages);
        downloadStatus.setVisibility(View.GONE);
        metered.setOnCheckedChangeListener((button, checked) -> {
            allowMetered = checked;
            preferences.edit().putBoolean("allow_metered", checked).apply();
            updateRange();
        });

        range.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!bar.isEnabled()) return;
                updateRange();
                refresh();
            }
        });
        sheet.onDismiss(() -> closed = true);
        sheet.show();
        updateRange();
        Background.IO.execute(() -> {
            db.track(id);
            host.runOnUiThread(this::refresh);
        });
    }

    private TextView line() {
        return line(sheet.body());
    }

    private TextView line(ViewGroup parent) {
        TextView text = new TextView(host, null, 0, R.style.FuelText_Body_Muted);
        text.setPadding(0, sheet.dp(5), 0, sheet.dp(7));
        parent.addView(text);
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
                        data.min(), data.mean(), data.max(), LivePriceText.unit(type), data.median(), data.standardDeviation());
                if (Double.isFinite(data.change())) summary += host.getString(R.string.history_change,
                        data.change(), data.previousCount(), days);
                else summary += host.getString(R.string.history_no_comparison);
                stats.setText(summary);
            });
        });
    }

    private void updateRange() {
        int days = DAYS[range.getProgress()];
        String label = host.getString(R.string.history_range, dates.format(today.minusDays(days - 1L)), days);
        interval.setText(label);
        range.setContentDescription(label);
        int request = ++estimate;
        status.setText(R.string.history_busy);
        downloadStatus.setVisibility(View.GONE);
        range.postDelayed(() -> {
            if (active(request)) Background.IO.execute(() -> sync(request, days));
        }, 400);
    }

    private boolean active(int request) {
        return !closed && !host.isDestroyed() && request == estimate;
    }

    private boolean downloadsAllowed() {
        ConnectivityManager network = host.getSystemService(ConnectivityManager.class);
        return allowMetered || (network != null && !network.isActiveNetworkMetered());
    }

    private void checkDownload(int request) {
        if (!active(request) || !downloadsAllowed())
            throw new java.util.concurrent.CancellationException();
    }

    private void archiveProgress(int request, int percent) {
        if (!active(request)) throw new java.util.concurrent.CancellationException();
        downloadProgress(request, percent);
    }

    private void progress(int request, String label) {
        host.runOnUiThread(() -> {
            if (!active(request)) return;
            status.setText(host.getString(R.string.history_loading, label));
            downloadStatus.setVisibility(View.GONE);
        });
    }

    private void downloadProgress(int request, int percent) {
        host.runOnUiThread(() -> {
            if (!active(request)) return;
            downloadStatus.setVisibility(View.VISIBLE);
            if (percent >= 0) {
                downloadStatus.setText(host.getString(R.string.history_download_percent, percent));
            } else {
                downloadStatus.setText(percent == -1 ? R.string.history_downloading : R.string.history_processing);
            }
        });
    }

    private void redraw(int request) {
        host.runOnUiThread(() -> { if (active(request)) refresh(); });
    }

    private void sync(int request, int days) {
        if (!active(request)) return;
        int failed = 0;
        boolean deferred = false;
        int comparisonDays = days * 2;
        LocalDate first = today.minusDays(comparisonDays - 1L);
        try {
            // A live lookup is an observation for today, never for earlier days.
            List<FuelPrice> current = new ArrayList<>();
            for (FuelMode service : new FuelMode[]{FuelMode.SELF, FuelMode.ATTENDED}) {
                FuelPrice offer = MimitLive.load(db, id, type, service);
                if (offer != null) current.add(offer);
            }
            db.importLiveHistory(id, today.toEpochDay(), type, current);
            if (!current.isEmpty()) host.runOnUiThread(() -> { if (!host.isDestroyed()) pricesChanged.run(); });
            redraw(request);
        } catch (Exception error) {
            failed++;
            android.util.Log.w("FuelHere", "Current prices unavailable", error);
        }

        List<LocalDate> quarters = MimitArchive.quarters(today, comparisonDays);
        for (int i = 0; i < quarters.size(); i++) {
            if (!active(request)) return;
            LocalDate start = quarters.get(i);
            String key = "history:" + id + ":" + start;
            if (db.meta(key) != null) continue;
            if (!downloadsAllowed() && !MimitArchive.cached(host.getCacheDir(), start)) continue;
            LocalDate from = start.isBefore(first) ? first : start;
            LocalDate to = start.plusMonths(3).minusDays(1);
            progress(request, dates.format(from) + " – " + dates.format(to));
            try {
                var entries = MimitArchive.load(host.getCacheDir(), start, id, percent -> archiveProgress(request, percent), () -> checkDownload(request));
                db.importHistory(id, entries);
                db.setMeta(key, "1");
                redraw(request);
            } catch (java.util.concurrent.CancellationException cancelled) {
                deferred = true;
            } catch (Exception error) {
                failed++;
                android.util.Log.w("FuelHere", "Archive " + start, error);
            }
        }
        if (!active(request)) return;
        List<LocalDate> missing = new ArrayList<>();
        for (LocalDate day = today; !day.isBefore(first); day = day.minusDays(1)) {
            if (!active(request)) return;
            LocalDate quarter = day.withDayOfMonth(1).minusMonths((day.getMonthValue() - 1) % 3);
            if (db.meta("history:" + id + ":" + quarter) != null) continue;
            if (db.meta("daily:" + id + ":" + day) == null) missing.add(day);
        }
        // Import locally cached daily files even when fetching new ones is disabled.
        java.util.Set<LocalDate> available = new java.util.HashSet<>();
        boolean indexLoaded = false;
        if (missing.stream().anyMatch(day -> !DailyPrices.cached(host.getCacheDir(), day))) {
            try {
                available.addAll(DailyPrices.dates(first, today, () -> checkDownload(request)));
                indexLoaded = true;
            } catch (java.util.concurrent.CancellationException cancelled) {
                if (!active(request)) return;
            } catch (Exception error) {
                failed++;
                android.util.Log.w("FuelHere", "Daily index unavailable", error);
            }
        }
        for (int i = 0; i < missing.size(); i++) {
            LocalDate day = missing.get(i);
            if (!active(request)) return;
            boolean cached = DailyPrices.cached(host.getCacheDir(), day);
            if (!cached && !downloadsAllowed()) {
                LocalDate quarter = day.withDayOfMonth(1).minusMonths((day.getMonthValue() - 1) % 3);
                if (!indexLoaded || available.contains(day) || !quarter.plusMonths(3).isAfter(today)) deferred = true;
                continue;
            }
            if (!cached && !available.contains(day)) continue;
            progress(request, dates.format(day));
            try {
                var offers = DailyPrices.load(host.getCacheDir(), day, id,
                        percent -> archiveProgress(request, percent), () -> checkDownload(request));
                db.importHistory(id, Collections.singletonMap(day.toEpochDay(), offers));
                db.setMeta("daily:" + id + ":" + day, "1");
                if (i % 4 == 0) redraw(request);
            } catch (java.util.concurrent.CancellationException cancelled) {
                deferred = true;
            } catch (Exception error) {
                failed++;
                android.util.Log.w("FuelHere", "Daily prices " + day, error);
            }
        }
        int errors = failed;
        boolean waiting = deferred;
        host.runOnUiThread(() -> {
            if (!active(request)) return;
            downloadStatus.setVisibility(View.GONE);
            status.setText(waiting ? R.string.history_waiting_network :
                    errors == 0 ? R.string.history_loaded : R.string.history_failed);
            refresh();
        });
    }
}
