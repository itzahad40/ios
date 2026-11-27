package com.asoft.ios;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Announce mic: shared constants and settings. This app is also an Xposed / LSPosed module: in the apps
 * listed in {@link #PACKAGES} the module changes what AudioRecord.read() returns (see MicHook), so a
 * boosted live mic and/or an announcement file goes into their voice chats.
 *
 * To add an app: add its package here and in res/values/announce_arrays.xml (xposed_scope).
 */
final class Announce {
    private Announce() {}

    /** The announcement is kept as 48 kHz mono PCM16. */
    static final int RATE = 48000;

    /** The provider the hooked apps read their config and audio from (the debug .dev build has its own). */
    static final String[] AUTHORITIES = {"com.asoft.ios.announce", "com.asoft.ios.dev.announce"};

    static final Set<String> PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "com.discord",
            "com.instagram.android",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.starmakerinteractive.starmaker")));

    /** Boost: the real mic times the gain. File: the announcement instead of the mic. Mix: both. */
    static final int MODE_BOOST = 1, MODE_FILE = 2, MODE_MIX = 3;

    /** What the module reads, a snapshot. */
    static final class Cfg {
        final boolean enabled;
        final int mode;
        final float gain;
        final float fileGain;
        final boolean playing;

        Cfg(boolean enabled, int mode, float gain, float fileGain, boolean playing) {
            this.enabled = enabled;
            this.mode = mode;
            this.gain = gain;
            this.fileGain = fileGain;
            this.playing = playing;
        }

        Cfg withEnabled(boolean e) {
            return new Cfg(e, mode, gain, fileGain, playing);
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("announce", Context.MODE_PRIVATE);
    }

    static Cfg load(Context c) {
        SharedPreferences p = prefs(c);
        return new Cfg(p.getBoolean("enabled", false), p.getInt("mode", MODE_BOOST), p.getFloat("gain", 1f),
                p.getFloat("fileGain", 1f), AnnounceEngine.playing);
    }
}
