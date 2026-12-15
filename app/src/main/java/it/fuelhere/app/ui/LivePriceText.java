package it.fuelhere.app.ui;

import android.content.Context;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import it.fuelhere.app.R;
import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelPrice;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.data.StationDatabase;
import it.fuelhere.app.providers.MimitLive;

public final class LivePriceText {
    private LivePriceText() {}

    public static String age(Context context, long days) {
        if (days == 0) return context.getString(R.string.price_age_today);
        if (days == 1) return context.getString(R.string.price_age_yesterday);
        return context.getString(R.string.price_age_days, days);
    }

    public static String unit(FuelType type) {
        return type == FuelType.CNG || type == FuelType.LNG ? "€/kg" : "€/l";
    }

    /** Blocking lookup shared by the station sheet and the map popup. */
    public static String lookup(Context context, StationDatabase db, long id, FuelType type,
                                FuelMode service, long dailyReported, Locale locale) {
        try {
            FuelPrice offer = MimitLive.load(db, id, type, service);
            if (offer != null && offer.reportedAt() >= dailyReported) {
                String date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                        .withLocale(locale).withZone(ZoneId.of("Europe/Rome"))
                        .format(Instant.ofEpochSecond(offer.reportedAt()));
                return context.getString(R.string.live_result, offer.price(), unit(type),
                        context.getString(offer.self() ? R.string.fuel_self : R.string.fuel_attended), date);
            }
        } catch (Exception unavailable) {
            android.util.Log.w("FuelHere", "Price check failed for " + id, unavailable);
        }
        return context.getString(R.string.live_unavailable);
    }
}
