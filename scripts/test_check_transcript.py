"""Run: scripts/.venv/bin/python scripts/test_check_transcript.py"""
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent


def run(lines: str) -> int:
    with tempfile.NamedTemporaryFile("w", suffix=".jsonl", delete=False) as f:
        f.write(lines)
    return subprocess.run([sys.executable, str(HERE / "check_transcript.py"), f.name], capture_output=True).returncode


GOOD = '{"s":0,"e":5000000,"t":"one"}\n{"s":5000000,"e":9000000,"t":"two"}\n{"s":30000000,"e":31000000,"t":"three"}\n'
OVERLAP = '{"s":0,"e":5000000,"t":"one"}\n{"s":2000000,"e":6000000,"t":"two"}\n'
DUPLICATE = '{"s":0,"e":5000000,"t":"one"}\n{"s":0,"e":5000000,"t":"one"}\n'
SMALL_OVERLAP_OK = '{"s":0,"e":5000000,"t":"one"}\n{"s":4600000,"e":6000000,"t":"two"}\n'

assert run(GOOD) == 0, "good transcript should pass"
assert run(OVERLAP) == 1, "overlap should fail"
assert run(DUPLICATE) == 1, "duplicate should fail"
assert run(SMALL_OVERLAP_OK) == 0, "overlap under 0.5 s is allowed"
assert run("") == 1, "empty transcript should fail"
print("check_transcript tests passed")
