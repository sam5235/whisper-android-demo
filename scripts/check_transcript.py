"""Exit 1 if a transcript has overlapping or duplicated segments (what a bad resume would cause).

Usage: python scripts/check_transcript.py transcript.jsonl
"""
import json
import sys

TOLERANCE_US = 500_000


def main(path: str) -> int:
    prev = None
    n = 0
    with open(path, encoding="utf-8") as f:
        for lineno, line in enumerate(f, 1):
            if not line.strip():
                continue
            seg = json.loads(line)
            n += 1
            if prev is not None:
                if seg == prev:
                    print(f"line {lineno}: duplicate of previous segment: {seg}")
                    return 1
                if seg["s"] < prev["e"] - TOLERANCE_US:
                    print(f"line {lineno}: starts at {seg['s']} before previous end {prev['e']}")
                    return 1
            prev = seg
    if n == 0:
        print("empty transcript")
        return 1
    print(f"ok: {n} segments, last ends at {prev['e'] / 3.6e9:.2f} h")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
