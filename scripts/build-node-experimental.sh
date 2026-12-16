#!/usr/bin/env bash
# Experimental upstream Node cross-build. May require upstream Android fixes.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${1:?Usage: $0 /absolute/path/to/android-ndk v22.x.y}"
VERSION="${2:-v22.22.0}"
[[ "$VERSION" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 2
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"
curl --fail --location --retry 3 -O "https://nodejs.org/dist/$VERSION/node-$VERSION.tar.xz"
curl --fail --location --retry 3 -O "https://nodejs.org/dist/$VERSION/SHASUMS256.txt"
grep "  node-$VERSION.tar.xz$" SHASUMS256.txt | sha256sum -c -
tar -xf "node-$VERSION.tar.xz"
cd "node-$VERSION"
# Upstream requires an Android-aware source configuration; not a Linux/glibc build.
./android-configure "$NDK" 26 arm64
make -j"${BUILD_JOBS:-2}"
test -x out/Release/node
test -f deps/npm/bin/npm-cli.js
mkdir -p "$WORK/libs"
LIBCPP="$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so"
if test -f "$LIBCPP"; then cp "$LIBCPP" "$WORK/libs/"; fi
"$ROOT/scripts/install-runtime.sh" "$PWD/out/Release/node" "$PWD/deps/npm" "" "$WORK/libs"
mkdir -p "$ROOT/app/src/main/assets/licenses"
cp LICENSE "$ROOT/app/src/main/assets/licenses/node-LICENSE.txt"
echo 'Node runtime staged. FFmpeg is not included by this script.'
