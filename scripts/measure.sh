#!/usr/bin/env bash
# Log the app's TOTAL PSS every 30 s to a CSV until Ctrl-C.
# Usage: scripts/measure.sh docs/results/<device>-<book>.csv
set -euo pipefail
PKG=dev.samiya.whisperdemo
out="${1:?usage: $0 out.csv}"
mkdir -p "$(dirname "$out")"
[[ -s "$out" ]] || echo "iso_time,total_pss_kb" > "$out"
echo "logging $PKG to $out every 30 s (Ctrl-C to stop)"
while true; do
  kb=$(adb shell dumpsys meminfo "$PKG" 2>/dev/null | awk '/TOTAL PSS:/ {print $3; exit} /^ *TOTAL / {print $2; exit}')
  if [[ -n "${kb:-}" ]]; then
    echo "$(date -u +%Y-%m-%dT%H:%M:%S),$kb" >> "$out"
    printf '\r%s  %s MB   ' "$(date +%H:%M:%S)" "$((kb / 1024))"
  else
    printf '\r%s  app not running   ' "$(date +%H:%M:%S)"
  fi
  sleep 30
done
