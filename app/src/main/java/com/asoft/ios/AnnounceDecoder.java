package com.asoft.ios;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Arrays;

/** mp3 / wav / aac / ogg / m4a to 48 kHz mono PCM16. */
final class AnnounceDecoder {
    private AnnounceDecoder() {}

    /** Longest track kept in memory (48 kHz mono: about 28 MB for 5 minutes). */
    private static final int MAX_SECONDS = 300;

    static short[] decode(Context ctx, Uri uri) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(ctx, uri, null);
        MediaCodec codec = null;
        try {
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0 || fmt == null) {
                throw new IllegalArgumentException("No audio track in this file");
            }
            ex.selectTrack(track);

            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            short[] buf = new short[rate * ch * 10];
            int len = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;

            while (!outputDone) {
                if (!inputDone) {
                    int ii = codec.dequeueInputBuffer(10_000);
                    if (ii >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10_000);
                if (oi >= 0) {
                    if (info.size > 0) {
                        ByteBuffer ob = codec.getOutputBuffer(oi);
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ShortBuffer sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                        int cnt = sb.remaining();
                        if (len + cnt > buf.length) {
                            buf = Arrays.copyOf(buf, Math.max(buf.length * 2, len + cnt));
                        }
                        sb.get(buf, len, cnt);
                        len += cnt;
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                    if ((long) len >= (long) MAX_SECONDS * rate * ch) {
                        outputDone = true;
                    }
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat nf = codec.getOutputFormat();
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            }
            return toMono48k(buf, len, rate, ch);
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            ex.release();
        }
    }

    /** Any channel count and rate to 48 kHz mono, by linear interpolation. */
    static short[] toMono48k(short[] buf, int len, int rate, int ch) {
        int frames = len / ch;
        if (frames <= 0) {
            return new short[0];
        }
        int outLen = (int) ((long) frames * Announce.RATE / rate);
        short[] out = new short[outLen];
        double step = (double) rate / Announce.RATE;
        for (int i = 0; i < outLen; i++) {
            double p = i * step;
            int i0 = Math.min((int) p, frames - 1);
            int i1 = Math.min(i0 + 1, frames - 1);
            float t = (float) (p - i0);
            float a = mono(buf, i0, ch);
            float b = mono(buf, i1, ch);
            int v = (int) (a + (b - a) * t);
            out[i] = (short) Math.max(-32768, Math.min(32767, v));
        }
        return out;
    }

    private static float mono(short[] buf, int frame, int ch) {
        int s = 0;
        for (int c = 0; c < ch; c++) {
            s += buf[frame * ch + c];
        }
        return (float) s / ch;
    }
}
