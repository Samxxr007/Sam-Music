# Tempo

Tempo is an Android music player with separate views for audio files you select and music you find on Audius.

- **On my phone** opens the Android file picker. Pick one or more audio files stored on your phone. Tempo remembers the selection. Use the menu next to a file to remove it from Tempo.
- **Online** searches for publicly streamable Audius tracks. This catalog is different from YouTube Music. The YouTube Music button opens the query in an external app or browser.
- Tap a track to play it and put the displayed tracks in the queue. Use the player or your Android media controls for playback while the screen is locked. If playback fails, retry the current track or skip to the next one.

## Build

Open this folder in Android Studio with Android SDK 35 and JDK 17 or newer. On macOS or Linux, run `./gradlew assembleDebug`. On Windows, run `gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/`. Tempo supports Android 8.0 or newer.

Online search uses the [Audius API](https://docs.audius.co/api/) and local playback uses Android's document picker and Media3.
