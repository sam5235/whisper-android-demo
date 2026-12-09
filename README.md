![Long audiobooks in 4 GB of RAM: Whisper on Android](docs/images/hero.png)

# Whisper on Android, for long audiobooks

A React Native + Expo app that transcribes audiobooks on the device with OpenAI's Whisper model, running through ONNX Runtime from a Kotlin module.

- **Memory doesn't grow with the book.** It works through the audio 30 seconds at a time, in one reused buffer.
- **It survives being killed.** Progress is saved after every window, and the app picks up where it left off.
- **Nothing leaves the device.** The only network use is downloading the public model files on first run.

> **Status:** tested on an Android emulator with 4 GB of RAM, not on a real phone yet. The full 13.4-hour test book is still in progress.

## Force-stopped mid-book, then resumed

![The app is force-stopped at 4.95 hours into a book, reopened, and carries on from 4.95 hours](docs/images/resume.gif)

One take, in real time. The saved transcript was unchanged after the restart, and the next line started exactly where the last one ended.

## Results so far

Emulator with 4 GB of RAM, Whisper base, debug build, *Pride and Prejudice* (13.42 h). [Full report and raw logs](docs/results/emulator-4gb-pride.md).

| | |
|---|---|
| Book transcribed | 6.26 of 13.42 h, still in progress |
| Memory growth | +4 MB over the first 4.1 h of audio (goal: under 50 MB) |
| Memory in use | median 682 MB in the first run, 739 MB after the latest restart; highest reading 781 MB |
| Resumes checked | 3 (a force stop, and two restarts after a decoder failure), no lost or repeated text |
| Model load | 1.8 s |
| Speed | varies with the Mac running the emulator, so not a useful number yet |

![Memory stays level at about 680 MB over the first 4.1 hours of audio](docs/results/emulator-4gb-pride-part1.png)

Not measured yet: a full book, repeated random kills, a real 4 GB phone, a release build, and word accuracy against desktop Whisper.

Also checked, on a Mac with desktop ONNX Runtime and the same model files: the Kotlin audio features match official Whisper to within 0.002, and loading the cached optimized model takes 147 ms against 653 ms the first time. See [`model-load.md`](docs/results/model-load.md).

## How it works

```
JS (React Native)                     Kotlin (Expo Module + foreground service)
─────────────────                     ──────────────────────────────────────────
Pick file  ───────── start(uri) ────▶ TranscriptionService (foreground)
Progress, memory  ◀── events ──────── │ 1. PcmStream: MediaExtractor + MediaCodec,
graph, status                         │    any format → 16 kHz mono, streamed
Transcript view  ◀── readPage(n) ──── │ 2. A 30 s window in one reused buffer
(50 lines a page)                     │ 3. LogMel: Whisper's 80-bin log-mel in Kotlin
Stop / resume ────── stop() ────────▶ │ 4. WhisperModel: encoder + decoder (KV cache)
                                      │ 5. Append the window's text to transcript.jsonl
                                      │ 6. Then save the checkpoint
```

## Decisions and why

- **30-second windows in one reused buffer.** Whisper reads 30 s at a time anyway. Holding one window (480,000 floats, about 2 MB) instead of the book is what keeps memory flat. A 30-hour book decoded whole would be about 6.9 GB.
- **Text first, then the checkpoint.** Each window's text is appended and synced to disk, and only then is the checkpoint saved. If Android kills the app between the two, the next start cuts the transcript back to the last checkpoint and redoes that one window, so nothing is lost or duplicated. [`TranscriptionJobTest`](modules/whisper-transcriber/android/src/test/java/expo/modules/whispertranscriber/TranscriptionJobTest.kt) simulates exactly that kill.
- **ONNX Runtime settings.** Sessions are created once and reused. The CPU memory pool is off, because it grows and doesn't shrink. Memory patterns are off. XNNPACK is used on the CPU. On first load the optimized model is saved to disk, and later loads use that file, which avoids optimizing on the phone each time (a common cause of slow or hanging setup).
- **Android 15's 6-hour limit.** On Android 15 and later, foreground services of type `mediaProcessing` and `dataSync` get about 6 hours a day. A 10+ hour book will hit that limit, so the service stops cleanly when Android says time's up, and the next start resumes. Resuming is how a long book finishes, not an edge case.
- **Decoding follows openai-whisper.** Timestamp rules, non-speech token suppression (so silence doesn't become `[BLANK_AUDIO]`), and the no-speech skip (no-speech probability above 0.6 *and* average log-probability below −1) match the reference implementation. A sentence cut off at the end of a 30 s window is dropped, and the next window starts at the last finished segment, so nothing is cut in half.
- **A stuck decoder doesn't hang the job.** In testing, Android's audio decoder broke twice: once it went silent and the app waited forever, and once it threw an error that stopped the job. Now the app replaces the decoder after an error, or after 10 seconds with no audio, and continues from the last audio it read. After more than three failures in a row with no new audio, it stops with the progress saved. The failure counting is unit-tested; the replacement hasn't yet been triggered by a real failure.
- **Resume, but not forever.** After a kill the app resumes by itself. If the job fails three times in a row without finishing a window, it stops retrying and shows the error. Starting with a different book or model asks before replacing the saved transcript.
- **Only small things cross the bridge.** JavaScript gets progress events and reads the transcript 50 lines at a time from disk. The memory graph keeps the last 240 samples (2 hours).

## Reproduce

Needs Android Studio (SDK), Node, Python 3, `ffmpeg`, and an Android phone with USB debugging on, or an emulator.

```bash
npm install
npx expo run:android                       # build and install the dev app

# Optional: models for tests (the app downloads its own on first run)
scripts/download-models.sh base
python3 -m venv scripts/.venv && scripts/.venv/bin/pip install numpy openai-whisper matplotlib jiwer

# A long public-domain book (LibriVox), joined into one file and pushed to Downloads
scripts/fetch-audiobook.sh <librivox-zip-url> <short-name>

# In the app: pick the book, Start. In another terminal:
scripts/measure.sh docs/results/<device>-<book>.csv       # memory every 30 s
scripts/kill-test.sh 10                                    # random kills, then a transcript check
scripts/.venv/bin/python scripts/plot_memory.py docs/results/<device>-<book>.csv docs/results/<device>-<book>.png "<device>, <RAM>, <book>"
scripts/.venv/bin/python scripts/accuracy.py <book.m4a> <app.jsonl> <start_s> <end_s>
```

Tests:

```bash
cd android && ./gradlew :whisper-transcriber:testDebugUnitTest            # JVM: 64 tests, incl. the real model
cd android && ./gradlew :whisper-transcriber:connectedDebugAndroidTest    # on a phone
npx jest
scripts/.venv/bin/python scripts/test_check_transcript.py
scripts/.venv/bin/python scripts/test_plot_memory.py
```

## Notes

- Android only.
- The RTF (real-time factor) shown in the app is processing time divided by audio time, so below 1.0 is faster than real time. It doesn't yet include the time spent decoding audio.
- The debug APK is large (about 300 MB) because it carries every CPU type and the debug React Native runtime. A release build for one architecture is much smaller.
- Model: [`onnx-community/whisper-base`](https://huggingface.co/onnx-community/whisper-base) (int8 encoder and merged decoder), MIT licence. Tiny is available as a switch in the app.

## What's next

- Finish the full book, then run repeated random kills.
- The same test on a real 4 GB phone.
- Tiny vs base: speed against accuracy on a 4 GB phone.
- NNAPI vs XNNPACK, measured.
- A whisper.cpp version of the model step, for comparison.

## Licence

MIT. See [LICENSE](LICENSE).
