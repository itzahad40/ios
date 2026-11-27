package com.asoft.ios;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/**
 * Announce mic, the control panel: Fight mode, the master switch, the mode (boost / file / mix), the
 * mic gain and the announcement volume, the announcement (an audio file or text read aloud) and its
 * play and stop. What the apps in {@link Announce#PACKAGES} get is set here; the part inside them is
 * MicHook (enable this app as a module in LSPosed and add those apps to its scope).
 */
public class AnnounceActivity extends Activity {
    private static final int BG = Color.BLACK, TEXT = 0xfff5f5f7, DIM = 0xff8e8e93, LINE = 0xff26262a, RED = 0xffff5a50;
    private static final int REQ_PICK = 1;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private LinearLayout box;
    private TextView fightButton, status, track, gainLabel, fileGainLabel;
    private Switch enabled, keepAlive;
    private RadioGroup modes;
    private RadioButton boost, file, mix, hindi;
    private SeekBar gain, fileGain;
    private CheckBox loop;
    private EditText tts;
    private TextToSpeech speech;
    private boolean speechReady;
    private SharedPreferences prefs;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        box.addView(t);
        return t;
    }

    private TextView heading(String s) {
        TextView t = text(s, 13, DIM);
        t.setTypeface(MEDIUM);
        t.setPadding(dp(4), dp(26), dp(4), dp(8));
        return t;
    }

    private TextView capsule(String s, boolean outline, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setTypeface(MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setPadding(dp(20), dp(8), dp(20), dp(8));
        t.setOnClickListener(l);
        GradientDrawable g = round(outline ? Color.TRANSPARENT : TEXT, 22);
        if (outline) {
            g.setStroke(dp(1.2f), 0xff6e6e73);
        }
        t.setTextColor(outline ? TEXT : 0xff0b0b0d);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(outline ? 0x30ffffff : 0x30000000), g, round(Color.WHITE, 22)));
        return t;
    }

    private LinearLayout.LayoutParams full(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = Announce.prefs(this);
        AnnounceFight.recover(this);
        AnnounceEngine.init(getApplicationContext());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFitsSystemWindows(true);
        scroll.setVerticalScrollBarEnabled(false);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(20), dp(16), dp(28));
        scroll.addView(box);
        setContentView(scroll);

        TextView title = text("Announce mic", 25, TEXT);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        status = text("", 13, DIM);
        status.setPadding(0, dp(2), 0, dp(14));

        // ---- Fight mode ----
        fightButton = capsule("", false, v -> toggleFight());
        fightButton.setTextSize(20);
        fightButton.setMinHeight(dp(64));
        box.addView(fightButton, full(0));
        text("Fight mode turns the master switch ON, picks Mix (your boosted voice plus the announcement) and starts "
                + "the announcement. Off puts the earlier settings back.", 12.5f, DIM).setPadding(dp(4), dp(8), dp(4), 0);

        // ---- Switches ----
        heading("Injection");
        enabled = new Switch(this);
        enabled.setText("Master switch");
        enabled.setTextColor(TEXT);
        enabled.setTextSize(16);
        box.addView(enabled, full(0));
        keepAlive = new Switch(this);
        keepAlive.setText("Keep running in the background");
        keepAlive.setTextColor(TEXT);
        keepAlive.setTextSize(16);
        box.addView(keepAlive, full(6));

        heading("Mode");
        modes = new RadioGroup(this);
        modes.setOrientation(RadioGroup.VERTICAL);
        boost = radio("Boost: the real mic times the gain");
        file = radio("File: the announcement instead of the mic");
        mix = radio("Mix: the boosted mic and the announcement");
        box.addView(modes, full(0));

        gainLabel = text("", 14, TEXT);
        gainLabel.setPadding(0, dp(12), 0, 0);
        gain = new SeekBar(this);
        gain.setMax(70);
        box.addView(gain, full(0));
        fileGainLabel = text("", 14, TEXT);
        fileGainLabel.setPadding(0, dp(8), 0, 0);
        fileGain = new SeekBar(this);
        fileGain.setMax(30);
        box.addView(fileGain, full(0));

        // ---- Announcement ----
        heading("Announcement");
        track = text("", 14, DIM);
        box.addView(capsule("Choose an audio file (mp3, wav, m4a)", true, v -> pick()), full(10));
        LinearLayout playRow = new LinearLayout(this);
        playRow.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(playRow, full(10));
        TextView play = capsule("Play", false, v -> play());
        TextView stop = capsule("Stop", true, v -> {
            if (AnnounceFight.active()) {
                AnnounceFight.end();
            }
            AnnounceEngine.stop();
            refresh();
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1f);
        playRow.addView(play, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, -2, 1f);
        half2.leftMargin = dp(10);
        playRow.addView(stop, half2);
        loop = new CheckBox(this);
        loop.setText("Loop");
        loop.setTextColor(TEXT);
        box.addView(loop, full(6));

        heading("Announcement from text");
        tts = new EditText(this);
        tts.setHint("Type the announcement");
        tts.setHintTextColor(DIM);
        tts.setTextColor(TEXT);
        tts.setMinLines(2);
        box.addView(tts, full(0));
        RadioGroup lang = new RadioGroup(this);
        lang.setOrientation(RadioGroup.HORIZONTAL);
        hindi = new RadioButton(this);
        hindi.setText("Hindi");
        hindi.setTextColor(TEXT);
        hindi.setId(View.generateViewId());
        RadioButton en = new RadioButton(this);
        en.setText("English");
        en.setTextColor(TEXT);
        en.setId(View.generateViewId());
        lang.addView(hindi);
        lang.addView(en);
        hindi.setChecked(true);
        box.addView(lang, full(4));
        box.addView(capsule("Make the announcement", true, v -> makeTts()), full(6));

        text("In LSPosed: enable ASoftware iOS as a module, add the apps (Telegram, Discord, Instagram, WhatsApp, "
                + "StarMaker) to its scope and force-stop them. Only the Java AudioRecord is hooked: apps with their own "
                + "native audio engine are not reached.", 12.5f, DIM).setPadding(dp(4), dp(22), dp(4), 0);

        // ---- saved state back, then the listeners ----
        enabled.setChecked(prefs.getBoolean("enabled", false));
        keepAlive.setChecked(prefs.getBoolean("keepAlive", false));
        checkMode(prefs.getInt("mode", Announce.MODE_BOOST));
        gain.setProgress(Math.max(0, Math.min(70, Math.round((prefs.getFloat("gain", 1f) - 0.5f) * 10f))));
        fileGain.setProgress(Math.max(0, Math.min(30, Math.round(prefs.getFloat("fileGain", 1f) * 10f))));
        loop.setChecked(prefs.getBoolean("loop", false));
        AnnounceEngine.loop = loop.isChecked();
        gainLabels();

        enabled.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("enabled", on).apply();
            refresh();
        });
        keepAlive.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean("keepAlive", on).apply();
            AnnounceKeepAlive.set(this, on);
        });
        modes.setOnCheckedChangeListener((g, id) -> {
            int m = id == file.getId() ? Announce.MODE_FILE : id == mix.getId() ? Announce.MODE_MIX : Announce.MODE_BOOST;
            prefs.edit().putInt("mode", m).apply();
            refresh();
        });
        gain.setOnSeekBarChangeListener(seek(p -> {
            prefs.edit().putFloat("gain", 0.5f + p / 10f).apply();
            gainLabels();
        }));
        fileGain.setOnSeekBarChangeListener(seek(p -> {
            prefs.edit().putFloat("fileGain", p / 10f).apply();
            gainLabels();
        }));
        loop.setOnCheckedChangeListener((b, on) -> {
            AnnounceEngine.loop = on;
            prefs.edit().putBoolean("loop", on).apply();
        });

        speech = new TextToSpeech(this, st -> speechReady = st == TextToSpeech.SUCCESS);
        if (keepAlive.isChecked()) {
            AnnounceKeepAlive.set(this, true);
        }
    }

    private RadioButton radio(String s) {
        RadioButton r = new RadioButton(this);
        r.setText(s);
        r.setTextColor(TEXT);
        r.setId(View.generateViewId());
        modes.addView(r);
        return r;
    }

    private void checkMode(int m) {
        modes.check(m == Announce.MODE_FILE ? file.getId() : m == Announce.MODE_MIX ? mix.getId() : boost.getId());
    }

    private interface OnProgress {
        void on(int progress);
    }

    private static SeekBar.OnSeekBarChangeListener seek(OnProgress on) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) {
                    on.on(p);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        };
    }

    @Override
    protected void onResume() {
        super.onResume();
        AnnounceEngine.listener = this::refresh;
        refresh();
    }

    @Override
    protected void onPause() {
        AnnounceEngine.listener = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (speech != null) {
            speech.shutdown();
        }
        super.onDestroy();
    }

    // ---- fight mode, play ----

    private void toggleFight() {
        if (AnnounceFight.active()) {
            AnnounceFight.end();
        } else {
            String why = AnnounceFight.start(this);
            if (why != null) {
                toast(why);
            }
        }
        syncControls();
        refresh();
    }

    private void play() {
        Announce.Cfg c = Announce.load(this);
        if (AnnounceEngine.pcm.length == 0) {
            toast("Choose an audio file or make one from text first");
        } else if (!c.enabled) {
            toast("Turn the master switch ON");
        } else if (c.mode == Announce.MODE_BOOST) {
            toast("Choose the File or the Mix mode");
        } else {
            AnnounceEngine.play();
        }
    }

    /** Fight mode changed the master switch and the mode in the settings: the controls show them. */
    private void syncControls() {
        enabled.setChecked(prefs.getBoolean("enabled", false));
        checkMode(prefs.getInt("mode", Announce.MODE_BOOST));
    }

    // ---- an audio file ----

    private void pick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*");
        startActivityForResult(Intent.createChooser(i, "Choose an audio file"), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        String last = uri.getLastPathSegment();
        final String name = last == null ? "audio" : last.substring(last.lastIndexOf('/') + 1);
        track.setText("Decoding…");
        new Thread(() -> {
            try {
                short[] pcm = AnnounceDecoder.decode(getApplicationContext(), uri);
                AnnounceEngine.setTrack(getApplicationContext(), pcm, name);
            } catch (Exception e) {
                runOnUiThread(() -> {
                    toast("Could not decode: " + e.getMessage());
                    refresh();
                });
            }
        }, "Announce-decode").start();
    }

    // ---- text read aloud ----

    private void makeTts() {
        final String s = tts.getText().toString().trim();
        if (s.isEmpty()) {
            toast("Type the text first");
            return;
        }
        if (speech == null || !speechReady) {
            toast("The text-to-speech engine is not ready yet");
            return;
        }
        Locale locale = hindi.isChecked() ? new Locale("hi", "IN") : Locale.US;
        int r = speech.setLanguage(locale);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            toast("That language's voice is not installed (download its voice data in the Google text-to-speech settings)");
            return;
        }
        final File out = new File(getCacheDir(), "announce-tts.wav");
        if (out.exists()) {
            out.delete();
        }
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onError(String id) {
                runOnUiThread(() -> toast("Text to speech failed"));
            }

            @Override
            public void onDone(String id) {
                try {
                    short[] pcm = AnnounceDecoder.decode(getApplicationContext(), Uri.fromFile(out));
                    AnnounceEngine.setTrack(getApplicationContext(), pcm, "Text: " + (s.length() > 30 ? s.substring(0, 30) : s));
                } catch (Exception e) {
                    runOnUiThread(() -> toast("Could not decode the speech: " + e.getMessage()));
                }
            }
        });
        track.setText("Making the voice…");
        speech.synthesizeToFile(s, null, out, "announce");
    }

    // ---- display ----

    private void gainLabels() {
        gainLabel.setText(String.format(Locale.US, "Mic gain: x%.1f", 0.5f + gain.getProgress() / 10f));
        fileGainLabel.setText(String.format(Locale.US, "Announcement volume: x%.1f", fileGain.getProgress() / 10f));
    }

    private void refresh() {
        boolean fight = AnnounceFight.active();
        fightButton.setText(fight ? "FIGHT MODE: ON" : "FIGHT MODE: OFF");
        GradientDrawable g = round(fight ? RED : 0xff2c2c30, 22);
        fightButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff), g, round(Color.WHITE, 22)));
        fightButton.setTextColor(fight ? Color.WHITE : TEXT);
        Announce.Cfg c = Announce.load(this);
        track.setText(AnnounceEngine.pcm.length == 0 ? "No announcement yet"
                : AnnounceEngine.trackName + "  (" + AnnounceEngine.durationSec() + " s)");
        String m = c.mode == Announce.MODE_FILE ? "File" : c.mode == Announce.MODE_MIX ? "Mix" : "Boost";
        status.setText((c.enabled ? "ON" : "OFF") + "  ·  Mode: " + m + "  ·  " + (AnnounceEngine.playing ? "Playing" : "Idle"));
        if (enabled.isChecked() != c.enabled) {          // Fight mode ended by itself
            enabled.setChecked(c.enabled);
        }
        int want = c.mode == Announce.MODE_FILE ? file.getId() : c.mode == Announce.MODE_MIX ? mix.getId() : boost.getId();
        if (modes.getCheckedRadioButtonId() != want) {
            modes.check(want);
        }
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }
}
