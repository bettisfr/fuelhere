package it.fuelhere.app.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class StationMapTest {
    @Test public void servesOnlyTheMapsOwnFiles() {
        assertEquals("text/html", StationMap.assetType("/map/index.html"));
        assertEquals("application/javascript", StationMap.assetType("/map/leaflet.js"));
        assertEquals("text/css", StationMap.assetType("/map/map.css"));
        assertNull(StationMap.assetType("/map/../licenses/roboto.txt"));
        assertNull(StationMap.assetType("/map/sub/page.html"));
        assertNull(StationMap.assetType("/licenses/roboto.txt"));
        assertNull(StationMap.assetType("/map/LEAFLET-LICENSE"));
        assertNull(StationMap.assetType(null));
    }
}
