package it.fuelhere.app;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;

import it.fuelhere.app.data.Favorites;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.MapStation;
import it.fuelhere.app.data.OpeningHours;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.data.StationLists;
import it.fuelhere.app.map.Brands;
import it.fuelhere.app.net.Background;
import it.fuelhere.app.providers.MimitHours;
import it.fuelhere.app.ui.Directions;
import it.fuelhere.app.ui.FlowLayout;
import it.fuelhere.app.ui.FuelLabels;
import it.fuelhere.app.ui.HistorySheet;
import it.fuelhere.app.ui.HoursText;
import it.fuelhere.app.ui.LivePriceText;
import it.fuelhere.app.ui.Sheet;

final class StationDetails {
    private final Activity activity;
    private final FuelType fuel;
    private final FuelMode mode;
    private final Runnable pricesUpdated;
    private final Consumer<MapStation> showOnMap;
    private final DoubleFunction<String> distance;

    StationDetails(Activity activity, FuelType fuel, FuelMode mode, Runnable pricesUpdated,
                          Consumer<MapStation> showOnMap, DoubleFunction<String> distance) {
        this.activity = activity;
        this.fuel = fuel;
        this.mode = mode;
        this.pricesUpdated = pricesUpdated;
        this.showOnMap = showOnMap;
        this.distance = distance;
    }

    /** A station's details: price, address, declared hours and services, directions, map and star. */
    void show(StationLists.Ranked row) {
        MapStation station = row.station();
        String brand = Brands.name(station.brand());
        String title = brand != null ? brand : activity.getString(R.string.brands_unbranded);
        Sheet sheet = new Sheet(activity, title);
        LinearLayout body = sheet.body();
        Locale locale = Locale.forLanguageTag(activity.getString(R.string.app_language_tag));
        String place = station.address() + ", " + station.municipality();
        if (station.name() != null && !station.name().isBlank()) detail(body, station.name(), R.style.FuelText_Subhead, 2);
        detail(body, place, R.style.FuelText_Body_Muted, 14);

        // The price, large, with its service and age beside it.
        LinearLayout price = new LinearLayout(activity);
        price.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView value = new TextView(activity, null, 0, R.style.FuelText_SheetTitle);
        value.setTextSize(30);
        value.setTextColor(activity.getColor(R.color.fuel_accent));
        value.setText(station.priced() ? String.format(locale, "%.3f %s", station.price(),
                LivePriceText.unit(fuel)) : "–");
        price.addView(value);
        if (station.priced()) {
            TextView service = new TextView(activity, null, 0, R.style.FuelText_Tag);
            service.setText(activity.getString(station.self() ? R.string.fuel_self : R.string.fuel_attended));
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
            gap.setMarginStart(sheet.dp(10));
            price.addView(service, gap);
        }

        body.addView(price);
        String when = station.priced() ? activity.getString(R.string.map_reported, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale).withZone(java.time.ZoneId.of("Europe/Rome"))
                .format(java.time.Instant.ofEpochSecond(station.reportedAt()))) : activity.getString(R.string.map_no_price);
        if (!Double.isNaN(row.km())) when += " · " + distance.apply(row.km());
        detail(body, activity.getString(FuelLabels.fuelName(fuel)) + " · " + when, R.style.FuelText_Body_Muted, 4);

