"""Word error rate of the app's transcript against desktop openai-whisper for one stretch of audio.

Usage:
  scripts/.venv/bin/python scripts/accuracy.py <book.m4a> <app-transcript.jsonl> <start_s> <end_s> [model]
Pull the app transcript first:
  adb exec-out run-as dev.samiya.whisperdemo cat files/job/transcript.jsonl > scripts/.cache/app.jsonl
"""
import json
import re
import subprocess
import sys

import jiwer
import numpy as np
import whisper


def norm(t: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9' ]", " ", t.lower())).strip()


def main(audio, app_jsonl, start_s, end_s, model="base"):
    start_s, end_s = float(start_s), float(end_s)
    raw = subprocess.run(
        ["ffmpeg", "-loglevel", "error", "-ss", str(start_s), "-to", str(end_s), "-i", audio,
         "-f", "s16le", "-ac", "1", "-ar", "16000", "-"], capture_output=True, check=True).stdout
    pcm = np.frombuffer(raw, np.int16).astype(np.float32) / 32768
    ref = whisper.load_model(model).transcribe(pcm, language="en", temperature=0, beam_size=None, best_of=None)["text"]
    hyp = []
    with open(app_jsonl, encoding="utf-8") as f:
        for line in f:
            s = json.loads(line)
            if start_s * 1e6 <= s["s"] < end_s * 1e6:
                hyp.append(s["t"])
    wer = jiwer.wer(norm(ref), norm(" ".join(hyp)))
    print(f"desktop words={len(norm(ref).split())} app words={len(norm(' '.join(hyp)).split())} WER={wer:.3f}")


if __name__ == "__main__":
    main(*sys.argv[1:])
