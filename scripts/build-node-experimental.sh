#!/usr/bin/env bash
# Experimental upstream Node cross-build for Android ARM64.
# Separates native host tools from the Android target compiler.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${1:?Usage: $0 /absolute/path/to/android-ndk v22.x.y}"
VERSION="${2:-v22.22.0}"
[[ "$VERSION" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 2
if [[ "${GITHUB_ACTIONS:-}" == true && -n "${RUNNER_TEMP:-}" ]]; then
  WORK="$RUNNER_TEMP/vyora-node-build"
  mkdir "$WORK"
else
  WORK="$(mktemp -d)"
fi
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"
curl --fail --location --retry 3 -O "https://nodejs.org/dist/$VERSION/node-$VERSION.tar.xz"
curl --fail --location --retry 3 -O "https://nodejs.org/dist/$VERSION/SHASUMS256.txt"
grep "  node-$VERSION.tar.xz$" SHASUMS256.txt | sha256sum -c -
tar -xf "node-$VERSION.tar.xz"
cd "node-$VERSION"

# Node's Android helper currently assigns the Android clang to both host and
# target toolsets. V8 host generators must use the Linux compiler, otherwise
# host objects are built against Bionic and fail on POSIX backtrace symbols.
python3.13 - <<'PY'
from pathlib import Path

path = Path("android_configure.py")
source = path.read_text()
source = source.replace(
    "import platform\nimport sys\nimport os\n",
    "import platform\nimport sys\nimport os\nimport shutil\n",
    1,
)
old = """os.environ['PATH'] += os.pathsep + toolchain_path + "/bin"
os.environ['CC'] = toolchain_path + "/bin/" + TOOLCHAIN_PREFIX + android_sdk_version + "-" +  "clang"
os.environ['CXX'] = toolchain_path + "/bin/" + TOOLCHAIN_PREFIX + android_sdk_version + "-" + "clang++"
"""
new = """os.environ['PATH'] += os.pathsep + toolchain_path + "/bin"
target_cc = os.path.join(toolchain_path, "bin",
                         TOOLCHAIN_PREFIX + android_sdk_version + "-clang")
target_cxx = os.path.join(toolchain_path, "bin",
                          TOOLCHAIN_PREFIX + android_sdk_version + "-clang++")

# configure.py detects the Android target with CC/CXX. GYP uses the
# toolset-specific variables to build native host generators and Android
# target objects with different compilers.
os.environ['CC_target'] = (os.environ.get('CC_target') or
                           os.environ.get('CC') or target_cc)
os.environ['CXX_target'] = (os.environ.get('CXX_target') or
                            os.environ.get('CXX') or target_cxx)
os.environ['CC'] = os.environ['CC_target']
os.environ['CXX'] = os.environ['CXX_target']

host_cc = 'cc' if platform.system() == "Darwin" else 'gcc'
host_cxx = 'c++' if platform.system() == "Darwin" else 'g++'
os.environ['CC_host'] = (os.environ.get('CC_host') or
                         shutil.which(host_cc) or host_cc)
os.environ['CXX_host'] = (os.environ.get('CXX_host') or
                          shutil.which(host_cxx) or host_cxx)
"""
if old not in source:
    raise SystemExit("Expected Node android_configure.py compiler block not found; refusing unsafe patch")
source = source.replace(old, new, 1)
path.write_text(source)
PY

# GYP uses the target OS (Android) even for its native Linux host toolset.
# Add the trap-handler implementations needed by the x64 host ARM64 simulator.
python3.13 - <<'PY'
from pathlib import Path
p = Path("tools/v8_gypfiles/v8.gyp")
s = p.read_text()
anchor = """                ['(_toolset=="host" and host_arch=="x64" or _toolset=="target" and target_arch=="x64") and (OS in "linux mac win openharmony")', {
                  'sources': [
                    '<(V8_ROOT)/src/trap-handler/handler-outside-simulator.cc',
                  ],
                }],
"""
addition = """                ['OS=="android" and _toolset=="host" and host_os=="linux" and host_arch=="x64"', {
                  'sources': [
                    '<(V8_ROOT)/src/trap-handler/handler-inside-posix.cc',
                    '<(V8_ROOT)/src/trap-handler/handler-outside-posix.cc',
                    '<(V8_ROOT)/src/trap-handler/handler-outside-simulator.cc',
                  ],
                }],
"""
if s.count(anchor) != 1:
    raise SystemExit("Unexpected V8 GYP source; cannot safely apply Android host linker patch")
p.write_text(s.replace(anchor, anchor + addition, 1))
PY

# Android API 26 already has getauxval in libc. Avoid zlib's deprecated
# NDK cpufeatures dependency, which is not linked into the Node executable.
python3.13 - <<'PY'
from pathlib import Path
p = Path("deps/zlib/cpu_features.c")
s = p.read_text()
old_header = """#if defined(ARMV8_OS_ANDROID)
#include <cpu-features.h>
#elif defined(ARMV8_OS_LINUX)"""
new_header = """#if defined(ARMV8_OS_ANDROID) && defined(__aarch64__)
#include <asm/hwcap.h>
#include <sys/auxv.h>
#elif defined(ARMV8_OS_ANDROID)
#include <cpu-features.h>
#elif defined(ARMV8_OS_LINUX)"""
old_check = """    uint64_t features = android_getCpuFeatures();
    arm_cpu_enable_crc32 = !!(features & ANDROID_CPU_ARM64_FEATURE_CRC32);
    arm_cpu_enable_pmull = !!(features & ANDROID_CPU_ARM64_FEATURE_PMULL);"""
new_check = """    unsigned long features = getauxval(AT_HWCAP);
    arm_cpu_enable_crc32 = !!(features & HWCAP_CRC32);
    arm_cpu_enable_pmull = !!(features & HWCAP_PMULL);"""
if s.count(old_header) != 1 or s.count(old_check) != 1:
    raise SystemExit("Unexpected zlib source; refusing unsafe Android feature patch")
p.write_text(s.replace(old_header, new_header, 1).replace(old_check, new_check, 1))
PY
# Compile and link a tiny ARM64 API 26 program before the expensive build.
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang" -x c -o "$WORK/cpu-feature-probe" - <<'C'
#include <sys/auxv.h>
#include <asm/hwcap.h>
int main(void) {
    return (getauxval(AT_HWCAP) & (HWCAP_CRC32 | HWCAP_PMULL)) != 0;
}
C
echo "Android CPU feature linker probe passed."

# Android-aware configuration; native host compilers are set by the patch above.
./android-configure "$NDK" 26 arm64
# Verify the generated native-host source list before spending time compiling.
HOST_MK=out/tools/v8_gypfiles/v8_base_without_compiler.host.mk
for name in handler-inside-posix handler-outside-posix handler-outside-simulator; do
  grep -Fq "$name.o" "$HOST_MK" || { echo "Missing host linker object: $name"; exit 1; }
done
echo "Host trap-handler source check passed."
make_args=()
if command -v ccache >/dev/null 2>&1; then
  export CCACHE_BASEDIR="$PWD"
  export CCACHE_NOHASHDIR=true
  TOOLBIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
  make_args+=("CC.host=ccache gcc" "CXX.host=ccache g++" "CC.target=ccache $TOOLBIN/aarch64-linux-android26-clang" "CXX.target=ccache $TOOLBIN/aarch64-linux-android26-clang++")
  ccache --show-stats
  ccache --zero-stats
fi
(
  while sleep 60; do
    echo "[heartbeat] $(date -u +%FT%TZ) build active"
    free -h
    ps -eo comm,pcpu,rss --sort=-pcpu | head -n 8 || true
  done
) &
heartbeat=$!
trap 'kill "$heartbeat" 2>/dev/null || true; if command -v ccache >/dev/null 2>&1; then ccache --show-stats || true; fi; rm -rf "$WORK"' EXIT
# Build only the Node executable and its dependencies. GYP's default all
# target also builds cctest, whose aligned_alloc call is unavailable at API 26.
make -C out BUILDTYPE=Release -j"${BUILD_JOBS:-2}" "${make_args[@]}" node
test -x out/Release/node
test -f deps/npm/bin/npm-cli.js
mkdir -p "$WORK/libs"
LIBCPP="$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so"
if test -f "$LIBCPP"; then cp "$LIBCPP" "$WORK/libs/"; fi
"$ROOT/scripts/install-runtime.sh" "$PWD/out/Release/node" "$PWD/deps/npm" "" "$WORK/libs"
mkdir -p "$ROOT/app/src/main/assets/licenses"
cp LICENSE "$ROOT/app/src/main/assets/licenses/node-LICENSE.txt"
echo 'Node runtime staged. FFmpeg is not included by this script.'
