package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** pocasolta: "Check for updates" reads GitHub's latest-release JSON. */
@RunWith(RobolectricTestRunner.class)
public class EpsilonUpdateTest {
    private static final String RELEASE = "{\"tag_name\":\"v20.2.6-pocasolta10\",\"body\":\"Notes\","
            + "\"assets\":[{\"name\":\"epsilon-source.zip\",\"size\":5,"
            + "\"browser_download_url\":\"https://github.com/o/r/releases/download/v20.2.6-pocasolta10/epsilon-source.zip\"},"
            + "{\"name\":\"Epsilon-20.2.6-pocasolta10.apk\",\"size\":39535457,\"digest\":\"sha256:ABCD\","
            + "\"browser_download_url\":\"https://github.com/o/r/releases/download/v20.2.6-pocasolta10/Epsilon-20.2.6-pocasolta10.apk\"}]}";

    @Test
    public void buildNumberFromTagOrName() {
        assertEquals(10, EpsilonUpdate.buildOf("v20.2.6-pocasolta10"));
        assertEquals(9, EpsilonUpdate.buildOf("Epsilon-20.2.6-pocasolta9.apk"));
        assertEquals(-1, EpsilonUpdate.buildOf("v20.2.6"));
        assertEquals(-1, EpsilonUpdate.buildOf(null));
    }

    @Test
    public void parsesLatestRelease() throws Exception {
        EpsilonUpdate.Release r = EpsilonUpdate.parse(RELEASE);
        assertEquals(10, r.code);
        assertEquals("20.2.6-pocasolta10", r.version);
        assertEquals("Notes", r.notes);
        assertEquals(39535457, r.size);
        assertEquals("abcd", r.sha256);
        assertEquals("https://github.com/o/r/releases/download/v20.2.6-pocasolta10/Epsilon-20.2.6-pocasolta10.apk", r.apkUrl);
    }

    @Test
    public void noDigestMeansNoHashCheck() throws Exception {
        EpsilonUpdate.Release r = EpsilonUpdate.parse(RELEASE.replace(",\"digest\":\"sha256:ABCD\"", ""));
        assertNull(r.sha256);
    }

    @Test
    public void releaseWithoutApkOrBuildIsRefused() {
        for (String json : new String[] {
                "{\"tag_name\":\"v20.2.6-pocasolta10\",\"assets\":[]}",
                RELEASE.replace("v20.2.6-pocasolta10\",\"body", "v20.2.6\",\"body").replace("-pocasolta10.apk\",\"size", ".apk\",\"size"),
                RELEASE.replace("https://github.com/o/r/releases/download/v20.2.6-pocasolta10/Epsilon", "http://x/Epsilon")}) {
            try {
                EpsilonUpdate.parse(json);
                fail(json);
            } catch (Exception expected) {
                // refused
            }
        }
    }

    @Test
    public void notesShownWithoutMarkdown() {
        assertEquals("English\n• New: a thing. Kept 5 * 3\n  • epsilon.apk: the app\nthe page (https://x.org/a)",
                EpsilonUpdate.plainNotes("## **English**\r\n- **New:** a thing. Kept 5 * 3\r\n  * `epsilon.apk`: the app\n[the page](https://x.org/a)"));
        assertEquals("", EpsilonUpdate.plainNotes(""));
    }
}
