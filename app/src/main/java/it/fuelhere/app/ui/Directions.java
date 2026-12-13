package it.fuelhere.app.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;

/** Opens the phone's own maps app on a station, to get directions there. */
public final class Directions {
    private Directions() {}

    public static void open(Activity activity, double latitude, double longitude, String label) {
        String place = latitude + "," + longitude;
        Uri geo = Uri.parse("geo:" + place + "?q=" + place + "(" + Uri.encode(label.trim()) + ")");
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, geo));
        } catch (ActivityNotFoundException noMapsApp) {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://www.openstreetmap.org/directions?route=%3B" + latitude + "%2C" + longitude)));
        }
    }
}