        addLiveCheck(sheet, station, fuel, mode, locale);
        sheet.section(R.string.hours_title);
        TextView status = detail(body, "…", R.style.FuelText_Subhead, 2);
        TextView today = detail(body, "", R.style.FuelText_Body_Muted, 8);
        FlowLayout services = new FlowLayout(activity, sheet.dp(6));
        body.addView(services);
        TextView phone = detail(body, "", R.style.FuelText_Subhead, 0);
        phone.setTextColor(activity.getColor(R.color.fuel_accent));
        phone.setPadding(0, sheet.dp(10), 0, 0);
        today.setVisibility(View.GONE);
        phone.setVisibility(View.GONE);
        StationDatabase db = StationDatabase.get(activity);
        Background.IO.execute(() -> {
            OpeningHours declared;
            try {
                declared = MimitHours.load(db, station.id());
            } catch (Exception error) {
                android.util.Log.w("FuelHere", "Opening hours of " + station.id() + " failed: " + error);
                declared = null;
            }

            OpeningHours hours = declared;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                if (hours == null) {
                    status.setText(R.string.hours_unknown);
                    return;
                }

                java.time.ZonedDateTime now = HoursText.now();
                OpeningHours.Status open = hours.status(now);
                String statusText = HoursText.status(activity, open);
                status.setText(open == OpeningHours.Status.OPEN || open == OpeningHours.Status.CLOSED
                        ? activity.getString(R.string.marked_status, statusText) : statusText);
                status.setTextColor(open == OpeningHours.Status.OPEN ? 0xff22a55a
                        : open == OpeningHours.Status.CLOSED ? 0xffe04040 : activity.getColor(R.color.fuel_muted));
                String todayText = HoursText.today(activity, hours, now);
                if (todayText != null) {
                    today.setText(todayText);
                    today.setVisibility(View.VISIBLE);
                }

                for (String name : hours.services()) {
                    TextView tag = new TextView(activity, null, 0, R.style.FuelText_Tag);
                    tag.setText(name);
                    services.addView(tag);
                }

                if (hours.phone() != null) {
                    phone.setText(activity.getString(R.string.hours_phone, hours.phone()));
                    phone.setVisibility(View.VISIBLE);
                    phone.setOnClickListener(view -> {
                        try {
                            activity.startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + hours.phone())));
                        } catch (android.content.ActivityNotFoundException ignored) { }
                    });
                }

            });
        });

        sheet.button(activity.getString(R.string.directions_short), true, 1, () ->
                Directions.open(activity, station.latitude(), station.longitude(), title + " " + station.name()));
        sheet.button(activity.getString(R.string.show_on_map_short), false, 1, () -> {
            sheet.dismiss();
            showOnMap.accept(station);
        });
        TextView[] star = new TextView[1];
        star[0] = sheet.button(Favorites.contains(activity, station.id()) ? "★" : "☆", false, 0, () -> {
            boolean now = Favorites.toggle(activity, station.id());
            star[0].setText(now ? "★" : "☆");
            star[0].setContentDescription(activity.getString(now ? R.string.favorite_remove : R.string.favorite_add));
            pricesUpdated.run();
        });
        star[0].setTextSize(20);
        star[0].setContentDescription(activity.getString(Favorites.contains(activity, station.id())
                ? R.string.favorite_remove : R.string.favorite_add));
        sheet.show();
    }

    private void addLiveCheck(Sheet sheet, MapStation station, FuelType type, FuelMode service, Locale locale) {
        FlowLayout actions = sheet.chips();
        TextView message = detail(sheet.body(), "", R.style.FuelText_Body_Muted, 4);
        message.setVisibility(View.GONE);
        StationDatabase db = StationDatabase.get(activity);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        priceAction(sheet, actions, R.drawable.ic_price_refresh, R.string.live_check, button -> {
            button.setEnabled(false);
            message.setVisibility(View.VISIBLE);
            message.setText(R.string.live_loading);
            Background.IO.execute(() -> {
                LivePriceText.Result outcome = LivePriceText.lookup(db, station.id(), type, service, station.reportedAt(),
                        station.price(), station.self());
                String result = LivePriceText.format(activity, outcome, locale);
                activity.runOnUiThread(pricesUpdated);
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || !button.isAttachedToWindow()) return;
                    button.setEnabled(true);
                    message.setText(result);
                    message.setVisibility(result.isEmpty() ? View.GONE : View.VISIBLE);
                });
            });
        });
        priceAction(sheet, actions, R.drawable.ic_price_history, R.string.history, v ->
                HistorySheet.show(activity, station.id(), station.address(), type, service, activity.getString(FuelLabels.fuelName(type)),
                        pricesUpdated));
    }

    private void priceAction(Sheet sheet, FlowLayout row, int icon, int label, View.OnClickListener action) {
        android.widget.ImageButton button = new android.widget.ImageButton(activity);
        button.setBackgroundResource(R.drawable.fuel_price_action);
        button.setImageResource(icon);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(sheet.dp(15), sheet.dp(10), sheet.dp(15), sheet.dp(10));
        button.setContentDescription(activity.getString(label));
        button.setTooltipText(activity.getString(label));
        button.setOnClickListener(action);
        row.addView(button, sheet.dp(48), sheet.dp(38));
    }

    private TextView detail(LinearLayout body, String text, int style, int bottomDp) {
        TextView line = new TextView(activity, null, 0, style);
        line.setText(text);
        line.setPadding(0, 0, 0, Math.round(bottomDp * activity.getResources().getDisplayMetrics().density));
        body.addView(line);
        return line;
    }

}
