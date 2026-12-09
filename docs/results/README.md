# Results

Every number in the main README comes from a file here. Each run records the device, its RAM and Android version, the book, the model, and the date.

| File | What |
|---|---|
| `model-load.md` | Model load times and the first transcription checks |
| `<device>-<book>.csv` / `.png` | Memory every 30 s over a full run, and its graph (`scripts/measure.sh`, `scripts/plot_memory.py`) |
| `kill-test-*.log` | Random kills during a run and the transcript check afterwards (`scripts/kill-test.sh`) |
| `accuracy.md` | Word error rate against desktop Whisper on one chapter (`scripts/accuracy.py`) |

## Book

*Pride and Prejudice* by Jane Austen, LibriVox solo reading by Annie Coleman, 13.42 h:

```bash
scripts/fetch-audiobook.sh 'https://archive.org/compress/solo_pride_librivox/formats=64KBPS%20MP3&file=/solo_pride_librivox.zip' pride-solo
```

## Runs

- [Emulator, 4 GB, Pride and Prejudice](emulator-4gb-pride.md): +4 MB over the first 4.1 h, three resumes with no lost text, and two decoder failures found, with recovery added. Book not finished yet.
