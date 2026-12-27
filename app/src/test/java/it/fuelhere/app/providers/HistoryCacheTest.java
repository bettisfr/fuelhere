package it.fuelhere.app.providers;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class HistoryCacheTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File file(String name) throws IOException {
        File file = folder.newFile(name);
        Files.write(file.toPath(), new byte[10]);
        return file;
    }

    @Test public void clearsOnlyHistoryFiles() throws IOException {
        File quarter = file("2026_3_tr.tar.gz"), day = file("prezzo_alle_8-20261225.csv.gz");
        File abandoned = file("quarter123.part"), running = file("daily456.part");
        File foreign = file("fuel-france.json"), other = folder.newFolder("WebView");
        assertTrue(abandoned.setLastModified(System.currentTimeMillis() - 7200_000));

        assertEquals(30, HistoryCache.size(folder.getRoot()));
        assertTrue(HistoryCache.clear(folder.getRoot()));

        assertFalse(quarter.exists() || day.exists() || abandoned.exists());
        assertTrue(running.exists() && foreign.exists() && other.exists());
        assertEquals(0, HistoryCache.size(folder.getRoot()));
    }

    @Test public void missingDirectoryIsEmpty() {
        File missing = new File(folder.getRoot(), "none");
        assertEquals(0, HistoryCache.size(missing));
        assertTrue(HistoryCache.clear(missing));
    }
}
