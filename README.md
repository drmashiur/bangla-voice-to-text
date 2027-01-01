# ভয়েস টু টেক্সট — Offline Bangla Voice to Text

[![Build](https://github.com/drmashiur/bangla-voice-to-text/actions/workflows/build.yml/badge.svg)](https://github.com/drmashiur/bangla-voice-to-text/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/drmashiur/bangla-voice-to-text)](https://github.com/drmashiur/bangla-voice-to-text/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

An Android app that turns Bangla speech into text **entirely on the phone**. No internet, no account, no tracking.

Developed by **Mashiur Rahman, PhD** — [DrMashiur.com](https://drmashiur.com)

<p>
  <img src="docs/screenshots/main.png" alt="Main screen with transcribed Bangla text" width="270">
  <img src="docs/screenshots/about.png" alt="About dialog" width="270">
</p>

## Features

- Open ইতিহাস to view, select or delete original transcripts saved on this device from version 2.2 onward. Edits stay in the editor.
- Record and watch the text appear as you speak.
- Attach an audio file (WAV, MP3, M4A/AAC, OGG/Opus, FLAC).
- Share a recording to the app from your voice recorder or file manager.
- Edit the text, copy it, or share it to WhatsApp, Gmail and other apps.
- The speech model is inside the APK, so it works from the first launch in airplane mode.

## Download

Get the APK from the [latest release](https://github.com/drmashiur/bangla-voice-to-text/releases/latest), open it on
your phone and allow installation from that source. Needs Android 8.0 or newer (arm64 phone, or x86_64 emulator).

## Privacy

The app has no `INTERNET` permission, so it cannot send your audio or text anywhere. The only permission you are asked
for is the microphone. It saves transcript history in private storage until deleted, but does not save your recordings. Text leaves the app only when you copy or share it.

## Known limits

- **Text can go missing** in long recordings. Check important transcripts against the audio.
- **Live recording can fall behind** on slower processors. Audio is queued rather than dropped.
- Bangla only.

Word error rate measured on a Mac with the library's C API, on three ~10 minute recordings joined from the FLEURS
`bn_in` dev set (tinyasr commit `c2e03f2`):

| Recording | File, beam 4 | File, beam 1 (used) | Live |
|---|---|---|---|
| 1 | 24.2% | 18.1% | 15.4% |
| 2 | 13.2% | 13.9% | 12.0% |
| 3 | 16.9% | 16.6% | 15.4% |

The default beam width of 4 silently dropped about 90 words on recording 1, so file transcription uses beam 1.

## Build from source

Needs JDK 17, Android SDK (platform 37.2, NDK 29.0.14206865, CMake 3.31.6), Git and Rust via
[rustup](https://rustup.rs). Set `JAVA_HOME` and `ANDROID_HOME`, then:

```sh
./setup.sh                              # fetch tinyasr, build the native library, unpack the models (needs internet)
./gradlew assembleDebug                 # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintDebug   # unit tests and lint
./gradlew connectedDebugAndroidTest     # device tests; needs a device or emulator, uninstalls the app afterwards
```

For a signed release, point `VOICETEXT_KEYSTORE_PROPERTIES` at a file containing `storeFile`, `storePassword`,
`keyAlias` and `keyPassword` (default: `~/.voicetext-signing/keystore.properties`). Without it, `assembleRelease` uses
the debug key.

## Project layout

```
app/src/main/java/   Kotlin: screen, view model, recorder, audio decoder, resampler, sharing
app/src/main/cpp/    JNI layer over the tinyasr C API
app/src/test/        unit tests
app/src/androidTest/ device tests with real speech
AGENTS.md            original specification
setup.sh             fetches and builds tinyasr (pinned commit)
```

The speech recognition is done by [tinyasr](https://github.com/dkaraush/tinyasr).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md), the [code of conduct](CODE_OF_CONDUCT.md) and [SECURITY.md](SECURITY.md).
Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## License

[Apache License 2.0](LICENSE). Copyright 2026 Mashiur Rahman. Third-party components and data are listed in
[NOTICE](NOTICE).
