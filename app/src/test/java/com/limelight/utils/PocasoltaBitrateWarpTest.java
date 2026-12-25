package com.limelight.utils;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

/** From the saved "Video frame pacing" to the encoder bitrate of the live requests, as Game.java wires it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class PocasoltaBitrateWarpTest {
    private String encoderFor(String pacing) {
        Context c = ApplicationProvider.getApplicationContext();
        ProfilesManager.getInstance().getOverlayingSharedPreferences(c).edit().putString(PreferenceConfiguration.FRAME_PACING_PREF_STRING, pacing).commit();
        PreferenceConfiguration p = PreferenceConfiguration.readPreferences(c);
        ShadowLog.clear();
        PocasoltaBitrate b = new PocasoltaBitrate(c, null, "192.0.2.1", "id", 60000, false, PocasoltaFavour.of(p.autoFavour), 120,
                p.framePacingWarpFactor, 2, null);
        assertEquals("the stream still asks for the bitrate picked", 60000, b.startBitrate());
        b.stop();
        for (ShadowLog.LogItem l : ShadowLog.getLogsForTag("EPSABR")) {
            int i = l.msg.indexOf("encoder=");
            if (i >= 0) {
                return l.msg.substring(i + 8, l.msg.indexOf(' ', i));
            }
        }
        return "none";
    }

    @Test
    public void liveRequestsMatchWhatApolloStartedWith() {
        assertEquals("46988", encoderFor("latency"));
        assertEquals("94988", encoderFor("warp"));
        assertEquals("190988", encoderFor("warp2"));
    }
}
