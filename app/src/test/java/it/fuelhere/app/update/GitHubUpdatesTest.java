package it.fuelhere.app.update;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GitHubUpdatesTest {
    @Test public void higherPartIsNewer() {
        assertTrue(GitHubUpdates.newer("0.1.0", "0.0.9"));
        assertTrue(GitHubUpdates.newer("1.0", "0.9.9"));
        assertTrue(GitHubUpdates.newer("0.0.10", "0.0.9"));
    }

    @Test public void sameOrLowerIsNotNewer() {
        assertFalse(GitHubUpdates.newer("0.1.0", "0.1.0"));
        assertFalse(GitHubUpdates.newer("0.1", "0.1.0"));
        assertFalse(GitHubUpdates.newer("0.0.9", "0.1.0"));
    }
}
