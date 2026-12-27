#!/bin/sh
# Build the bundled llama-server binaries for DirectConnectLLM.
#
# Why source, not the official release asset: llama.cpp b13728
# publishes no macOS x86_64 asset (macOS arm64 only), and that
# arm64 binary's LC_BUILD_VERSION minos is 13.3.0 — neither runs
# on the macOS 10.15 x86_64 floor. So the pinned source tarball
# below is built here with a 10.15 deployment target.
#
# Two CPU variants, chosen at runtime by sysctl (see
# BundledRuntime.java):
#   avx2     AVX2+BMI2+FMA+F16C  (Haswell/Broadwell and later)
#   baseline SSE4.2+AVX+F16C     (Ivy Bridge-era Catalina Macs)
# A variant that dies on SIGILL falls back to baseline in the app.
#
# Modes (MODE env):
#   zig     cross-compile from Linux with zig cc/c++
#           -target x86_64-macos.10.15 (default off macOS)
#   native  macOS clang, -arch x86_64,
#           MACOSX_DEPLOYMENT_TARGET=10.15 (default on macOS; CI)
#   linux   native Linux build, smoke tests only, never shipped
#
# Env: OUT_DIR (default ../runtime-bin), WORK_DIR, ZIG (zig binary),
# LLAMA_TARBALL (cached pinned tarball), VARIANTS, JOBS.
# Output: $OUT_DIR/llama-server-<variant>, LICENSE-llama.cpp,
# PROVENANCE.txt. Mach-O gate (tools/check-macho.py) must pass:
# x86_64, minos <= 10.15, Catalina system libraries only.
set -eu
umask 022
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
TAG="b13728"
COMMIT="3aac6b7107c80316abaf2920ec48f579485fca27"
TARBALL_URL="https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/$TAG"
TARBALL_SHA="542d73dbb3bf243fc040eb16563eb83f68384dc8818bc1e5d73e46c93804e07e"
OUT_DIR="${OUT_DIR:-$ROOT/runtime-bin}"
WORK_DIR="${WORK_DIR:-$ROOT/build/llama-work}"
VARIANTS="${VARIANTS:-avx2 baseline}"
JOBS="${JOBS:-4}"
if [ -z "${MODE:-}" ]; then
  if [ "$(uname -s)" = "Darwin" ]; then MODE=native; else MODE=zig; fi
fi
mkdir -p "$OUT_DIR" "$WORK_DIR"

# --- pinned source -------------------------------------------------
TARBALL="${LLAMA_TARBALL:-$WORK_DIR/llama.cpp-$TAG.tar.gz}"
if [ ! -f "$TARBALL" ]; then
  echo "fetching $TARBALL_URL"
  curl -fL --retry 3 -o "$TARBALL.tmp" "$TARBALL_URL"
  mv "$TARBALL.tmp" "$TARBALL"
fi
echo "$TARBALL_SHA  $TARBALL" | sha256sum -c - 2>/dev/null \
  || echo "$TARBALL_SHA  $TARBALL" | shasum -a 256 -c -
SRC="$WORK_DIR/llama.cpp-$TAG"
if [ ! -f "$SRC/CMakeLists.txt" ]; then
  rm -rf "$SRC"
  tar xzf "$TARBALL" -C "$WORK_DIR"
fi
test -f "$SRC/LICENSE"
cp "$SRC/LICENSE" "$OUT_DIR/LICENSE-llama.cpp"

