package com.asoft.ios;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Fight mode, the one switch for the announcement.
 *
 * ON: the master switch goes ON, the mode Mix (boosted live mic plus the announcement) and the
 * announcement starts. OFF: the announcement stops and the master switch and the mode are as they
 * were before. It ends by itself when a track that does not loop runs out. A track (a file or
 * TTS) has to exist first.
 */
final class AnnounceFight {
    private AnnounceFight() {}

    private static volatile boolean active;
    private static volatile Context app;

    static boolean active() {
        return active;
    }

    /** @return null when it started, else what is missing (shown to the user). */
    static synchronized String start(Context ctx) {
        app = ctx.getApplicationContext();
        AnnounceEngine.init(app);
        if (active) {
            return null;
        }
        if (AnnounceEngine.pcm.length == 0) {
            return "Fight mode needs an announcement first: choose an audio file or make one from text in Announce mic.";
        }
        SharedPreferences p = Announce.prefs(app);
        p.edit()
                .putBoolean("prevEnabled", p.getBoolean("enabled", false))
                .putInt("prevMode", p.getInt("mode", Announce.MODE_BOOST))
                .putBoolean("enabled", true)
                .putInt("mode", Announce.MODE_MIX)
                .putBoolean("fight", true)
                .apply();
        active = true;          // before play: the engine's end calls playbackEnded
        AnnounceEngine.play();
        return null;
    }

    static synchronized void end() {
        if (!active) {
            return;
        }
        active = false;
        AnnounceEngine.stop();
        restore();
    }

    /** The track ran out or was stopped by the engine: Fight mode ends with it. */
    static synchronized void playbackEnded() {
        if (active) {
            active = false;
            restore();
        }
    }

    /** The app was closed with Fight mode ON: put the earlier settings back (it is not running any more). */
    static synchronized void recover(Context ctx) {
        if (active) {
            return;
        }
        app = ctx.getApplicationContext();
        if (Announce.prefs(app).getBoolean("fight", false)) {
            restore();
        }
    }

    private static void restore() {
        Context c = app;
        if (c == null) {
            return;
        }
        SharedPreferences p = Announce.prefs(c);
        p.edit()
                .putBoolean("enabled", p.getBoolean("prevEnabled", false))
                .putInt("mode", p.getInt("prevMode", Announce.MODE_BOOST))
                .putBoolean("fight", false)
                .apply();
    }
}
