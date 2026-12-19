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

    public enum Status { UNCHANGED, CHANGED, UNAVAILABLE }

    public record Result(Status status, FuelPrice offer) {}

    /** Blocking lookup; presentation is handled separately by format. */
    public static Result lookup(StationDatabase db, long id, FuelType type,
                                FuelMode service, long dailyReported, double displayedPrice, boolean displayedSelf) {
        try {
            FuelPrice offer = MimitLive.load(db, id, type, service);
            return compare(offer, dailyReported, displayedPrice, displayedSelf);
        } catch (Exception unavailable) {
            android.util.Log.w("FuelHere", "Price check failed for " + id, unavailable);
            return new Result(Status.UNAVAILABLE, null);
        }
    }

    public static Result compare(FuelPrice offer, long reported, double price, boolean self) {
        if (offer == null || offer.reportedAt() < reported) return new Result(Status.UNAVAILABLE, null);
        boolean unchanged = offer.reportedAt() == reported && offer.price() == price && offer.self() == self;
        return new Result(unchanged ? Status.UNCHANGED : Status.CHANGED, offer);
    }

    public static String format(Context context, Result result, Locale locale) {
        if (result.status() == Status.UNCHANGED) return context.getString(R.string.live_unchanged);
        if (result.status() == Status.UNAVAILABLE) return context.getString(R.string.live_unavailable);
        FuelPrice offer = result.offer();
        String date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                .withLocale(locale).withZone(ZoneId.of("Europe/Rome"))
                .format(Instant.ofEpochSecond(offer.reportedAt()));
        return context.getString(R.string.live_result, offer.price(), unit(offer.type()),
                context.getString(offer.self() ? R.string.fuel_self : R.string.fuel_attended), date);
    }
}
