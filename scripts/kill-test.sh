#!/usr/bin/env bash
# Kill the app at random points while it transcribes, relaunch it (it resumes by itself),
# then check the transcript for overlaps or duplicates.
# Usage: scripts/kill-test.sh <kills>      (debug build, job already running)
set -euo pipefail
PKG=dev.samiya.whisperdemo
n="${1:?usage: $0 <kills>}"
here="$(cd "$(dirname "$0")" && pwd)"
log="$here/../docs/results/kill-test-$(date +%Y%m%d-%H%M).log"
for i in $(seq 1 "$n"); do
  wait=$(( 60 + RANDOM % 541 ))
  echo "[$i/$n] waiting ${wait}s" | tee -a "$log"
  sleep "$wait"
  pid=$(adb shell pidof "$PKG" | tr -d '\r')
  if [[ -z "$pid" ]]; then echo "app not running; relaunching" | tee -a "$log"; else
    adb shell run-as "$PKG" kill -9 "$pid"
    echo "killed pid $pid at $(date +%H:%M:%S)" | tee -a "$log"
  fi
  sleep 3
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null
  echo "relaunched" | tee -a "$log"
done
sleep 60
adb exec-out run-as "$PKG" cat files/job/transcript.jsonl > "$here/.cache/kill-test-transcript.jsonl"
"$here/.venv/bin/python" "$here/check_transcript.py" "$here/.cache/kill-test-transcript.jsonl" | tee -a "$log"
