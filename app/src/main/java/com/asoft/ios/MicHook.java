package com.asoft.ios;

import android.app.Application;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * The LSPosed / EdXposed entry (assets/xposed_init). After a target app's AudioRecord.read() the
 * buffer gets the boosted live mic and/or the announcement.
 *
 * Only the Java AudioRecord API: an app that records with MediaRecorder or native OpenSL ES / AAudio
 * (WhatsApp calls, StarMaker's own engine) is not reached by this hook.
 *
 * This class runs inside the other apps. It reaches this app only through its content provider and
 * touches nothing of the emulator.
 */
public class MicHook implements IXposedHookLoadPackage {

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Announce.PACKAGES.contains(lpparam.packageName)) {
            return;
        }
        try {
            XposedBridge.hookAllMethods(AudioRecord.class, "read", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Injector.handle(param);
                    } catch (Throwable t) {
                        XposedBridge.log("Announce: hook error " + t);
                    }
                }
            });
            XposedBridge.log("Announce: AudioRecord.read hooked in " + lpparam.packageName);
        } catch (Throwable t) {
            XposedBridge.log("Announce: hook failed " + t);
        }
    }

    /** Changes the buffer AudioRecord.read just filled. */
    static final class Injector {
        private static boolean logged;

        static void handle(XC_MethodHook.MethodHookParam p) {
            Object result = p.getResult();
            if (!(result instanceof Integer)) {
                return;
            }
            int n = (Integer) result;
            if (n <= 0) {
                return;
            }
            Feed.start();
            Announce.Cfg c = Feed.cfg;
            if (!c.enabled) {
                return;
            }
            if (!(p.thisObject instanceof AudioRecord)) {
                return;
            }
            AudioRecord rec = (AudioRecord) p.thisObject;
            int ch = Math.max(1, rec.getChannelCount());
            int rate = rec.getSampleRate();
            int fmt = rec.getAudioFormat();
            Object[] a = p.args;
            boolean done = false;
            Object b = a[0];
            if (b instanceof short[]) {
                if (fmt == AudioFormat.ENCODING_PCM_16BIT) {
                    shorts((short[]) b, (Integer) a[1], n, ch, rate, c);
                    done = true;
                }
            } else if (b instanceof byte[]) {
                if (fmt == AudioFormat.ENCODING_PCM_16BIT) {
                    bytes((byte[]) b, (Integer) a[1], n, ch, rate, c);
                    done = true;
                }
            } else if (b instanceof float[]) {
                if (fmt == AudioFormat.ENCODING_PCM_FLOAT) {
                    floats((float[]) b, (Integer) a[1], n, ch, rate, c);
                    done = true;
                }
            } else if (b instanceof ByteBuffer) {
                if (fmt == AudioFormat.ENCODING_PCM_16BIT) {
                    direct((ByteBuffer) b, n, ch, rate, c);
                    done = true;
                }
            }
            if (done && !logged) {
                logged = true;
                XposedBridge.log("Announce: injecting mode=" + c.mode + " rate=" + rate + " ch=" + ch);
            }
        }

        static float mix(float mic, float inj, Announce.Cfg c) {
            float v;
            if (c.mode == Announce.MODE_BOOST) {
                v = mic * c.gain;
            } else if (c.mode == Announce.MODE_FILE) {
                v = inj;
            } else {
                v = mic * c.gain + inj;
            }
            return softLimit(v);
        }

        /** Straight up to 0.8, a soft knee above, 1.0 at most: a boosted voice does not hard-clip. */
        static float softLimit(float v) {
            float a = Math.abs(v);
            if (a <= 0.8f) {
                return v;
            }
            float l = 0.8f + 0.2f * (float) Math.tanh((a - 0.8f) / 0.2f);
            return v < 0f ? -l : l;
        }

        private static short toShort(float v) {
            return (short) (int) (v * 32767f);
        }

        private static float[] inject(int frames, int rate, Announce.Cfg c) {
            return c.mode >= Announce.MODE_FILE ? Feed.take(frames, rate) : null;
        }

        static void shorts(short[] arr, int off, int n, int ch, int rate, Announce.Cfg c) {
            int frames = n / ch;
            float[] inj = inject(frames, rate, c);
            for (int f = 0; f < frames; f++) {
                float j = inj != null ? inj[f] : 0f;
                for (int k = 0; k < ch; k++) {
                    int i = off + f * ch + k;
                    arr[i] = toShort(mix(arr[i] / 32768f, j, c));
                }
            }
        }

        static void bytes(byte[] arr, int off, int n, int ch, int rate, Announce.Cfg c) {
            int frames = (n / 2) / ch;
            float[] inj = inject(frames, rate, c);
            for (int f = 0; f < frames; f++) {
                float j = inj != null ? inj[f] : 0f;
                for (int k = 0; k < ch; k++) {
                    int o = off + (f * ch + k) * 2;
                    int s = (arr[o + 1] << 8) | (arr[o] & 0xFF);          // signed: the high byte keeps its sign
                    int r = toShort(mix(s / 32768f, j, c));
                    arr[o] = (byte) r;
                    arr[o + 1] = (byte) (r >> 8);
                }
            }
        }

        static void floats(float[] arr, int off, int n, int ch, int rate, Announce.Cfg c) {
            int frames = n / ch;
            float[] inj = inject(frames, rate, c);
            for (int f = 0; f < frames; f++) {
                float j = inj != null ? inj[f] : 0f;
                for (int k = 0; k < ch; k++) {
                    int i = off + f * ch + k;
                    arr[i] = mix(arr[i], j, c);
                }
            }
        }

        /** AudioRecord.read(ByteBuffer, ...) writes from index 0 of the data (the position is ignored). */
        static void direct(ByteBuffer bb, int n, int ch, int rate, Announce.Cfg c) {
            ByteBuffer d = bb.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            int frames = (n / 2) / ch;
            float[] inj = inject(frames, rate, c);
            for (int f = 0; f < frames; f++) {
                float j = inj != null ? inj[f] : 0f;
                for (int k = 0; k < ch; k++) {
                    int o = (f * ch + k) * 2;
                    d.putShort(o, toShort(mix(d.getShort(o) / 32768f, j, c)));
                }
            }
        }
    }

    /** Inside the hooked app: polls the config and gathers the announcement stream in a ring buffer. */
    static final class Feed {
        private static final int SRC_RATE = Announce.RATE;

        static volatile Announce.Cfg cfg = new Announce.Cfg(false, Announce.MODE_BOOST, 1f, 1f, false);
        private static volatile InputStream stream;
        private static volatile Uri streamUri;
        private static final AtomicBoolean STARTED = new AtomicBoolean(false);

        private static final short[] RING = new short[SRC_RATE * 2];
        private static long rd, wr, lastTake;
        private static double frac;
        private static final byte[] TMP = new byte[8192];

        static void start() {
            if (STARTED.compareAndSet(false, true)) {
                Thread t = new Thread(Feed::loop, "Announce-feed");
                t.setDaemon(true);
                t.start();
            }
        }

        private static void loop() {
            while (true) {
                try {
                    Application app = currentApplication();
                    if (app != null) {
                        Bundle b = null;
                        String found = null;
                        for (String auth : Announce.AUTHORITIES) {
                            try {
                                b = app.getContentResolver().call(Uri.parse("content://" + auth), "get_config", null, null);
                            } catch (Exception e) {
                                b = null;          // that build is not installed
                            }
                            if (b != null) {
                                found = auth;
                                break;
                            }
                        }
                        if (b != null) {
                            cfg = new Announce.Cfg(b.getBoolean("enabled"), b.getInt("mode"), b.getFloat("gain"),
                                    b.getFloat("fileGain"), b.getBoolean("playing"));
                            streamUri = Uri.parse("content://" + found + "/stream");
                        } else {
                            cfg = cfg.withEnabled(false);
                        }
                        boolean need = cfg.enabled && cfg.mode >= Announce.MODE_FILE;
                        if (need && stream == null && streamUri != null) {
                            ParcelFileDescriptor pfd = app.getContentResolver().openFileDescriptor(streamUri, "r");
                            if (pfd != null) {
                                synchronized (Feed.class) {
                                    rd = 0;
                                    wr = 0;
                                    frac = 0.0;
                                }
                                stream = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
                            }
                        } else if (!need && stream != null) {
                            closeStream();
                        }
                    }
                } catch (Throwable t) {
                    // the control app is closed or the provider is gone: leave the mic alone
                    cfg = cfg.withEnabled(false);
                    closeStream();
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ignored) {
                }
            }
        }

        /** The hooked app's Application (null while it is still starting). */
        private static Application currentApplication() {
            try {
                return (Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            } catch (Throwable t) {
                return null;
            }
        }

        private static void closeStream() {
            InputStream s = stream;
            stream = null;
            if (s != null) {
                try {
                    s.close();
                } catch (Exception ignored) {
                }
            }
        }

        /** Whatever the pipe holds (without blocking) into the ring. */
        private static void pump() {
            InputStream s = stream;
            if (s == null) {
                return;
            }
            try {
                int avail = s.available();
                while (avail > 0) {
                    int r = s.read(TMP, 0, Math.min(avail, TMP.length));
                    if (r <= 0) {
                        closeStream();
                        return;
                    }
                    int i = 0;
                    while (i + 1 < r) {
                        short v = (short) ((TMP[i + 1] << 8) | (TMP[i] & 0xFF));
                        RING[(int) (wr % RING.length)] = v;
                        wr++;
                        i += 2;
                    }
                    avail -= r;
                }
                if (wr - rd > RING.length) {
                    rd = wr - RING.length;
                }
            } catch (Exception e) {
                closeStream();
            }
        }

        /** `frames` mono samples at the target's rate, with the announcement volume. Short of data: zeros. */
        static synchronized float[] take(int frames, int rate) {
            float[] out = new float[frames];
            long now = System.nanoTime();
            pump();
            if (lastTake != 0L && now - lastTake > 300_000_000L) {   // the recorder stopped and came back: drop the backlog
                rd = wr;
                frac = 0.0;
            }
            lastTake = now;
            double step = (double) SRC_RATE / rate;
            float g = cfg.fileGain / 32768f;
            double pos = frac;
            for (int i = 0; i < frames; i++) {
                long i0 = (long) pos;
                if (rd + i0 + 1 >= wr) {
                    break;
                }
                int a = RING[(int) ((rd + i0) % RING.length)];
                int b = RING[(int) ((rd + i0 + 1) % RING.length)];
                float t = (float) (pos - i0);
                out[i] = (a + (b - a) * t) * g;
                pos += step;
            }
            long used = (long) pos;
            rd += used;
            frac = pos - used;
            return out;
        }
    }
}
