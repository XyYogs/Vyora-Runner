#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
export ANDROID_NDK_ROOT=$(realpath "$1")
export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
TC="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
export PATH="$TC:$PATH"
CC="$TC/aarch64-linux-android26-clang"
AR="$TC/llvm-ar"
RANLIB="$TC/llvm-ranlib"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
PREFIX="$WORK/prefix"
SRC="$ROOT/app/src/main/assets/licenses/git"
OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
BUNDLE="$ROOT/runner-git-source"
mkdir -p "$PREFIX" "$SRC" "$OUT" "$BUNDLE"
cd "$WORK"
fetch() {
  curl --fail --location --retry 3 --proto '=https' "$1" -o "$2"
  echo "$3  $2" | sha256sum -c -
  cp "$2" "$BUNDLE/"
}
fetch https://cdn.kernel.org/pub/software/scm/git/git-2.52.1.tar.xz git-2.52.1.tar.xz 2c85e1fabf6000f732657999d015562ca8af2c988723625ef8d0ba0a8e494b39
fetch https://github.com/curl/curl/releases/download/curl-8_24_0/curl-8.24.0.tar.xz curl-8.24.0.tar.xz fc2186817a3966cc99567da5d7284bcd5ed0538d654a634f666ebeeeebe4b174
fetch https://github.com/openssl/openssl/releases/download/openssl-3.6.5/openssl-3.6.5.tar.gz openssl-3.6.5.tar.gz a2157c2830efdec3788939b00c9b0638306d3f0bbb76dc4832ee503bb397df98
tar xf git-2.52.1.tar.xz
tar xf curl-8.24.0.tar.xz
tar xf openssl-3.6.5.tar.gz
JOBS=4
(
  cd openssl-3.6.5
  ./Configure android-arm64 -D__ANDROID_API__=26 no-shared no-tests --prefix="$PREFIX" --libdir=lib
  make -j"$JOBS"
  make install_sw
)
(
  cd curl-8.24.0
  CC="$CC" AR="$AR" RANLIB="$RANLIB" CFLAGS="-O2 -fPIC" CPPFLAGS="-I$PREFIX/include" LDFLAGS="-L$PREFIX/lib" PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig" \
  ./configure --host=aarch64-linux-android --prefix="$PREFIX" --disable-shared --enable-static \
    --with-openssl="$PREFIX" --with-zlib --without-libpsl --without-libidn2 \
    --without-nghttp2 --without-nghttp3 --without-ngtcp2 --without-brotli --without-zstd \
    --disable-ldap --disable-ldaps --without-libssh2 --without-librtmp \
    --disable-manual --disable-docs --without-ca-bundle --without-ca-path
  make -j"$JOBS"
  make install
)
(
  cd git-2.52.1
  make -j"$JOBS" git git-remote-http CC="$CC" AR="$AR" RANLIB="$RANLIB" \
    CFLAGS="-O2 -fPIE" LDFLAGS="-pie" \
    SHELL_PATH=/system/bin/sh NO_GETTEXT=1 NO_ICONV=1 NO_EXPAT=1 \
    NO_PERL=1 NO_PYTHON=1 NO_TCLTK=1 NO_NSEC=1 NO_OPENSSL=1 NO_PTHREADS=1 \
    CSPRNG_METHOD=arc4random \
    CURL_CONFIG="$PREFIX/bin/curl-config" CURL_CFLAGS="-I$PREFIX/include" \
    CURL_LDFLAGS="$PREFIX/lib/libcurl.a $PREFIX/lib/libssl.a $PREFIX/lib/libcrypto.a -lz -ldl" \
    prefix=/data/local/vyora-git
  cp git "$OUT/libgit_exec.so"
  cp git-remote-http "$OUT/libgit_remote_http_exec.so"
)
for f in "$OUT/libgit_exec.so" "$OUT/libgit_remote_http_exec.so"; do
  "$TC/llvm-strip" --strip-unneeded "$f"
  "$TC/llvm-readelf" -h -l -d "$f" > "$WORK/elf.txt"
  grep -q 'AArch64' "$WORK/elf.txt"
  grep -q '/system/bin/linker64' "$WORK/elf.txt"
  if grep 'NEEDED' "$WORK/elf.txt" | grep -Ev '\[(libc|libm|libdl|libz|liblog|libatomic)\.so\]'; then
    echo "Unexpected dynamic dependency: $f" >&2; exit 1
  fi
done
cp git-2.52.1/COPYING "$SRC/GIT-COPYING.txt"
cp curl-8.24.0/COPYING "$SRC/CURL-COPYING.txt"
cp openssl-3.6.5/LICENSE.txt "$SRC/OPENSSL-LICENSE.txt"
cp "$ROOT/scripts/build-git-android.sh" "$BUNDLE/"
cat > "$SRC/SOURCE.txt" <<'EOF'
Git 2.52.1 (GPL-2.0), curl 8.24.0 and OpenSSL 3.6.5.
Corresponding unmodified upstream archives and Android build recipe:
https://github.com/XyYogs/Vyora-Runner (branch fix/owner-git-0177)
GitHub Actions artifact: VYORA-git-corresponding-source.
Git HTTPS support uses statically linked curl/OpenSSL; Android system CA roots are supplied by the app.
EOF
