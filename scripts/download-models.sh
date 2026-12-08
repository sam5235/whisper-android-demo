#!/usr/bin/env bash
# Download a public Whisper ONNX export (MIT licence) into scripts/.cache/whisper-<size>/.
# Files confirmed on 2026-12-08 in https://huggingface.co/onnx-community/whisper-base (and -tiny):
#   onnx/encoder_model_quantized.onnx, onnx/decoder_model_merged_quantized.onnx, tokenizer.json
# Usage: scripts/download-models.sh [base|tiny]
set -euo pipefail
size="${1:-base}"
case "$size" in base|tiny) ;; *) echo "usage: $0 [base|tiny]" >&2; exit 2 ;; esac
repo="onnx-community/whisper-$size"
out="$(cd "$(dirname "$0")" && pwd)/.cache/whisper-$size"
mkdir -p "$out"
for f in onnx/encoder_model_quantized.onnx onnx/decoder_model_merged_quantized.onnx tokenizer.json; do
  dest="$out/$(basename "$f")"
  if [[ -s "$dest" ]]; then echo "have $dest"; continue; fi
  echo "fetch $f"
  curl -fL --retry 3 -o "$dest.part" "https://huggingface.co/$repo/resolve/main/$f"
  mv "$dest.part" "$dest"
done
ls -l "$out"
