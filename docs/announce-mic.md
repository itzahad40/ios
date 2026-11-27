# Announce mic and Fight mode

This app is also an LSPosed / EdXposed module. In the apps listed in `Announce.PACKAGES` (Telegram, Discord, Instagram,
WhatsApp, StarMaker) the module changes what `AudioRecord.read()` returns, so a boosted live mic and/or an announcement
(an audio file or text read aloud) goes into their voice chats.

## Use
1. A rooted phone with Magisk and LSPosed (Zygisk or Riru).
2. Install the app, then LSPosed Manager > Modules > **ASoftware iOS**: enable it, add the apps you want to its scope,
   and force-stop them.
3. Open **Announce mic** (Settings on the home screen), choose an audio file or make one from text, set the mic gain.
4. **FIGHT MODE** (top of the home screen, and in Announce mic): ON turns the master switch ON, picks Mix (boosted live mic
   plus the announcement) and plays the announcement; OFF stops it and puts the earlier master switch and mode back. It ends
   by itself when a track that does not loop runs out.

## Limits
- Only the Java `AudioRecord` is hooked. Apps that record with `MediaRecorder` or a native engine (OpenSL ES / AAudio:
  WhatsApp calls, StarMaker's own engine) are not reached.
- The hooked app reads its config and the announcement from this app's content provider. On Android 11 and newer, package
  visibility can keep an app from seeing a provider of another app, and then nothing is injected. Android 9 and 10 are fine.
- One app at a time takes the announcement stream.
- The announcement is kept as 48 kHz mono in memory: 5 minutes at most (about 28 MB). It is loaded when Announce mic or
  Fight mode is first used, not at every start of the app.
- `app/libs/xposed-api-stubs.jar` holds compile-time stubs of the Xposed API (sources next to it); LSPosed supplies the real
  classes at run time and they are not packed into the APK.
- Not part of the iOS emulation: iOS in this app has no sound, so this feeds the Android apps, not what runs inside iOS.
