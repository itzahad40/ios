package com.asoft.ios;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import java.io.IOException;

/**
 * The hooked apps (Telegram, Discord, ...) read from this provider:
 *  - call("get_config"): on/off, mode, gains, playing
 *  - openFile(".../stream"): a pipe that carries the announcement, 48 kHz mono PCM16
 * Only the control app itself and the packages in {@link Announce#PACKAGES} may.
 */
public class AnnounceProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        if (getContext() == null) {
            return false;
        }
        AnnounceFight.recover(getContext());      // two prefs reads: the track is loaded at the first call
        return true;
    }

    private boolean allowed() {
        String caller = getCallingPackage();
        if (caller == null) {                         // no package: only this app's own process
            return Binder.getCallingUid() == Process.myUid();
        }
        return caller.equals(getContext().getPackageName()) || Announce.PACKAGES.contains(caller);
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!allowed() || getContext() == null) {
            return null;
        }
        if ("get_config".equals(method)) {
            AnnounceEngine.init(getContext());
            Announce.Cfg c = Announce.load(getContext());
            Bundle b = new Bundle();
            b.putBoolean("enabled", c.enabled);
            b.putInt("mode", c.mode);
            b.putFloat("gain", c.gain);
            b.putFloat("fileGain", c.fileGain);
            b.putBoolean("playing", c.playing);
            return b;
        }
        return null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) {
        if (!allowed()) {
            throw new SecurityException("Announce: caller not allowed");
        }
        AnnounceEngine.init(getContext());
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            AnnounceEngine.attachSink(new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]));
            return pipe[0];
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues v, String s, String[] a) {
        return 0;
    }
}
