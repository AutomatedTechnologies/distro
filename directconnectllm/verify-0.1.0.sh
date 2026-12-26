#!/bin/sh
# DirectConnectLLM 0.1.0 macOS verification (census 0186 gate).
# Executes the EXACT shipped jar bytes (sha256-pinned below, the
# same jar inside DirectConnectLLM-0.1.0.zip) on macOS: assembles
# DirectConnectLLM.app from byte-identical committed bundle files
# (Info.plist, launcher, RUNTIME-NOTICE.txt, icns, jar) plus the
# bundled Temurin runtime extracted from the published JavaDistro
# 1.4.0 zip (hash-gated; that runtime is the runtime the shipped
# zip carries), asserts bundle identity, then runs the bundle
# launcher --version, --list (40 pinned + 6 gated = 46 selectable),
# --show llm-tinyllama, the full 704-assertion gate suite compiled
# from committed source against the assembled bundle and shipped
# jar, and a GUI launch smoke. Run from the repo root.
set -eu
VERSION="0.1.0"
JAR_SIZE="84585"
JAR_SHA="06246f770ad596468626e057f7ffb0c1dc36b3da50810f41c049612ec0fbf53e"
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
echo "$JAR_SHA  $APP/Contents/Resources/DirectConnectLLM.jar" | shasum -a 256 -c -
# identity assertions on assembled bytes (AGENTS.md section 13)
grep -q '<key>CFBundleName</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleDisplayName</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleExecutable</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIdentifier</key><string>com.detroitautomationacademy.directconnectllm</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIconFile</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>LSMinimumSystemVersion</key><string>10.15</string>' "$APP/Contents/Info.plist"
test "$(grep -c '<string>0.1.0</string>' "$APP/Contents/Info.plist")" = 2
if grep -q '17.0.8.1' "$APP/Contents/Info.plist"; then echo "runtime version in plist"; exit 1; fi
if grep -q 'JavaDistro' "$APP/Contents/Info.plist"; then echo "JavaDistro identity in plist"; exit 1; fi
grep -q -- '-Xdock:name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q -- 'apple.awt.application.name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q 'DirectConnectLLM 0.1.0 bundles' "$APP/Contents/Resources/RUNTIME-NOTICE.txt"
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
grep -qx "SuiteTest: 704 pass, 0 fail" SuiteTest.log
echo "gate suite OK: 704 pass, 0 fail"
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
