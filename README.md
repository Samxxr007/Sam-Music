<p align="center"><img src="docs/tempo-mark.svg" width="96" height="96" alt="Tempo app icon"></p>
<h1 align="center">Tempo</h1>
<p align="center">Play the music on your phone. Discover more on Audius.</p>
<p align="center"><a href="#download">Download</a> · <a href="#features">Features</a> · <a href="#build-from-source">Build from source</a> · <a href="#support">Support</a></p>

## Download

**[Download Tempo v1.0.0 for Android](https://github.com/Samxxr007/Sam-Music/releases/download/v1.0.0/Tempo-v1.0.0.apk)**

Tempo requires Android 8.0 or newer. Open the APK on your phone to install it. The first release is a debug-signed preview.

## Features

| On my phone | Online | Player |
| --- | --- | --- |
| Add one or more audio files with Android’s file picker. | Find publicly streamable Audius tracks by song or artist. | Play and pause, seek, skip, or jump to a track in the queue. |
| Play files stored on your phone without an internet connection. | Open the search in YouTube Music for tracks outside the Audius catalog. | Control playback from Android’s media notification and lock screen. |
| Keep your selected files in your Tempo library. | Search Audius without signing in. | Retry a failed track or skip to the next one. |

Start in **On my phone** and tap **Add audio files**, or switch to **Online** and search for an artist. Tapping a track puts the displayed tracks in your queue.

## Build from source

Open the project in Android Studio with JDK 17 or newer, Android SDK 35, and Android Build Tools 35.0.0.

```sh
./gradlew assembleDebug lintDebug
```

On Windows, use `gradlew.bat assembleDebug lintDebug`. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.

## Support

If a track fails, include your Android version, phone model, the error message, and whether the track came from your files or Audius. [Open an issue](https://github.com/Samxxr007/Sam-Music/issues/new).

Tempo uses [AndroidX Media3](https://developer.android.com/media/media3) for playback and the [Audius API](https://docs.audius.co/api/) for online search and streaming.
