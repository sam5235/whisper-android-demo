"""Write reference fixtures from official openai-whisper for the Kotlin tests.

Usage: scripts/.venv/bin/python scripts/make_fixtures.py [model-size]
All binaries are little-endian float32.
"""
import json
import shutil
import sys
from pathlib import Path

import numpy as np
import whisper
from whisper.tokenizer import get_tokenizer

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "modules/whisper-transcriber/android/src/test/resources"
size = sys.argv[1] if len(sys.argv) > 1 else "base"


def write_f32(name: str, arr) -> None:
    a = np.asarray(arr, dtype="<f4")
    (RES / name).write_bytes(a.tobytes())
    print(f"{name}: shape={a.shape} bytes={a.nbytes}")


def main() -> None:
    RES.mkdir(parents=True, exist_ok=True)

    filters = whisper.audio.mel_filters("cpu", 80).numpy()  # (80, 201)
    write_f32("mel_filters_80x201.bin", filters)

    rng = np.random.default_rng(7)
    t = np.arange(2 * 16000) / 16000
    signal = (0.5 * np.sin(2 * np.pi * 440 * t) + 0.05 * rng.standard_normal(t.size)).astype(np.float32)
    write_f32("mel_input.bin", signal)

    mel = whisper.log_mel_spectrogram(whisper.pad_or_trim(signal)).numpy()  # (80, 3000)
    write_f32("mel_golden.bin", mel)

    tok = get_tokenizer(multilingual=True)
    texts = [
        "Hello world.",
        " It's the author's book, isn't it?",
        " Chapter 12 begins in 1813.",
        " naïve café",
        " leading space",
    ]
    cases = [{"ids": tok.encode(s), "text": s} for s in texts]
    for c in cases:
        assert tok.decode(c["ids"]) == c["text"], c
    (RES / "tokenizer_cases.json").write_text(json.dumps(cases, ensure_ascii=False, indent=1))
    print("tokenizer_cases.json:", len(cases), "cases")

    suppress = sorted(set(tok.non_speech_tokens))
    (RES / "suppress_tokens.json").write_text(json.dumps(suppress))
    print("suppress_tokens.json:", len(suppress), "ids")

    src = ROOT / f"scripts/.cache/whisper-{size}/tokenizer.json"
    shutil.copyfile(src, RES / "tokenizer.json")
    print("tokenizer.json copied from", src.relative_to(ROOT))


if __name__ == "__main__":
    main()
