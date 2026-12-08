"""Plot app memory (PSS) over a run and report drift.

Usage: scripts/.venv/bin/python scripts/plot_memory.py run.csv run.png ["Device, RAM, book"]
CSV rows: iso_time,total_pss_kb (from scripts/measure.sh).

Drift = median of the last hour minus median of hour 1 (from 15 min to 1 h 15 min, after warm-up).
"""
import csv
import statistics
import sys
from datetime import datetime


def drift_mb(samples):
    """samples: list of (hours_since_start, mb). Returns 0.0 with under 2 hours of data."""
    if not samples or samples[-1][0] - samples[0][0] < 2:
        return 0.0
    t0 = samples[0][0]
    end = samples[-1][0]
    base = [mb for h, mb in samples if 0.25 <= h - t0 < 1.25]
    last = [mb for h, mb in samples if h > end - 1]
    return statistics.median(last) - statistics.median(base)


def load(path):
    rows = []
    with open(path) as f:
        for r in csv.reader(f):
            if len(r) < 2 or not r[1].strip().isdigit():
                continue
            rows.append((datetime.fromisoformat(r[0].strip()), int(r[1]) / 1024))
    t0 = rows[0][0]
    return [((t - t0).total_seconds() / 3600, mb) for t, mb in rows]


def main(csv_path, png_path, label=""):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    s = load(csv_path)
    d = drift_mb(s)
    hours = [h for h, _ in s]
    mbs = [mb for _, mb in s]
    fig, ax = plt.subplots(figsize=(9, 3.6), dpi=150)
    ax.plot(hours, mbs, color="#1b2a47", linewidth=1.4)
    base = [mb for h, mb in s if 0.25 <= h < 1.25]
    if base:
        ax.axhline(statistics.median(base), color="#f97316", linestyle="--", linewidth=1, label="hour-1 median")
        ax.legend(loc="lower right", frameon=False)
    ax.set_xlabel("hours")
    ax.set_ylabel("PSS (MB)")
    ax.set_ylim(0, max(mbs) * 1.15)
    ax.spines[["top", "right"]].set_visible(False)
    ax.set_title(f"{label}  ·  {hours[-1]:.1f} h  ·  peak {max(mbs):.0f} MB  ·  drift {d:+.0f} MB", loc="left", fontsize=10)
    fig.tight_layout()
    fig.savefig(png_path)
    print(f"hours={hours[-1]:.2f} peak_mb={max(mbs):.0f} drift_mb={d:+.1f} -> {png_path}")


if __name__ == "__main__":
    main(*sys.argv[1:4])
