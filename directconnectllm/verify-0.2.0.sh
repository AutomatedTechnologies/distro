#!/bin/sh
# DirectConnectLLM 0.2.0 macOS verification.
# Executes the EXACT shipped jar bytes (sha256-pinned below, the
# same jar inside DirectConnectLLM-0.2.0.zip) and the EXACT
# shipped bundled llama-server binaries on macOS: assembles
# DirectConnectLLM.app from byte-identical committed bundle files
# (Info.plist, launcher, RUNTIME-NOTICE.txt, icns, jar,
# runtime-bin/llama-server-{avx2,baseline}) plus the bundled
# Temurin runtime extracted from the published JavaDistro 1.4.0
# zip (hash-gated; that runtime is the runtime the shipped zip
# carries), asserts bundle identity and Mach-O gates (x86_64,
# minos <= 10.15), then runs the bundle launcher --version,
# --list (40 pinned + 6 gated = 46 selectable), --show
# llm-tinyllama, --runtime-info, both shipped binaries
# --version/--help, a tiny-GGUF inference smoke through the
# shipped jar + shipped binary (--bundled-chat, stories260K
# 1.18 MB, sha256-pinned), the full gate suite compiled from
# committed source against the assembled bundle and shipped
# jar, a from-source rebuild of llama-server with
# MACOSX_DEPLOYMENT_TARGET=10.15 (proves the source route on
# macOS clang; the shipped binaries are zig cross-built and
# are executed as shipped above), and a GUI launch smoke.
# What this proves: shipped bytes run and infer on macOS, and
# the pinned source builds at the 10.15 floor. What it does
# not prove: execution on Catalina itself (no Catalina runner
# exists) — that rests on the Mach-O minos gate, Catalina
# system-library-only linkage, and the rig read-back.
# Run from the repo root.
set -eu
VERSION="0.2.0"
JAR_SIZE="103135"
JAR_SHA="f1f846f0840b8b7b1d432c762a67422fe474d3cf316df4ff1b255cc2d76496bf"
BASE_URL="https://github.com/AutomatedTechnologies/distro/releases/download/javadistro-1.4.0/JavaDistro-1.4.0.zip"
BASE_SHA="c6f611cf4e79a1b00486f0a98f55e91aca71cd57cbb1951c8ee8aa28a71d3892"
SRC="$GITHUB_WORKSPACE/directconnectllm"
WORK="$(mktemp -d)"
cd "$WORK"
echo "workdir $WORK"
java -version
# exact shipped jar bytes, pinned
test "$(wc -c < "$SRC/DirectConnectLLM.jar" | tr -d ' ')" = "$JAR_SIZE"
echo "$JAR_SHA  $SRC/DirectConnectLLM.jar" | shasum -a 256 -c -
grep -q "static final String VERSION = \"$VERSION\"" \
  "$SRC/src/academy/directconnectllm/DirectConnectLLM.java"
# assemble shipped-form bundle
curl -fL --retry 3 -o base.zip "$BASE_URL"
echo "$BASE_SHA  base.zip" | shasum -a 256 -c -
mkdir base && unzip -q base.zip "JavaDistro-1.4.0/JavaDistro.app/Contents/runtime/*" -d base
APP="$WORK/DirectConnectLLM.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp -R base/JavaDistro-1.4.0/JavaDistro.app/Contents/runtime "$APP/Contents/runtime"
cp "$SRC/bundle/Info.plist" "$APP/Contents/Info.plist"
cp "$SRC/bundle/DirectConnectLLM" "$APP/Contents/MacOS/DirectConnectLLM"
chmod +x "$APP/Contents/MacOS/DirectConnectLLM"
cp "$SRC/bundle/RUNTIME-NOTICE.txt" "$APP/Contents/Resources/RUNTIME-NOTICE.txt"
cp "$SRC/DirectConnectLLM.jar" "$APP/Contents/Resources/DirectConnectLLM.jar"
cp "$SRC/icons/DirectConnectLLM.icns" "$APP/Contents/Resources/DirectConnectLLM.icns"
mkdir -p "$APP/Contents/Resources/llama"
cp "$SRC/runtime-bin/llama-server-avx2" "$SRC/runtime-bin/llama-server-baseline" \
  "$SRC/runtime-bin/PROVENANCE.txt" "$SRC/runtime-bin/LICENSE-llama.cpp" \
  "$APP/Contents/Resources/llama/"