# --- toolchain -----------------------------------------------------
case "$MODE" in
  zig)
    ZIG="${ZIG:-$HOME/workspace/tools/zig-x86_64-linux-0.17.1/zig}"
    [ -x "$ZIG" ] || ZIG="$(command -v zig)"
    mkdir -p "$WORK_DIR/bin"
    printf '#!/bin/sh\nexec "%s" cc -target x86_64-macos.10.15 "$@"\n' \
      "$ZIG" > "$WORK_DIR/bin/zig-cc"
    printf '#!/bin/sh\nexec "%s" c++ -target x86_64-macos.10.15 "$@"\n' \
      "$ZIG" > "$WORK_DIR/bin/zig-cxx"
    # CMake's Darwin platform wants install_name_tool/otool even
    # for a static cross build; no-op shims suffice (nothing here
    # edits rpaths — the binary links only libSystem).
    printf '#!/bin/sh\nexit 0\n' > "$WORK_DIR/bin/install_name_tool"
    printf '#!/bin/sh\nexec "%s" objdump "$@"\n' "$ZIG" \
      > "$WORK_DIR/bin/otool"
    # GNU ar's SysV archive format is unreadable by zig's
    # Mach-O linker ("unknown cpu architecture" at link);
    # archives must be made by zig ar/ranlib.
    printf '#!/bin/sh\nexec "%s" ar "$@"\n' "$ZIG" \
      > "$WORK_DIR/bin/zig-ar"
    printf '#!/bin/sh\nexec "%s" ranlib "$@"\n' "$ZIG" \
      > "$WORK_DIR/bin/zig-ranlib"
    chmod +x "$WORK_DIR/bin/zig-cc" "$WORK_DIR/bin/zig-cxx" \
      "$WORK_DIR/bin/install_name_tool" "$WORK_DIR/bin/otool" \
      "$WORK_DIR/bin/zig-ar" "$WORK_DIR/bin/zig-ranlib"
    PATH="$WORK_DIR/bin:$PATH"; export PATH
    # CMake seeds CMAKE_AR/CMAKE_RANLIB from these env vars at
    # first configure; -DCMAKE_AR alone is ignored afterwards.
    AR="$WORK_DIR/bin/zig-ar"; export AR
    RANLIB="$WORK_DIR/bin/zig-ranlib"; export RANLIB
    CC_BIN="$WORK_DIR/bin/zig-cc"
    CXX_BIN="$WORK_DIR/bin/zig-cxx"
    COMPILER_DESC="zig $("$ZIG" version) cc/c++ -target x86_64-macos.10.15"
    # -Wl,-S strips symbols at link (zig objcopy cannot strip
    # Mach-O: "invalid elf file")
    CMAKE_PLATFORM="-DCMAKE_SYSTEM_NAME=Darwin -DCMAKE_OSX_ARCHITECTURES=x86_64 -DCMAKE_OSX_DEPLOYMENT_TARGET=10.15 -DCMAKE_INSTALL_NAME_TOOL=$WORK_DIR/bin/install_name_tool -DCMAKE_OTOOL=$WORK_DIR/bin/otool -DCMAKE_AR=$WORK_DIR/bin/zig-ar -DCMAKE_RANLIB=$WORK_DIR/bin/zig-ranlib -DCMAKE_EXE_LINKER_FLAGS=-Wl,-S"
    ;;
  native)
    CC_BIN="$(command -v clang)"
    CXX_BIN="$(command -v clang++)"
    COMPILER_DESC="$("$CC_BIN" --version | head -1) -arch x86_64 MACOSX_DEPLOYMENT_TARGET=10.15"
    CMAKE_PLATFORM="-DCMAKE_OSX_ARCHITECTURES=x86_64 -DCMAKE_OSX_DEPLOYMENT_TARGET=10.15"
    export MACOSX_DEPLOYMENT_TARGET=10.15
    ;;
  linux)
    CC_BIN="$(command -v cc)"
    CXX_BIN="$(command -v c++)"
    COMPILER_DESC="$("$CC_BIN" --version | head -1) (Linux smoke build, not shipped)"
    CMAKE_PLATFORM=""
    ;;
  *) echo "unknown MODE=$MODE" >&2; exit 2 ;;
esac
echo "mode=$MODE compiler: $COMPILER_DESC"

COMMON_FLAGS="-DCMAKE_BUILD_TYPE=Release
  -DBUILD_SHARED_LIBS=OFF
  -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF
  -DLLAMA_BUILD_APP=OFF -DLLAMA_BUILD_UI=OFF
  -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_CONNECT=OFF
  -DLLAMA_OPENSSL=OFF -DLLAMA_ALL_WARNINGS=OFF
  -DGGML_NATIVE=OFF -DGGML_METAL=OFF -DGGML_BLAS=OFF
  -DGGML_ACCELERATE=OFF -DGGML_OPENMP=OFF -DGGML_RPC=OFF
  -DGGML_LTO=OFF -DGGML_AVX512=OFF -DGGML_AVX512_VBMI=OFF
  -DGGML_AVX512_VNNI=OFF -DGGML_AVX512_BF16=OFF -DGGML_AVX_VNNI=OFF
  -DCMAKE_C_FLAGS=-ffile-prefix-map=$SRC=llama.cpp
  -DCMAKE_CXX_FLAGS=-ffile-prefix-map=$SRC=llama.cpp"

