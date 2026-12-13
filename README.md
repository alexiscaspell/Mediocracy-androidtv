# Mediocracy for Android TV

Sideloadable fork of [Jellyfin Android TV](https://github.com/jellyfin/jellyfin-androidtv) (GPL-2.0) branded for Mediocracy.

This app talks to the same gateway as Jellyfin Web (`https://mediocracy.toast.com.ar`). Extra features call `/mediocracy/*` with your Jellyfin login token.

**v1 extras vs official Jellyfin TV**

- Unique `applicationId` (`ar.com.toast.mediocracy.tv`) so it can sit next to official Jellyfin
- Mediocracy name, icons, default server hint
- Subtitle offset in the **new** in-app player (OSD subtitles button). Timing is saved per title/track via `GET/PUT /mediocracy/subtitle-offsets` — shared with the web UI
- Offset applies to **text/external** cues (SRT/VTT/ASS). Image subs (PGS) generally cannot shift. Positive delay (subs later) is reliable; negative delay is best-effort on ExoPlayer

Torrent download and subtitle translate stay **web-only** in this release.

## Sideload (Fire TV / Android TV)

1. Enable **Apps from Unknown Sources** / **ADB debugging** on the device.
2. Build a debug APK (see below) or copy `app/build/outputs/apk/debug/*.apk`.
3. Install:

```shell
# USB or network ADB
adb connect <tv-ip>
adb install -r app/build/outputs/apk/debug/mediocracy-androidtv-v*-debug.apk
```

On Fire TV you can also copy the APK to the device and install with the **Downloader** app.

4. Open **Mediocracy**. The server field is prefilled with `https://mediocracy.toast.com.ar`. Sign in with the same user as the web app.
5. Play a title with **SRT** subtitles. Open the player overlay → subtitles icon → nudge offset. Kill the app and replay; the offset should return (and match web).

You do **not** need to uninstall official Jellyfin.

## Building

Requires JDK 17+ and the Android SDK (`ANDROID_HOME`).

```shell
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :app:assembleDebug
```

APK path: `app/build/outputs/apk/debug/`.

## Upstream

Keep `upstream` pointed at `https://github.com/jellyfin/jellyfin-androidtv.git` and merge release branches periodically for security fixes.
