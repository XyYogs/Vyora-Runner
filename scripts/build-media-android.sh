#!/usr/bin/env bash
# Standalone LGPL FFmpeg tools for Android ARM64, plus BSD WebP/Opus/OpenH264.
# Build from pinned upstream commits, no downloaded executable is trusted.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${1:?Android NDK directory required}"
TOOL="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$TOOL/aarch64-linux-android26-clang"
CXX="$TOOL/aarch64-linux-android26-clang++"
test -x "$CC"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
PREFIX="$WORK/prefix"
JOBS="${MEDIA_JOBS:-4}"
fetch() {
  git init -q "$2"
  git -C "$2" remote add origin "$1"
  git -C "$2" fetch --quiet --depth=1 origin "$3"
  git -C "$2" checkout -q --detach FETCH_HEAD
  test "$(git -C "$2" rev-parse HEAD)" = "$3"
}
fetch https://github.com/webmproject/libwebp.git "$WORK/webp" a4d7a715337ded4451fec90ff8ce79728e04126c
fetch https://github.com/xiph/opus.git "$WORK/opus" ddbe48383984d56acd9e1ab6a090c54ca6b735a6
git -C "$WORK/opus" tag v1.5.2
fetch https://github.com/cisco/openh264.git "$WORK/openh264" 652bdb7719f30b52b08e506645a7322ff1b2cc6f
fetch https://github.com/FFmpeg/FFmpeg.git "$WORK/ffmpeg" f46e514491172d15bd74b4abb1814cd2f05a763e
common=(-DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -DBUILD_SHARED_LIBS=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_INSTALL_LIBDIR=lib)
cmake -S "$WORK/webp" -B "$WORK/webp-build" "${common[@]}" -DWEBP_BUILD_ANIM_UTILS=OFF -DWEBP_BUILD_CWEBP=OFF -DWEBP_BUILD_DWEBP=OFF -DWEBP_BUILD_GIF2WEBP=OFF -DWEBP_BUILD_IMG2WEBP=OFF -DWEBP_BUILD_VWEBP=OFF -DWEBP_BUILD_WEBPINFO=OFF -DWEBP_BUILD_WEBPMUX=OFF -DWEBP_BUILD_EXTRAS=OFF -DWEBP_BUILD_LIBWEBPMUX=ON
cmake --build "$WORK/webp-build" --parallel "$JOBS"
cmake --install "$WORK/webp-build"
cmake -S "$WORK/opus" -B "$WORK/opus-build" "${common[@]}" -DOPUS_PACKAGE_VERSION=1.5.2 -DOPUS_BUILD_PROGRAMS=OFF -DOPUS_BUILD_TESTING=OFF
cmake --build "$WORK/opus-build" --parallel "$JOBS"
cmake --install "$WORK/opus-build"
# Build only the static Android ARM64 OpenH264 library (no Android demo apps).
# The NDK C++ runtime is linked statically so no extra runtime .so is needed.
make -C "$WORK/openh264" -j"$JOBS" OS=android ARCH=arm64 NDKROOT="$NDK" TARGET=android-26 PREFIX="$PREFIX" STATIC_LDFLAGS="-lc++_static -lc++abi -ldl -lm" install-static
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig:$PREFIX/lib64/pkgconfig"
export PKG_CONFIG_PATH=
# Android's pthread implementation is part of libc, not a separate libpthread.
sed -i -E 's/(^|[[:space:]])-lpthread([[:space:]]|$)/ /g' "$PREFIX"/lib/pkgconfig/*.pc
pkg-config --modversion libwebp libwebpmux opus openh264
pkg-config --static --cflags --libs libwebp libwebpmux opus openh264
# Validate the cross-link independently before running FFmpeg configure.
cat > "$WORK/probe.c" <<'C'
#include <webp/encode.h>
#include <webp/mux.h>
#include <opus/opus.h>
#include <wels/codec_api.h>
int main(void) {
  ISVCEncoder *encoder = 0;
  if (WelsCreateSVCEncoder(&encoder) != 0) return 1;
  WelsDestroySVCEncoder(encoder);
  return WebPGetEncoderVersion() + WebPGetMuxVersion() + (opus_get_version_string() == 0);
}
C
"$CC" "$WORK/probe.c" $(pkg-config --static --cflags --libs libwebp libwebpmux opus openh264) -lm -o "$WORK/probe"
cd "$WORK/ffmpeg"
./configure --prefix="$PREFIX" --target-os=android --arch=aarch64 --enable-cross-compile --sysroot="$TOOL/../sysroot" \
  --cc="$CC" --cxx="$CXX" --ld="$CC" --pkg-config="$(command -v pkg-config)" --ar="$TOOL/llvm-ar" --nm="$TOOL/llvm-nm" --ranlib="$TOOL/llvm-ranlib" --strip="$TOOL/llvm-strip" \
  --disable-shared --enable-static --enable-pic --disable-debug --disable-doc --disable-autodetect --disable-ffplay --disable-network \
  --enable-libwebp --enable-libopus --enable-libopenh264 --enable-zlib --pkg-config-flags=--static \
  --extra-cflags="-I$PREFIX/include" --extra-ldflags="-L$PREFIX/lib -L$PREFIX/lib64" --extra-libs="-lm" --extra-ldexeflags="-pie -Wl,-z,max-page-size=16384" || { tail -160 ffbuild/config.log; exit 1; }
grep -q '^#define CONFIG_LIBWEBP_ENCODER 1' config_components.h
grep -q '^#define CONFIG_LIBOPUS_ENCODER 1' config_components.h
grep -q '^#define CONFIG_LIBOPENH264_ENCODER 1' config_components.h
make -j"$JOBS" ffmpeg ffprobe
OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
LICENSES="$ROOT/app/src/main/assets/licenses/media"
mkdir -p "$OUT" "$LICENSES"
for name in ffmpeg ffprobe; do
  bin="$WORK/ffmpeg/$name"
  echo "Verifying Android executable: $name"
  "$TOOL/llvm-readelf" -h "$bin" > "$WORK/$name.header"
  "$TOOL/llvm-readelf" -l "$bin" > "$WORK/$name.segments"
  cat "$WORK/$name.header" "$WORK/$name.segments"
  grep -q AArch64 "$WORK/$name.header"
  grep -q '/system/bin/linker64' "$WORK/$name.segments"
  "$TOOL/llvm-readelf" -d "$bin" > "$WORK/$name.dynamic"
  cat "$WORK/$name.dynamic"
  if grep -Eq 'NEEDED.*(libopenh264|libc\+\+_shared)\.so' "$WORK/$name.dynamic"; then
    echo "Unexpected shared codec/C++ dependency in $name" >&2
    exit 1
  fi
  "$TOOL/llvm-strip" --strip-unneeded "$bin"
  install -m 755 "$bin" "$OUT/lib${name}_exec.so"
done
cp "$WORK/ffmpeg/COPYING.LGPLv2.1" "$LICENSES/FFmpeg-LGPL-2.1.txt"
cp "$WORK/webp/COPYING" "$LICENSES/libwebp-COPYING.txt"
cp "$WORK/webp/PATENTS" "$LICENSES/libwebp-PATENTS.txt"
cp "$WORK/opus/COPYING" "$LICENSES/opus-COPYING.txt"
cp "$WORK/openh264/LICENSE" "$LICENSES/openh264-LICENSE.txt"
cp "$NDK/sources/android/cpufeatures/NOTICE" "$LICENSES/ndk-cpufeatures-NOTICE.txt"
cat > "$LICENSES/SOURCE.txt" <<'SRC'
FFmpeg n7.1.3 (LGPL build, no GPL/nonfree option): https://github.com/FFmpeg/FFmpeg/tree/f46e514491172d15bd74b4abb1814cd2f05a763e
libwebp v1.5.0: https://github.com/webmproject/libwebp/tree/a4d7a715337ded4451fec90ff8ce79728e04126c
Opus v1.5.2: https://github.com/xiph/opus/tree/ddbe48383984d56acd9e1ab6a090c54ca6b735a6
OpenH264 v2.6.0 (BSD source, static Android library): https://github.com/cisco/openh264/tree/652bdb7719f30b52b08e506645a7322ff1b2cc6f
Build script: https://github.com/XyYogs/Vyora-Runner/blob/main/scripts/build-media-android.sh
Standalone tools are invoked as child processes; built without network protocols or libx264.
SRC