for variant in $VARIANTS; do
  case "$variant" in
    avx2)
      ARCH_FLAGS="-DGGML_SSE42=ON -DGGML_AVX=ON -DGGML_AVX2=ON
        -DGGML_BMI2=ON -DGGML_FMA=ON -DGGML_F16C=ON" ;;
    baseline)
      ARCH_FLAGS="-DGGML_SSE42=ON -DGGML_AVX=ON -DGGML_AVX2=OFF
        -DGGML_BMI2=OFF -DGGML_FMA=OFF -DGGML_F16C=ON" ;;
    *) echo "unknown variant $variant" >&2; exit 2 ;;
  esac
  BDIR="$WORK_DIR/build-$MODE-$variant"
  echo "=== building llama-server ($variant, $MODE) ==="
  # shellcheck disable=SC2086
  cmake -S "$SRC" -B "$BDIR" \
    -DCMAKE_C_COMPILER="$CC_BIN" -DCMAKE_CXX_COMPILER="$CXX_BIN" \
    $CMAKE_PLATFORM $COMMON_FLAGS $ARCH_FLAGS > "$BDIR-configure.log" 2>&1 \
    || { tail -40 "$BDIR-configure.log"; exit 1; }
  cmake --build "$BDIR" --target llama-server -j "$JOBS" \
    > "$BDIR-build.log" 2>&1 \
    || { tail -40 "$BDIR-build.log"; exit 1; }
  BIN="$(find "$BDIR" -name llama-server -type f | head -1)"
  [ -n "$BIN" ] || { echo "llama-server binary not found in $BDIR"; exit 1; }
  OUT="$OUT_DIR/llama-server-$variant"
  cp "$BIN" "$OUT.tmp"
  case "$MODE" in
    zig) mv "$OUT.tmp" "$OUT" ;;  # stripped at link, see above
    native) strip -x "$OUT.tmp" && mv "$OUT.tmp" "$OUT" ;;
    linux) strip "$OUT.tmp" && mv "$OUT.tmp" "$OUT" ;;
  esac
  chmod +x "$OUT"
  echo "built $OUT ($(wc -c < "$OUT" | tr -d ' ') bytes)"
done

# --- Mach-O gate + provenance --------------------------------------
if [ "$MODE" != "linux" ]; then
  for variant in $VARIANTS; do
    python3 "$HERE/check-macho.py" --max-minos 10.15 \
      "$OUT_DIR/llama-server-$variant"
  done
fi
{
  echo "Bundled llama.cpp runtime for DirectConnectLLM"
  echo "source: https://github.com/ggml-org/llama.cpp tag $TAG"
  echo "commit: $COMMIT"
  echo "tarball: $TARBALL_URL"
  echo "tarball sha256: $TARBALL_SHA"
  echo "licence: MIT (LICENSE-llama.cpp)"
  echo "build mode: $MODE"
  echo "compiler: $COMPILER_DESC"
  echo "deployment target: macOS 10.15, x86_64, static llama/ggml,"
  echo "  Metal/BLAS/Accelerate/OpenMP/OpenSSL off, CPU only"
  for variant in avx2 baseline; do
    f="$OUT_DIR/llama-server-$variant"
    [ -f "$f" ] || continue
    if command -v sha256sum >/dev/null 2>&1; then
      h="$(sha256sum "$f" | cut -d' ' -f1)"
    else
      h="$(shasum -a 256 "$f" | cut -d' ' -f1)"
    fi
    echo "llama-server-$variant: $(wc -c < "$f" | tr -d ' ') bytes sha256 $h"
  done
} > "$OUT_DIR/PROVENANCE.txt"
cat "$OUT_DIR/PROVENANCE.txt"
echo "build-llama-server OK ($MODE)"