chmod +x "$APP/Contents/Resources/llama/llama-server-avx2" \
  "$APP/Contents/Resources/llama/llama-server-baseline"
echo "$JAR_SHA  $APP/Contents/Resources/DirectConnectLLM.jar" | shasum -a 256 -c -
# identity assertions on assembled bytes (AGENTS.md section 13)
grep -q '<key>CFBundleName</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleDisplayName</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleExecutable</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIdentifier</key><string>com.detroitautomationacademy.directconnectllm</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIconFile</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>LSMinimumSystemVersion</key><string>10.15</string>' "$APP/Contents/Info.plist"
# Loud, not silent: CI run 52062250545 died here with no log line
# because the source commit omitted bundle/* (stale 0.1.0 plist).
PLIST_VER_COUNT="$(grep -c '<string>0.2.0</string>' "$APP/Contents/Info.plist" || true)"
if [ "$PLIST_VER_COUNT" != 2 ]; then
  echo "FAIL identity: Info.plist has $PLIST_VER_COUNT '<string>0.2.0</string>' (want 2) — committed bundle/Info.plist stale or missing from source commit"
  grep -E 'CFBundleVersion|CFBundleShortVersionString' "$APP/Contents/Info.plist" || true
  exit 1
fi
if grep -q '0.1.0' "$APP/Contents/Info.plist"; then echo "stale version in plist"; exit 1; fi
if grep -q '17.0.8.1' "$APP/Contents/Info.plist"; then echo "runtime version in plist"; exit 1; fi
if grep -q 'JavaDistro' "$APP/Contents/Info.plist"; then echo "JavaDistro identity in plist"; exit 1; fi
grep -q -- '-Xdock:name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q -- 'apple.awt.application.name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q 'DirectConnectLLM 0.2.0 bundles' "$APP/Contents/Resources/RUNTIME-NOTICE.txt" || {
  echo "FAIL identity: RUNTIME-NOTICE.txt does not name DirectConnectLLM 0.2.0 — committed bundle/RUNTIME-NOTICE.txt stale or missing from source commit"
  head -3 "$APP/Contents/Resources/RUNTIME-NOTICE.txt"; exit 1; }
grep -q 'llama.cpp b13728' "$APP/Contents/Resources/RUNTIME-NOTICE.txt" || {
  echo "FAIL identity: RUNTIME-NOTICE.txt does not name llama.cpp b13728"; exit 1; }
grep -q 'b13728' "$APP/Contents/Resources/llama/PROVENANCE.txt"
grep -q 'MIT License' "$APP/Contents/Resources/llama/LICENSE-llama.cpp"
test -x "$APP/Contents/Resources/llama/llama-server-avx2"
test -x "$APP/Contents/Resources/llama/llama-server-baseline"
python3 "$SRC/tools/check-macho.py" --max-minos 10.15 \
  "$APP/Contents/Resources/llama/llama-server-avx2" \
  "$APP/Contents/Resources/llama/llama-server-baseline"
if grep -q 'JavaDistro' "$APP/Contents/Resources/RUNTIME-NOTICE.txt"; then
  echo "stale base-bundle identity in RUNTIME-NOTICE.txt"; exit 1; fi
for mod in $(sed -n 's/^MODULES="\(.*\)"$/\1/p' "$APP/Contents/runtime/release"); do
  grep -q "$mod" "$APP/Contents/Resources/RUNTIME-NOTICE.txt" || {
    echo "RUNTIME-NOTICE.txt missing module $mod"; exit 1; }
done
test -x "$APP/Contents/MacOS/DirectConnectLLM"
test -x "$APP/Contents/runtime/bin/java"
head -c 4 "$APP/Contents/Resources/DirectConnectLLM.icns" | grep -q icns
echo "identity assertions PASS"
# execute shipped binary on macOS: version, list, show
"$APP/Contents/MacOS/DirectConnectLLM" --version | grep -qx "DirectConnectLLM $VERSION"
echo "bundle launcher --version OK"
"$APP/Contents/MacOS/DirectConnectLLM" --list > list.txt
tail -1 list.txt | grep -qx "40 pinned + 6 gated = 46 selectable"
test "$(wc -l < list.txt | tr -d ' ')" = 47
grep -q "llm-tinyllama" list.txt
cat list.txt
echo "bundle launcher --list OK: 40 pinned + 6 gated = 46 selectable"
"$APP/Contents/MacOS/DirectConnectLLM" --show llm-tinyllama | head -5
echo "bundle launcher --show llm-tinyllama OK"
# shipped bundled binaries execute on macOS: --version/--help
for variant in avx2 baseline; do
  "$APP/Contents/Resources/llama/llama-server-$variant" --version
  "$APP/Contents/Resources/llama/llama-server-$variant" --help > "help-$variant.txt" 2>&1 || true
  grep -q -- "--embedding" "help-$variant.txt"
  grep -q -- "--load-mode" "help-$variant.txt"
  echo "shipped llama-server-$variant --version/--help OK"
