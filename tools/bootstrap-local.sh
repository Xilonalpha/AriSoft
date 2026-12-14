#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${1:?Supply reviewed llama.kt commit SHA}"
[[ "$1" =~ ^[0-9a-f]{40}$ ]]
mkdir -p libs
if [[ ! -d libs/llama.kt/.git ]]; then git clone https://github.com/tensai-app/llama.kt libs/llama.kt; fi
git -C libs/llama.kt checkout --detach "$1"
git -C libs/llama.kt submodule update --init --recursive
bash libs/llama.kt/scripts/bootstrap.sh
