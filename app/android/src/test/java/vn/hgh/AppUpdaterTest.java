package vn.hgh;

import static org.junit.Assert.*;
import org.junit.Test;

public class AppUpdaterTest {
    @Test
    public void repeatDownloadsKeepApkExtensionWithoutReusingTheFile() {
        String name = "HGH-Android-v2026.12.26.2.apk";
        String first = AppUpdater.downloadName(name);
        assertTrue(first.startsWith("HGH-Android-v2026.12.26.2-"));
        assertTrue(first.endsWith(".apk"));
        assertNotEquals(first, AppUpdater.downloadName(name));
    }

    @Test
    public void comparesCalVerReleaseTagsAccurately() {
        assertTrue(AppUpdater.isNewer("v2026.12.24.2", "v2026.12.24.1"));
        assertTrue(AppUpdater.isNewer("v2026.12.24.10", "v2026.12.24.2"));
        assertTrue(AppUpdater.isNewer("v2027.1.1.1", "v2026.12.24.9"));
        assertFalse(AppUpdater.isNewer("v2026.12.24.2", "v2026.12.24.2"));
        assertFalse(AppUpdater.isNewer("v2026.12.24.1", "v2026.12.24.2"));
        assertFalse(AppUpdater.isNewer("", "v2026.12.24.2"));
        assertFalse(AppUpdater.isNewer(null, "v2026.12.24.2"));
    }
}
