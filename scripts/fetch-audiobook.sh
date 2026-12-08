#!/usr/bin/env bash
# Download a LibriVox MP3 zip, join the chapters in order into one mono 64 kbps .m4a,
# print its length, and push it to the phone's Download folder.
# Usage: scripts/fetch-audiobook.sh <librivox-zip-url> <short-name>
# Record the book title and URL in docs/results/README.md.
set -euo pipefail
url="${1:?usage: $0 <zip-url> <name>}"
name="${2:?usage: $0 <zip-url> <name>}"
work="$(cd "$(dirname "$0")" && pwd)/.cache/books/$name"
mkdir -p "$work/mp3"
[[ -s "$work/book.zip" ]] || curl -fL --retry 3 -o "$work/book.zip" "$url"
unzip -oq "$work/book.zip" -d "$work/mp3"
find "$work/mp3" -iname '*.mp3' | sort | sed "s/'/'\\\\''/g; s/^/file '/; s/$/'/" > "$work/list.txt"
echo "$(wc -l < "$work/list.txt") chapters"
ffmpeg -loglevel error -y -f concat -safe 0 -i "$work/list.txt" -ac 1 -c:a aac -b:a 64k "$work/$name.m4a"
secs=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$work/$name.m4a")
printf '%s.m4a: %.2f hours, %s\n' "$name" "$(echo "$secs / 3600" | bc -l)" "$(du -h "$work/$name.m4a" | cut -f1)"
adb push "$work/$name.m4a" "/sdcard/Download/$name.m4a"
