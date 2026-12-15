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

# Build the Android ARM64 OpenCL ICD loader before Gradle links llama.kt.
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${SDK_ROOT:?Android SDK location is required}"
export ANDROID_HOME="$SDK_ROOT"
if [[ ! -d "$SDK_ROOT/ndk/27.2.12479018" ]]; then
    sdkmanager 'ndk;27.2.12479018'
fi
bash libs/llama.kt/scripts/build-opencl.sh
test -s libs/llama.kt/llama-kt/src/main/jniLibs/arm64-v8a/libOpenCL.so
