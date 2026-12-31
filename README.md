# ভয়েস টু টেক্সট (Bengali voice to text)

Offline Android app: record or attach an audio file, get Bangla text. The specification is `AGENTS.md`.

## Versions

| Version | Git tag | APK | Adds |
|---|---|---|---|
| 1.0 | `v1.0` | `releases/VoiceText-1.0.apk` | Record or attach a file, get Bangla text |
| 2.0 | `v2.0` | `releases/VoiceText-2.0.apk` | Editable text, Copy, Share, audio shared from other apps, higher record button, picker opens at recordings |

`releases/` is not in git. To rebuild an old version: `git checkout v1.0`, then build as below.

## Build

Needs JDK 17, Android SDK (platform 37.2, NDK 29.0.14206865, CMake 3.31.6) and Rust via rustup.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
./setup.sh                                  # fetch tinyasr, build libtinyasr.a, unpack models (needs internet)
./gradlew assembleRelease                   # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest lintDebug       # unit tests and lint
./gradlew connectedDebugAndroidTest         # needs a device or emulator; uninstalls the app afterwards
```

The release APK is signed with the **debug key**, for testing only.

## Differences from AGENTS.md

- File transcription uses beam width 1, not the default 4 (see below). Live recording uses the default.
- The JNI layer exposes `filePosition` instead of `fileProgress`, because the progress bar is computed from position.
  It also exposes `version` for the step 2 check.
- `AudioDecoder.kt` and `Resampler.kt` are added to the listed source files.
- Raw PCM (WAV) is read straight from `MediaExtractor`, without `MediaCodec`.
- AndroidX adds its own internal permission (`…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`). It is not a network or
  user-facing permission.

## Version 2 behaviour

- **File picker:** opens where the last file was picked, otherwise in the first recordings folder that exists. This is a
  hint to Android's picker; some phones' pickers may ignore it. No storage permission is used.
- **Sharing into the app:** audio is listed for confirmation and transcribed only after you press the button. Several
  files become one text, one paragraph each.
- **Sharing out:** Android's share sheet, plain text. The app never sends anything itself.
- **Draft:** the text and edits survive Android closing the app in the background, but not swiping it away from the
  recent apps list or restarting the phone.
- Starting a new recording, or attaching a file, still replaces the text without asking (as in version 1).

## Known limits (tinyasr commit c2e03f2, also the latest upstream on 2026-12-31)

Measured on a Mac with the plain C API, without app code, on three ~10 minute recordings joined from real speech
(FLEURS `bn_in` dev set, 0.5 s between clips). Word error rate:

| Recording | File, beam 4 | File, beam 1 | Live |
|---|---|---|---|
| 1 | 24.2% | 18.1% | 15.4% |
| 2 | 13.2% | 13.9% | 12.0% |
| 3 | 16.9% | 16.6% | 15.4% |

- **Text can go missing.** Beam 4 returned about 90 fewer words than the reference on recording 1. With synthetic
  speech the loss was larger, and beam 1 also lost some (up to 48 s of 590 s). Beam 1 reduces the problem but does
  not remove it.
- **Live mode can fall behind.** Ten minutes of audio took about 4 minutes on one Mac core (with other work running).
  On one synthetic recording it was still running after 10 minutes. Audio is queued, not dropped, but text would lag
  on a slower phone.

## Not yet verified

- A real arm64 phone: speed, peak RAM, big-core pinning, fresh install in airplane mode.
- Speaking into a live microphone (the emulator had no audio input).
- A 3-minute live recording with no dropped audio.
- WhatsApp and a real voice recorder app (neither is on the emulator; sharing was tested from the Files app).
- The longest run through the screen itself was partial: a 30-minute MP3 was checked for progress, rotation and
  Cancel. A full 30 minutes of audio was completed only in the device test, which feeds the library directly.
