package it.fuelhere.app.ui;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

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
    private final List<TextView> periods = new ArrayList<>(), archives = new ArrayList<>();
    private static final int[] DAYS = {7, 30, 90, 365};
    private int period = 1, generation;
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
        FlowLayout row = sheet.chips();
        for (int days : DAYS) {
            periods.add(sheet.chip(row, host.getString(R.string.history_days, days), days == DAYS[period], v -> {
                period = periods.indexOf(v);
                refresh();
            }));
        }
        chart = new PriceChart(host, Locale.forLanguageTag(host.getString(R.string.app_language_tag)));
        sheet.body().addView(chart, -1, sheet.dp(158));
        stats = line();
        stats.setText(R.string.live_loading);
        line().setText(R.string.history_note);
        sheet.section(R.string.history_archive);
        status = line();
        status.setText(R.string.history_size);
        FlowLayout quarters = sheet.chips();
        LocalDate quarter = today.withDayOfMonth(1).minusMonths((today.getMonthValue()-1)%3);
        for (int i = 1; i <= 8; i++) {
            LocalDate start = quarter.minusMonths(i*3L);
            String label = host.getString(R.string.history_quarter, (start.getMonthValue()-1)/3+1, start.getYear());
            archives.add(sheet.chip(quarters, label, false, v -> download(start, label)));
        }
        sheet.show();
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
        int days = DAYS[period];
        FuelMode service = mode;
        for (int i = 0; i < periods.size(); i++) periods.get(i).setSelected(i == period);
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

    private void download(LocalDate start, String label) {
        for (TextView button : archives) button.setEnabled(false);
        status.setText(host.getString(R.string.history_loading, label));
        Background.IO.execute(() -> {
            int count;
            try {
                var days = MimitArchive.load(host.getCacheDir(), start, id);
                db.importHistory(id, days);
                count = (int) days.values().stream().filter(list -> list.stream().anyMatch(p -> p.type() == type)).count();
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Archive " + label, error);
                count = -1;
            }
            int available = count;
            host.runOnUiThread(() -> {
                if (!status.isAttachedToWindow()) return;
                for (TextView button : archives) button.setEnabled(true);
                if (available < 0) status.setText(R.string.history_failed);
                else {
                    status.setText(host.getString(R.string.history_loaded, label, available));
                    period = DAYS.length - 1;
                    refresh();
                }
            });
        });
    }
}
