# Emulator run: 4 GB RAM, Pride and Prejudice

**This is an emulator, not a phone.** It shows how the app behaves over a long book with 4 GB of RAM. It does not stand in for a real low-end phone, which is the next run.

| | |
|---|---|
| Date | 8–9 December 2026 |
| Device | Android emulator (Pixel 8 Pro profile), Android 17 (API 37), arm64, 4 CPU cores, started with `-memory 4096` |
| Host | MacBook Pro, Apple M1 Pro |
| Build | Debug build (debug React Native runtime, JavaScript served by Metro) |
| Model | Whisper base: int8 encoder, merged decoder ([`onnx-community/whisper-base`](https://huggingface.co/onnx-community/whisper-base)) |
| Book | *Pride and Prejudice*, LibriVox solo reading by Annie Coleman, 13.42 h, joined into one 64 kbps AAC `.m4a` by `scripts/fetch-audiobook.sh` from [the LibriVox zip](https://archive.org/compress/solo_pride_librivox/formats=64KBPS%20MP3&file=/solo_pride_librivox.zip) |
| Status | **4.2 of 13.42 h transcribed (31%).** Paused; the full book has not been finished yet. |

## Memory: flat

![Memory over the first 2.1 hours of processing](emulator-4gb-pride-part1.png)

| | |
|---|---|
| Before the model loads | about 210 MB |
| Model load | 1.8 s |
| While transcribing | median 682 MB, peak 698 MB |
| Drift | **+4 MB** over 2.1 h of processing (4.1 h of audio); the goal is under 50 MB |

Memory is total PSS from `dumpsys meminfo`, sampled every 30 s by `scripts/measure.sh`. Drift is the median of the last hour minus the median from 15 minutes to 1 h 15 min.

The 15-minute medians rose from 670 to 687 MB in the first 75 minutes, then settled back to 678–683 MB. That looks like warm-up rather than a leak; a full-length run will confirm it.

About 680 MB is more than the model needs. The debug build carries the debug React Native runtime and a Metro connection, so a release build should sit lower; that has not been measured yet.

Files: [`emulator-4gb-pride-part1-working.csv`](emulator-4gb-pride-part1-working.csv) is the processing period used for the chart and drift. [`emulator-4gb-pride-part1.csv`](emulator-4gb-pride-part1.csv) is the raw log, which kept sampling for six hours after the stall described below. [`emulator-4gb-pride-part2.csv`](emulator-4gb-pride-part2.csv) covers the first minutes after the resume.

## Resume: no lost or repeated text

This is one resume, not a repeated-kill test.

The app was replaced with a new build in the middle of the book (`adb install -r`, which kills it), and the emulator was then restarted. The app could not start properly until the Mac had memory free again and the emulator was cold-booted. On that launch the job picked up from its checkpoint at 4.11 h by itself.

At the join, the segment before the resume ends at 14,798.8 s and the next one starts at 14,798.8 s, with no gap and no repeated text. `scripts/check_transcript.py` passes on all 3,194 segments up to 4.16 h.

## A hang it found, and the fix

At 4.11 h the run stopped making progress, but the app stayed alive, so nothing crashed and nothing was reported.

- **What happened.** The emulator was probably short of memory: one garbage collection just before took 6.8 s, and 730 MB of its swap was in use when checked 15 minutes later. (The Mac itself had 8.5 GB of swap in use when checked the next morning.) Android's AAC decoder logged `Failed to receive buffer from bufferpool` and never returned audio again.
- **Why the app hung.** The decode loop in `PcmStream` waited for output with no limit, so a decoder that stopped answering meant waiting forever at almost zero CPU.
- **The fix** (commit `ea39d26`). If the decoder produces nothing for 10 seconds, `PcmStream` replaces it and seeks back to the last audio it decoded. After three replacements in a row with no output, the job fails cleanly, so it can be resumed later instead of hanging. `StallWatchTest` covers the stall detection. The decoder replacement itself has not yet run on a device, because that needs a decoder that actually hangs.

A real phone under memory pressure can lose a decoder the same way, so this applies beyond the emulator.

## Speed: limited by the host, not meaningful yet

| Period | Speed |
|---|---|
| Start to 4.11 h, Mac plugged in | about 2× real time (RTF 0.50) |
| After the resume, Mac on battery and still swapping | 0.45× real time (RTF 2.2) |

The emulator shares the Mac's CPU and memory with everything else on it, so these numbers say more about the laptop than the app. Speed will be measured on the phone.

## Still to do

- Finish the book on the emulator (needs the Mac on power).
- Run `scripts/kill-test.sh` for repeated random kills.
- The same run on a real 4 GB phone, then a word-level comparison with desktop Whisper (`scripts/accuracy.py`).
