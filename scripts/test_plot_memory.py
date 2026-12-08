"""Run: scripts/.venv/bin/python scripts/test_plot_memory.py"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from plot_memory import drift_mb  # noqa: E402

# (hours, MB) samples
flat = [(h / 120, 600 + (h % 3)) for h in range(0, 1200)]           # 10 h, noise only
leak = [(h / 120, 600 + h * 0.2) for h in range(0, 1200)]           # +240 MB over 10 h

assert abs(drift_mb(flat)) < 5, drift_mb(flat)
assert 200 < drift_mb(leak) < 260, drift_mb(leak)
assert drift_mb([(0.0, 500), (0.5, 510)]) == 0.0, "under 2 h of data: no drift claim"
print("plot_memory tests passed")
