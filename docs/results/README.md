# Results

Every number in the main README comes from a file here. Each run records the device, its RAM and Android version, the book, the model, and the date.

| File | What |
|---|---|
| `model-load.md` | Model load times and the first transcription checks |
| `<device>-<book>.csv` / `.png` | Memory every 30 s over a full run, and its graph (`scripts/measure.sh`, `scripts/plot_memory.py`) |
| `kill-test-*.log` | Random kills during a run and the transcript check afterwards (`scripts/kill-test.sh`) |
| `accuracy.md` | Word error rate against desktop Whisper on one chapter (`scripts/accuracy.py`) |

## Book

Not chosen yet. Use an English LibriVox recording of 10 hours or more, and record its title and zip URL here.
