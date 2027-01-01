# AGENTS.md: Bengali Voice-to-Text Android App

## Goal
One screen with two ways to get Bengali text, shown at the bottom:

1. **Record:** press, speak, watch the text appear, press **Stop** to finish.
2. **Attach file:** pick an audio file and it is transcribed automatically.

Everything runs on the phone, offline, using **tinyasr**.

**Out of scope:** accounts, settings, language picker, cloud calls, analytics, saving audio.
Do not add features that are not listed here.

## Version 2 (requested by the owner; overrides the sections below where they differ)
Editable result text, Copy and Share buttons beside Attach file, audio received through Android's share sheet (confirmed
before transcription), a higher Record button, and a picker that starts at recordings or the last used place. Version 1 is
git tag `v1.0`.

Version 2.2 adds on-device text history and removes stray dots after Bengali danda.

Version 2.1 adds an About dialog (developer, website, licences). The published app ID is `com.drmashiur.voicetext`; the
code package stays `com.example.voicetext`.

## Offline requirement (mandatory)
- The Bengali model and VAD file are **embedded in the APK** as assets. The app works
  from the first launch with no internet, including a fresh install in airplane mode.
- No first-run download, Play Asset Delivery, remote config, crash reporting or cloud fallback.
- Internet is needed only on the developer's computer, to fetch the source, tools and dependencies.
- If a dependency adds network permissions, remove them in `AndroidManifest.xml` with
  `tools:node="remove"` (`INTERNET`, `ACCESS_NETWORK_STATE`), and check the merged manifest.
- The final APK must contain `assets/bn.tzf` and `assets/silero_vad.onnx`. Verify this.

## Stack
- Kotlin, Jetpack Compose, single Activity, one ViewModel
- minSdk 26, latest stable targetSdk
- NDK r28 or newer (for 16 KB page size support), CMake, a thin JNI layer in C
- Rust stable (tinyasr is a Rust library with a C API)
- ABIs: `arm64-v8a` (phones) and `x86_64` (emulator)
- Package: `com.example.voicetext`
- Permission: `RECORD_AUDIO` only. No `INTERNET` permission.

## Library
- Repo: https://github.com/dkaraush/tinyasr
- Pin to commit `c2e03f26442ab2e4b9e14c3919a85eede2f86d84` (library version 10, Apache 2.0)
- **Read `include/tinyasr.h` before writing JNI code. It is the source of truth.**
- Model: `models/bn.tzf.gz` (Bengali, language code `"bn"`)
- Voice activity detection: `models/silero_vad.onnx.gz`

## Setup
```bash
git clone https://github.com/dkaraush/tinyasr third_party/tinyasr
git -C third_party/tinyasr checkout c2e03f26442ab2e4b9e14c3919a85eede2f86d84

rustup target add aarch64-linux-android x86_64-linux-android
cd third_party/tinyasr
cargo build --release --features c-api --target aarch64-linux-android
cargo build --release --features c-api --target x86_64-linux-android
cd ../..

mkdir -p app/src/main/assets
gunzip -c third_party/tinyasr/models/bn.tzf.gz > app/src/main/assets/bn.tzf
gunzip -c third_party/tinyasr/models/silero_vad.onnx.gz > app/src/main/assets/silero_vad.onnx
```
Output library: `third_party/tinyasr/target/<triple>/release/libtinyasr.a`.
Map `arm64-v8a` to `aarch64-linux-android` and `x86_64` to `x86_64-linux-android` in CMake.
Link it as an `IMPORTED STATIC` library, together with `log`, `m` and `dl`.

## Structure
```
app/src/main/
  cpp/            CMakeLists.txt, tinyasr_jni.c
  java/.../       MainActivity.kt, MainViewModel.kt, TinyAsr.kt,
                  AudioRecorder.kt, Transcript.kt
  assets/         bn.tzf, silero_vad.onnx
```

## Implementation rules

### Model loading
- On first launch, copy both assets to `filesDir` (copy to a temp file, then rename).
- Load with `tinyasr_load_file`. Do not pass gzipped files to the library.
- Load once, off the main thread. Disable Record until loading finishes.
- If loading fails, show the `err` string on screen.

### JNI
- Expose only: load, sessionNew, push, finish, sessionFree, fileNew, filePush, fileNext,
  fileFinish, fileProgress, fileFree, free.
- Return the JSON as `ByteArray` and decode it as UTF-8 in Kotlin. Do not use `NewStringUTF`,
  which expects modified UTF-8.
