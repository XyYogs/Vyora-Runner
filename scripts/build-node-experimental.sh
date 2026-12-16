#!/usr/bin/env bash
# Experimental upstream Node cross-build for Android ARM64.
# Separates native host tools from the Android target compiler.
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

# Android-aware configuration; native host compilers are set by the patch above.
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