done
"$APP/Contents/MacOS/DirectConnectLLM" --runtime-info
echo "bundle launcher --runtime-info OK"
# tiny-GGUF inference smoke: shipped jar spawns shipped binary,
# streams a real reply. stories260K is the smallest llama-arch
# GGUF in the ggml-org tiny-llamas repo (1.18 MB).
curl -fL --retry 3 -o stories260K.gguf \
  https://huggingface.co/ggml-org/tiny-llamas/resolve/main/stories260K.gguf
echo "047bf46455a544931cff6fef14d7910154c56afbc23ab1c5e56a72e69912c04b  stories260K.gguf" | shasum -a 256 -c -
"$APP/Contents/MacOS/DirectConnectLLM" --bundled-chat \
  "$WORK/stories260K.gguf" "Once upon a time" > chat-smoke.txt 2> chat-smoke.log
cat chat-smoke.log
cat chat-smoke.txt
test -s chat-smoke.txt
echo "tiny-GGUF bundled inference smoke OK"
# embedding smoke: same tiny GGUF in --embedding mode with
# explicit pooling (stories260K is not an embedding model;
# this proves the server mode + endpoint, not vector quality)
"$APP/Contents/MacOS/DirectConnectLLM" --bundled-embed \
  "$WORK/stories260K.gguf" "hello world" > embed-smoke.txt 2> embed-smoke.log
cat embed-smoke.log
cat embed-smoke.txt
grep -q "dimensions" embed-smoke.txt
echo "tiny-GGUF bundled embedding smoke OK"
# gate suite from committed source, against assembled bundle + shipped jar
mkdir classes test-classes
find "$SRC/src" -name '*.java' > sources.txt
javac -encoding UTF-8 --release 11 -d classes @sources.txt
cp "$SRC/resources/models.json" classes/models.json
for n in 512 256 128; do cp "$SRC/icons/icon-$n.png" "classes/icon-$n.png"; done
javac -encoding UTF-8 --release 11 -cp classes -d test-classes "$SRC/tests/SuiteTest.java"
java -Djava.awt.headless=true -cp classes:test-classes \
  academy.directconnectllm.SuiteTest \
  "$SRC/model-entries.json" "$SRC/gate-families.json" \
  "$SRC/resources/models.json" "$APP" "$SRC/DirectConnectLLM.jar" \
  "$SRC/renders" > SuiteTest.log 2>&1 || { cat SuiteTest.log; exit 1; }
cat SuiteTest.log
grep -qx "SuiteTest: 802 pass, 0 fail" SuiteTest.log
echo "gate suite OK: 802 pass, 0 fail"
# from-source rebuild at the 10.15 floor with macOS clang
# (proves the pinned source route; shipped binaries above are
# the zig cross-builds and were executed as shipped)
MODE=native OUT_DIR="$WORK/rebuilt-runtime" JOBS=3 \
  sh "$SRC/tools/build-llama-server.sh"
"$WORK/rebuilt-runtime/llama-server-avx2" --version
echo "native 10.15 source rebuild OK"
# GUI launch smoke: no arguments opens the window; process stays
# alive (runtime-absent state is stated in the window, never a
# crash, never simulated chat), then we kill it.
"$APP/Contents/MacOS/DirectConnectLLM" > gui.log 2>&1 &
PID=$!
sleep 10
if ! kill -0 "$PID" 2>/dev/null; then
  echo "GUI launch smoke FAIL: process exited"; cat gui.log; exit 1
fi
echo "GUI launch smoke OK: pid $PID alive after 10s"
kill "$PID" 2>/dev/null || true
sleep 2
kill -9 "$PID" 2>/dev/null || true
cat gui.log || true
echo "DirectConnectLLM $VERSION macOS verification PASS"
