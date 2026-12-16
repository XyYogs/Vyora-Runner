#!/usr/bin/env bash
set -euo pipefail
# Runtime must be your own/open-source Android aarch64 PIE executable, not a desktop Linux binary.
# Usage: scripts/install-runtime.sh /path/to/android-node /path/to/npm-package [path/to/android-ffmpeg] [directory-of-dependent-so-files]
cd "$(dirname "$0")/.."
node=$(realpath "$1")
npm=$(realpath "$2")
libs=app/src/main/jniLibs/arm64-v8a
assets=app/src/main/assets
mkdir -p "$libs" "$assets/npm"
test -f "$npm/bin/npm-cli.js"
readelf -h "$node" | grep -q AArch64
readelf -l "$node" | grep -q '/system/bin/linker64'
cp "$node" "$libs/libnode_exec.so"
cp -a "$npm/." "$assets/npm/"
if [[ -n "${3:-}" ]]; then
  readelf -h "$3" | grep -q AArch64
  readelf -l "$3" | grep -q '/system/bin/linker64'
  cp "$3" "$libs/libffmpeg_exec.so"
fi
if [[ -n "${4:-}" ]]; then find "$4" -maxdepth 1 -type f -name "lib*.so" -exec cp {} "$libs/" \; ; fi
echo "Runtime files staged. Add their license notices, then build and test on ARM64 Android."
