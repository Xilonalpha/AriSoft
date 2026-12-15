#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
dest=app/src/main/assets/models/silero_vad.onnx
mkdir -p "$(dirname "$dest")"
tmp=$(mktemp "${dest}.XXXXXX")
trap 'rm -f "$tmp"' EXIT
curl --fail --location --proto '=https' --proto-redir '=https' \
  https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx -o "$tmp"
expected=b3e3a900c0d70e67b5e2b90a33ad856ee7947930
actual=$(git hash-object "$tmp")
[[ "$actual" == "$expected" ]] || { echo "Silero VAD integrity mismatch" >&2; exit 1; }
sha256sum "$tmp"
mv "$tmp" "$dest"
