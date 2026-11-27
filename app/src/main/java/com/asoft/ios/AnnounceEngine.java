package com.asoft.ios;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

/**
 * The announcement player. The track is 48 kHz mono PCM16 in memory and goes in 20 ms chunks into a
 * pipe in real time; the pipe's other end is read inside the hooked app's AudioRecord.read (MicHook).
 */
final class AnnounceEngine {
    private AnnounceEngine() {}

    static volatile short[] pcm = new short[0];
    static volatile int pos;
    static volatile boolean playing;
    static volatile boolean loop;
    static volatile String trackName = "";
    /** Called on the main thread when the track, the playing state or the file changes. */
    static volatile Runnable listener;

    private static volatile OutputStream sink;
    private static boolean started;
    private static boolean inited;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Starts the player thread and reads the saved track (once). Called when the feature is used, not at app start. */
    static synchronized void init(Context ctx) {
        if (!inited) {
            inited = true;
            loadFromDisk(ctx.getApplicationContext());
        }
        ensureThread();
    }

    static int durationSec() {
        return pcm.length / Announce.RATE;
    }

    static void setTrack(Context ctx, short[] data, String name) {
        playing = false;
        pos = 0;
        pcm = data;
        trackName = name;
        saveToDisk(ctx.getApplicationContext());
        notifyState();
    }

    static void play() {
        if (pcm.length == 0) {
            return;
        }
        pos = 0;
        playing = true;
        notifyState();
    }

    static void stop() {
        playing = false;
        notifyState();
    }

    static void attachSink(OutputStream os) {
        OutputStream old = sink;
        sink = os;
        if (old != null) {
            try {
                old.close();
            } catch (IOException ignored) {
            }
        }
        ensureThread();
    }

    static void notifyState() {
        final Runnable l = listener;
        if (l != null) {
            MAIN.post(l);
        }
    }

    private static void closeSink(OutputStream s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
        if (sink == s) {
            sink = null;
        }
    }

    private static synchronized void ensureThread() {
        if (started) {
            return;
        }
        started = true;
        Thread t = new Thread(AnnounceEngine::run, "Announce-engine");
        t.setDaemon(true);
        t.start();
    }

    private static void run() {
        final int chunk = Announce.RATE / 50;               // 20 ms
        final byte[] bytes = new byte[chunk * 2];
        long next = System.nanoTime();
        while (true) {
            OutputStream s = sink;
            if (s == null || !playing) {
                sleep(20, 0);
                next = System.nanoTime();
                continue;
            }
            short[] data = pcm;
            if (data.length == 0) {
                ended();
                continue;
            }
            int p = pos;
            if (p >= data.length && !loop) {
                ended();
                continue;
            }
            for (int i = 0; i < chunk; i++) {
                if (p >= data.length && loop) {
                    p = 0;
                }
                int v = p < data.length ? data[p++] : 0;
                bytes[2 * i] = (byte) v;
                bytes[2 * i + 1] = (byte) (v >> 8);
            }
            pos = p;
            try {
                s.write(bytes);
                s.flush();
            } catch (IOException e) {
                closeSink(s);
                continue;
            }
            next += 20_000_000L;
            long d = next - System.nanoTime();
            if (d > 0) {
                sleep(d / 1_000_000L, (int) (d % 1_000_000L));
            } else {
                next = System.nanoTime();
            }
        }
    }

    /** The track ran out (or there is none): back to idle, and Fight mode ends with it. */
    private static void ended() {
        playing = false;
        AnnounceFight.playbackEnded();
        notifyState();
    }

    private static void sleep(long ms, int nanos) {
        try {
            Thread.sleep(ms, nanos);
        } catch (InterruptedException ignored) {
        }
    }

    // ---- disk: the last track is still there after the app restarts ----

    private static void saveToDisk(Context ctx) {
        try {
            short[] data = pcm;
            byte[] bytes = new byte[data.length * 2];
            for (int i = 0; i < data.length; i++) {
                bytes[2 * i] = (byte) data[i];
                bytes[2 * i + 1] = (byte) (data[i] >> 8);
            }
            Files.write(new File(ctx.getFilesDir(), "announce.pcm").toPath(), bytes);
            Files.write(new File(ctx.getFilesDir(), "announce.name").toPath(), trackName.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }

    /** Whether a track is kept (in memory or saved), without reading it: the home screen only needs to know. */
    static boolean hasTrack(Context ctx) {
        return pcm.length > 0 || new File(ctx.getFilesDir(), "announce.pcm").length() > 0;
    }

    private static void loadFromDisk(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), "announce.pcm");
            if (!f.exists() || pcm.length > 0) {
                return;
            }
            byte[] b = Files.readAllBytes(f.toPath());
            short[] s = new short[b.length / 2];
            for (int i = 0; i < s.length; i++) {
                s[i] = (short) ((b[2 * i + 1] << 8) | (b[2 * i] & 0xFF));
            }
            pcm = s;
            File n = new File(ctx.getFilesDir(), "announce.name");
            trackName = n.exists() ? new String(Files.readAllBytes(n.toPath()), "UTF-8") : "saved track";
            notifyState();
        } catch (Exception ignored) {
        }
    }
}
