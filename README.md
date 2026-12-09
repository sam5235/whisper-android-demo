# Whisper on a 4 GB Android phone

A React Native + Expo app that transcribes a full audiobook on the phone with OpenAI's Whisper model, running through ONNX Runtime from a Kotlin module. It works through the book 30 seconds at a time, so memory doesn't grow with the length of the book, and it saves progress after every window, so it picks up where it left off when Android kills it.

No cloud. The only network use is downloading the public model files on first run.

## Results

| Device | RAM | Book | Finished | Memory drift | Kills survived | Speed (RTF) | Model load (first / cached) | Words vs desktop Whisper |
|---|---|---|---|---|---|---|---|---|
| 4 GB phone | 4 GB | — | not yet measured | — | — | — | — | — |
| Pixel 8 Pro | 12 GB | — | not yet measured | — | — | — | — | — |
| [Emulator, 4 GB](docs/results/emulator-4gb-pride.md) (not a phone) | 4 GB | Pride and Prejudice, 13.4 h | 4.2 h so far | [+4 MB over 2.1 h](docs/results/emulator-4gb-pride.md) | 1 resume (reinstall + reboot); kill test not run | host-bound, see report | 1.8 s / — | — |

Every number in this table will link to a file in [`docs/results/`](docs/results/). Memory drift is the median memory in the last hour minus the median from 15 minutes to 1 h 15 min (skipping model load). The goal is under 50 MB. RTF (real-time factor) is processing time divided by audio time, so below 1.0 is faster than real time.

Checked so far, on a Mac with desktop ONNX Runtime (same Java API, same model files): the Kotlin audio features match official Whisper to within 0.002; "the quick brown fox jumps over the lazy dog" transcribes correctly; a silent window gives no text; and loading from the cached optimized model takes 147 ms against 653 ms the first time. See [`docs/results/model-load.md`](docs/results/model-load.md).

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
- **Resume, but not forever.** After a kill the app resumes by itself. If the job fails three times in a row without finishing a window, it stops retrying and shows the error. Starting with a different book or model asks before replacing the saved transcript.
- **Only small things cross the bridge.** JavaScript gets progress events and reads the transcript 50 lines at a time from disk. The memory graph keeps the last 240 samples (2 hours).

## Reproduce

Needs Android Studio (SDK), Node, Python 3, `ffmpeg`, and a phone with USB debugging on.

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
cd android && ./gradlew :whisper-transcriber:testDebugUnitTest            # JVM: 57 tests, incl. the real model
cd android && ./gradlew :whisper-transcriber:connectedDebugAndroidTest    # on a phone
npx jest
scripts/.venv/bin/python scripts/test_check_transcript.py
scripts/.venv/bin/python scripts/test_plot_memory.py
```

## Notes

- Android only.
- The debug APK is large (about 300 MB) because it carries every CPU type and the debug React Native runtime. A release build for one architecture is much smaller.
- Model: [`onnx-community/whisper-base`](https://huggingface.co/onnx-community/whisper-base) (int8 encoder and merged decoder), MIT licence. Tiny is available as a switch in the app.

## What's next

- Tiny vs base: speed against accuracy on a 4 GB phone.
- NNAPI vs XNNPACK, measured.
- A whisper.cpp version of the model step, for comparison.

## Licence

MIT. See [LICENSE](LICENSE).
