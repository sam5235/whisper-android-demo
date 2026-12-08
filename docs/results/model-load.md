# Model load and first checks

## Desktop (development check, not a phone result)

Whisper base, int8 encoder + merged decoder, desktop ONNX Runtime 1.32.0 (macOS, Apple Silicon), CPU only, no XNNPACK. From `WhisperModelTest` on 2026-12-08:

| | Load time |
|---|---|
| First load (optimizes and saves the model) | 653 ms |
| Cached load (optimized file, no optimization) | 147 ms |

"The quick brown fox jumps over the lazy dog" (macOS `say`) transcribed correctly. A silent window returns no segments once the no-speech check is applied: without it, Whisper base writes `[BLANK_AUDIO]` three times.

## Phones

Not measured yet. Run `WhisperModelDeviceTest` and record load times and peak PSS here.
