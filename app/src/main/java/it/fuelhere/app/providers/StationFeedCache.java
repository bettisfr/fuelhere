package it.fuelhere.app.providers;

import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class StationFeedCache {
    private final AtomicFile file;

    StationFeedCache(File directory, String name) {
        file = new AtomicFile(new File(directory, "fuel-" + name + ".json"));
    }

    synchronized String read() throws IOException {
        return new String(file.readFully(), StandardCharsets.UTF_8);
    }

    synchronized void save(String body) throws IOException {
        FileOutputStream output = file.startWrite();
        try {
            output.write(body.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    static void reportFailure(IOException error) {
        android.util.Log.w("FuelHere", "Could not save station data", error);
    }
}
