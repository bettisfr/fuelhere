package it.fuelhere.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Owns the phone fix and reverse-geocoding requests on the main thread. */
final class PhoneLocation {
    record Fix(double latitude, double longitude) {}
    record Place(String name, String country, String region) {}

    private static final long FIX_TIMEOUT_MS = 12_000;
    private final Context context;
    private final LocationManager manager;
    private final Executor network;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LocationListener listener;
    private Runnable timeout;
    private int geocodeGeneration;

    PhoneLocation(Context context, Executor network) {
        this.context = context;
        this.network = network;
        manager = context.getSystemService(LocationManager.class);
    }

    boolean hasPermission() {
        return precisePermission() || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean precisePermission() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void cancel() {
        geocodeGeneration++;
        stopFix();
    }

    private void stopFix() {
        if (listener != null) {
            LocationListener old = listener;
            listener = null;
            manager.removeUpdates(old);
        }
        if (timeout != null) {
            main.removeCallbacks(timeout);
            timeout = null;
        }
    }

    void request(Consumer<Fix> ready, Runnable unavailable) {
        cancel();
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                if (listener != this) return;
                cancel();
                ready.accept(new Fix(location.getLatitude(), location.getLongitude()));
            }

            @Override
            @SuppressWarnings("deprecation") // Required by LocationListener before Android 11.
            public void onStatusChanged(String provider, int status, Bundle extras) {}
            @Override public void onProviderEnabled(String provider) {}
            @Override public void onProviderDisabled(String provider) {}
        };
        boolean precise = precisePermission();
        boolean listening = false;
        for (String provider : manager.getProviders(true)) {
            if (!LocationManager.NETWORK_PROVIDER.equals(provider) && !"fused".equals(provider)
                    && !(precise && LocationManager.GPS_PROVIDER.equals(provider))) continue;
            try {
                manager.requestLocationUpdates(provider, 0, 0, listener, Looper.getMainLooper());
                listening = true;
            } catch (IllegalArgumentException | SecurityException error) {
                android.util.Log.d("FuelHere", "Location provider unavailable: " + provider, error);
            }
        }
        if (listening) {
            timeout = () -> {
                cancel();
                unavailable.run();
            };
            main.postDelayed(timeout, FIX_TIMEOUT_MS);
        } else {
            cancel();
            unavailable.run();
        }
    }

    void resolve(double latitude, double longitude, Locale locale, Consumer<Place> ready) {
        if (!Geocoder.isPresent()) return;
        int request = ++geocodeGeneration;
        Geocoder geocoder = new Geocoder(context, locale);
        Consumer<List<Address>> resolved = addresses -> {
            if (addresses == null || addresses.isEmpty()) return;
            Address address = addresses.get(0);
            String name = address.getLocality() == null ? address.getSubAdminArea() : address.getLocality();
            Place place = new Place(name, address.getCountryCode(), address.getAdminArea());
            main.post(() -> {
                if (request == geocodeGeneration) ready.accept(place);
            });
        };
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            geocoder.getFromLocation(latitude, longitude, 1, resolved::accept);
        } else {
            network.execute(() -> {
                try {
                    @SuppressWarnings("deprecation") // Synchronous fallback before Android 13.
                    List<Address> addresses = geocoder.getFromLocation(latitude, longitude, 1);
                    resolved.accept(addresses);
                } catch (IOException error) {
                    android.util.Log.d("FuelHere", "Location name unavailable", error);
                }
            });
        }
    }
}