- Returned C strings are valid only until the next call on that object. Copy them immediately.

### Threads
- Objects are not thread-safe. Make **all** tinyasr calls on one dedicated inference thread.
- Record audio on a separate thread and pass chunks through a queue, so audio is not dropped.
- For speed, pin the inference thread to the big cores and call `tinyasr_set_threads`
  (sample code is in `tinyasr.h`). Do this after the basic version works.

### Audio
- `AudioRecord`, source `VOICE_RECOGNITION`, 16000 Hz, mono, `ENCODING_PCM_FLOAT`
- Push chunks of about 100 ms (1600 samples)

### Recognition flow
1. Record pressed: `tinyasr_session_new(models, "bn", NULL, 0, 0, err, len)`
2. For each chunk: `tinyasr_session_push`
3. Stop pressed: drain the queue, `tinyasr_session_finish`, then free the session

### File upload flow
1. **Attach file** opens the system picker (`ACTION_OPEN_DOCUMENT`, types `audio/*`).
   No storage permission is needed. Transcription starts as soon as a file is chosen.
2. Decode with `MediaExtractor` + `MediaCodec`, streaming. Never load the whole file into memory.
3. Convert to 16000 Hz mono float in [-1, 1]. Average the channels, and resample with an
   anti-aliasing (low-pass) resampler, not by dropping samples. Read the real sample rate,
   channel count and PCM encoding from the decoder's output format.
4. `tinyasr_file_new(models, "bn", 0, err, len)`
5. For each chunk: `tinyasr_file_push`, then call `tinyasr_file_next` until it returns NULL.
6. At end of file: `tinyasr_file_finish`, call `tinyasr_file_next` until NULL, then free.
7. Each `tinyasr_file_next` result is a JSON array of words, the same word format as below.
   Append them to the final text.

Rules:
- Support at least WAV, MP3, M4A/AAC and OGG/Opus (common for voice messages).
- `tinyasr_file_progress` counts audio **pushed**, not total file length. Compute the progress bar
  from `tinyasr_file_position` divided by the duration reported by `MediaExtractor`.
- Show a **Cancel** button. Stop between chunks and free the object.
- Disable Record while a file is processing, and Attach while recording.
- Unsupported or damaged file, or no audio track: show a clear message in Bengali, do not crash.
- Continue if the screen rotates.

### Events (JSON array from session push and finish)
| type | action |
|---|---|
| `commit` | Append `words` to the final text |
| `partial` | Replace the previous partial with `open` + `tail` |
| `replace` | Replace all final words with `words` |
| `eou` | Ignore |

Each word is `{"text","start","end"}`. Put a space before it unless it has `"join": true`.
After `finish`, clear the partial text.

### UI
- A large Record/Stop button in the middle, with an **Attach file** button below it
- Progress bar, file name and Cancel button during file transcription
- Scrollable, selectable text area at the bottom that follows new text
- Final text in normal color, partial text in gray
- A new recording or file clears the previous text
- UI labels in Bengali
- If microphone permission is denied, explain why it is needed
- Stop recording when the app goes to the background

## Build order (verify each step before the next)
1. Empty Compose app runs.
2. Rust library builds and links. `tinyasr_version()` returns 10.
3. Model loads on a device.
4. Feed a known 16 kHz Bengali WAV file and check the text.
5. Connect the microphone.
6. File transcription: WAV first, then MP3, M4A and OGG/Opus.
7. Finish the UI, then add thread tuning.

## Done when
- Fresh install on a real arm64 phone, with airplane mode on before first launch, works fully
- Bengali text appears while speaking and is finalized after Stop
- Ten record/stop cycles cause no crash and no steady memory growth
- A 3-minute recording does not drop audio
- WAV, MP3, M4A and OGG/Opus Bengali files transcribe offline, in mono and stereo
- A 30-minute file completes without running out of memory, and Cancel works
- `Transcript.kt` has unit tests for commit, partial, replace and join

## Measure and report
Model load time, peak RAM, processing time divided by audio length, APK size, and the phone model.
Upstream figures for RAM and speed are not guarantees.

## Licenses
Include the tinyasr Apache 2.0 license (code and models), Silero VAD MIT notice, and attribution
for the YODAS v3 training data (CC BY 3.0) in the app's notices file.

## Working rules
- If the API differs from this file, follow `tinyasr.h` and say what changed.
- Do not replace tinyasr with Android `SpeechRecognizer` or a cloud service.
- Do not report a step as working unless you ran it.
