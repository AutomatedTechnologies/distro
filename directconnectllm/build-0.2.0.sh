#!/bin/sh
# DirectConnectLLM 0.2.0 build + gate suite.
# Remedy for the 0.1.0 Catalina defect ("No local runtime
# connected. Ollama did not answer"): the bundle now carries
# llama.cpp llama-server b13728 (macOS 10.15 x86_64, avx2 +
# baseline CPU variants, tools/build-llama-server.sh) and runs
# downloaded GGUF weights itself. Ollama/custom remain options.
# Bundled Temurin 17.0.8.1+1 runtime taken from the published
# JavaDistro 1.4.0 zip (hash-gated below), same launcher/bundle/
# identity mechanism as JavaDistro. Deterministic zip (zipped
# twice from the same staging tree, hashes compared).
# Build + test only: no publish, no census, no GitHub writes.
set -eu
umask 022
HERE="$(cd "$(dirname "$0")" && pwd)"
BUILD="$HERE/build"
VERSION="0.2.0"
JDK21="${JAVA_HOME:-$HOME/workspace/tools/jdk-21.0.13.1+2}"
BASE_ZIP="${JAVADISTRO_BASE_ZIP:-$HOME/workspace/javadistro-llms/client/JavaDistro-1.4.0.zip}"
ENTRIES="${MODEL_ENTRIES:-$HOME/workspace/javadistro-llms/model-entries.json}"
GATES="${GATE_FAMILIES:-$HOME/workspace/javadistro-llms/gate-families.json}"
[ -f "$ENTRIES" ] || ENTRIES="$HERE/model-entries.json"
[ -f "$GATES" ] || GATES="$HERE/gate-families.json"
echo "c6f611cf4e79a1b00486f0a98f55e91aca71cd57cbb1951c8ee8aa28a71d3892  $BASE_ZIP" | sha256sum -c -
grep -q "static final String VERSION = \"$VERSION\"" \
  "$HERE/src/academy/directconnectllm/DirectConnectLLM.java"

# embedded catalogue + icon, generated in-build
python3 "$HERE/tools/gen_models.py" "$ENTRIES" "$GATES" \
  "$HERE/resources/models.json"
python3 "$HERE/tools/make_icon.py" "$HERE/icons"

mkdir -p "$BUILD"; cd "$BUILD"
rm -rf classes test-classes app "DirectConnectLLM-$VERSION" \
  "DirectConnectLLM-$VERSION.zip"
mkdir classes
find "$HERE/src" -name '*.java' > sources.txt
"$JDK21/bin/javac" -encoding UTF-8 --release 11 -d classes @sources.txt
cp "$HERE/resources/models.json" classes/models.json
cp "$HERE/icons/icon-512.png" classes/icon-512.png
cp "$HERE/icons/icon-256.png" classes/icon-256.png
cp "$HERE/icons/icon-128.png" classes/icon-128.png
printf 'Main-Class: academy.directconnectllm.DirectConnectLLM\nImplementation-Title: DirectConnectLLM\nImplementation-Version: %s\n' "$VERSION" > manifest.mf
find classes -exec touch -t 202612270000 {} +
touch -t 202612270000 manifest.mf
"$JDK21/bin/jar" --create --file=DirectConnectLLM.jar \
  --manifest=manifest.mf --date=2026-12-27T00:00:00Z -C classes .
echo "jar OK: $(wc -c < DirectConnectLLM.jar) bytes"

# bundled llama.cpp runtime: reuse runtime-bin/ when its
# provenance hashes match the binaries on disk; otherwise
# rebuild from the pinned source (tools/build-llama-server.sh).
# Mach-O gate either way: x86_64, minos <= 10.15.
RUNTIME_BIN="$HERE/runtime-bin"
runtime_ok=1
for variant in avx2 baseline; do
  f="$RUNTIME_BIN/llama-server-$variant"
  if [ ! -x "$f" ] || [ ! -f "$RUNTIME_BIN/PROVENANCE.txt" ]; then
    runtime_ok=0; break
  fi
  want="$(grep "^llama-server-$variant:" "$RUNTIME_BIN/PROVENANCE.txt" \
    | sed -n 's/.*sha256 \([0-9a-f]*\)/\1/p')"
  got="$(sha256sum "$f" | cut -d' ' -f1)"
  if [ -z "$want" ] || [ "$want" != "$got" ]; then
    echo "runtime-bin $variant hash drift: provenance $want, disk $got"
    runtime_ok=0; break
  fi
done
if [ "$runtime_ok" != 1 ]; then
  echo "building bundled llama-server from pinned source"
  sh "$HERE/tools/build-llama-server.sh"
fi
python3 "$HERE/tools/check-macho.py" --max-minos 10.15 \
  "$RUNTIME_BIN/llama-server-avx2" "$RUNTIME_BIN/llama-server-baseline"
grep -q "b13728" "$RUNTIME_BIN/PROVENANCE.txt"
grep -q "MIT License" "$RUNTIME_BIN/LICENSE-llama.cpp"
echo "bundled llama.cpp runtime OK (provenance hashes match)"

# assemble bundle: runtime from base zip, own plist/launcher/icon/jar
mkdir app
unzip -q "$BASE_ZIP" "JavaDistro-1.4.0/JavaDistro.app/Contents/runtime/*" \
  -d app
APP="$BUILD/DirectConnectLLM.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp -R app/JavaDistro-1.4.0/JavaDistro.app/Contents/runtime \
  "$APP/Contents/runtime"
# Own runtime notice (never the base bundle's): names this app and
# the actual bundled modules, matching runtime/release MODULES.
cat > "$APP/Contents/Resources/RUNTIME-NOTICE.txt" <<'NOTICE'
DirectConnectLLM 0.2.0 bundles a trimmed Java runtime built with
jlink from Eclipse Temurin 17.0.8.1+1 (macOS x64), modules:
java.base, java.datatransfer, java.xml, java.prefs, java.desktop,
java.net.http, jdk.crypto.ec.
Temurin is distributed under GPL-2.0 with the Classpath Exception;
license texts are in Contents/runtime/legal/. No system Java is
required or used. Source for the runtime: adoptium.net.

DirectConnectLLM 0.2.0 also bundles llama.cpp b13728
llama-server (commit 3aac6b7107c80316abaf2920ec48f579485fca27),
built from pinned source for macOS 10.15 x86_64 in avx2 and
baseline CPU variants, in Contents/Resources/llama/. It runs
downloaded GGUF model weights on this Mac; no Ollama or other
runtime is required. llama.cpp is distributed under the MIT
licence; the licence text and build provenance are in
Contents/Resources/llama/LICENSE-llama.cpp and PROVENANCE.txt.
Source: github.com/ggml-org/llama.cpp.
NOTICE
mkdir -p "$APP/Contents/Resources/llama"
cp "$RUNTIME_BIN/llama-server-avx2" "$RUNTIME_BIN/llama-server-baseline" \
  "$RUNTIME_BIN/PROVENANCE.txt" "$RUNTIME_BIN/LICENSE-llama.cpp" \
  "$APP/Contents/Resources/llama/"
chmod +x "$APP/Contents/Resources/llama/llama-server-avx2" \
  "$APP/Contents/Resources/llama/llama-server-baseline"
cp DirectConnectLLM.jar "$APP/Contents/Resources/DirectConnectLLM.jar"
cp "$HERE/icons/DirectConnectLLM.icns" \
  "$APP/Contents/Resources/DirectConnectLLM.icns"
cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>DirectConnectLLM</string>
  <key>CFBundleDisplayName</key><string>DirectConnectLLM</string>
  <key>CFBundleIdentifier</key><string>com.detroitautomationacademy.directconnectllm</string>
  <key>CFBundleVersion</key><string>0.2.0</string>
  <key>CFBundleShortVersionString</key><string>0.2.0</string>
  <key>CFBundleIconFile</key><string>DirectConnectLLM</string>
  <key>CFBundleExecutable</key><string>DirectConnectLLM</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>LSMinimumSystemVersion</key><string>10.15</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>NSRequiresAquaSystemAppearance</key><false/>
</dict>
</plist>
PLIST
cat > "$APP/Contents/MacOS/DirectConnectLLM" <<'LAUNCHER'
#!/bin/sh
DIR="$(cd "$(dirname "$0")/.." && pwd)"
exec "$DIR/runtime/bin/java" -Xdock:name=DirectConnectLLM -Xdock:icon="$DIR/Resources/DirectConnectLLM.icns" -Dapple.awt.application.appearance=system -Dapple.awt.application.name=DirectConnectLLM -jar "$DIR/Resources/DirectConnectLLM.jar" "$@"
LAUNCHER
chmod +x "$APP/Contents/MacOS/DirectConnectLLM"

# identity assertions on assembled bundle bytes (AGENTS.md §13)
grep -q '<key>CFBundleName</key><string>DirectConnectLLM</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIdentifier</key><string>com.detroitautomationacademy.directconnectllm</string>' "$APP/Contents/Info.plist"
grep -q '<key>LSMinimumSystemVersion</key><string>10.15</string>' "$APP/Contents/Info.plist"
test "$(grep -c '<string>0.2.0</string>' "$APP/Contents/Info.plist")" = 2
if grep -q '0.1.0' "$APP/Contents/Info.plist"; then echo "stale version in plist"; exit 1; fi
if grep -q '17.0.8.1' "$APP/Contents/Info.plist"; then echo "runtime version in plist"; exit 1; fi
if grep -q 'JavaDistro' "$APP/Contents/Info.plist"; then echo "JavaDistro identity in plist"; exit 1; fi
unzip -p DirectConnectLLM.jar META-INF/MANIFEST.MF | grep -q 'Implementation-Version: 0.2.0'
grep -q -- '-Xdock:name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q -- 'apple.awt.application.name=DirectConnectLLM' "$APP/Contents/MacOS/DirectConnectLLM"
grep -q 'setAboutHandler' "$HERE/src/academy/directconnectllm/DirectConnectLLM.java"
grep -q 'DirectConnectLLM 0.2.0 bundles' \
  "$APP/Contents/Resources/RUNTIME-NOTICE.txt"
if grep -q 'JavaDistro' "$APP/Contents/Resources/RUNTIME-NOTICE.txt"; then
  echo "stale base-bundle identity in RUNTIME-NOTICE.txt"; exit 1; fi
for mod in $(sed -n 's/^MODULES="\(.*\)"$/\1/p' \
    "$APP/Contents/runtime/release"); do
  grep -q "$mod" "$APP/Contents/Resources/RUNTIME-NOTICE.txt" || {
    echo "RUNTIME-NOTICE.txt missing module $mod"; exit 1; }
done
test -x "$APP/Contents/MacOS/DirectConnectLLM"
test -x "$APP/Contents/runtime/bin/java"
test -x "$APP/Contents/Resources/llama/llama-server-avx2"
test -x "$APP/Contents/Resources/llama/llama-server-baseline"
grep -q 'llama.cpp b13728' "$APP/Contents/Resources/RUNTIME-NOTICE.txt"
grep -q 'b13728' "$APP/Contents/Resources/llama/PROVENANCE.txt"
grep -q 'MIT License' "$APP/Contents/Resources/llama/LICENSE-llama.cpp"
python3 "$HERE/tools/check-macho.py" --max-minos 10.15 \
  "$APP/Contents/Resources/llama/llama-server-avx2" \
  "$APP/Contents/Resources/llama/llama-server-baseline" > /dev/null
# committed bundle files for the macOS CI verify assembly
mkdir -p "$HERE/bundle"
cp "$APP/Contents/Info.plist" "$HERE/bundle/Info.plist"
cp "$APP/Contents/MacOS/DirectConnectLLM" "$HERE/bundle/DirectConnectLLM"
cp "$APP/Contents/Resources/RUNTIME-NOTICE.txt" "$HERE/bundle/RUNTIME-NOTICE.txt"
head -c 4 "$APP/Contents/Resources/DirectConnectLLM.icns" | grep -q icns
echo "identity assertions PASS"

# render captures (headless), then gate suite
"$JDK21/bin/java" -Djava.awt.headless=true -jar DirectConnectLLM.jar \
  --render "$HERE/renders"
"$JDK21/bin/java" -jar DirectConnectLLM.jar --version | grep -qx "DirectConnectLLM $VERSION"
mkdir test-classes
"$JDK21/bin/javac" -encoding UTF-8 --release 11 -cp classes \
  -d test-classes "$HERE/tests/SuiteTest.java"
"$JDK21/bin/java" -Djava.awt.headless=true -cp classes:test-classes \
  academy.directconnectllm.SuiteTest \
  "$ENTRIES" "$GATES" "$HERE/resources/models.json" \
  "$APP" "$BUILD/DirectConnectLLM.jar" "$HERE/renders" \
  > SuiteTest.log 2>&1 || { cat SuiteTest.log; exit 1; }
cat SuiteTest.log
grep -q ", 0 fail" SuiteTest.log

# deterministic zip
mkdir -p "DirectConnectLLM-$VERSION/src" "DirectConnectLLM-$VERSION/tests" \
  "DirectConnectLLM-$VERSION/tools" "DirectConnectLLM-$VERSION/renders"
cp -R "$APP" "DirectConnectLLM-$VERSION/"
cp "$HERE/README.md" "DirectConnectLLM-$VERSION/README.md"
cp DirectConnectLLM.jar "DirectConnectLLM-$VERSION/"
cp -R "$HERE/src/academy" "DirectConnectLLM-$VERSION/src/"
cp "$HERE/tests/SuiteTest.java" "DirectConnectLLM-$VERSION/tests/"
cp "$HERE/tools/gen_models.py" "$HERE/tools/make_icon.py" \
  "$HERE/tools/build-llama-server.sh" "$HERE/tools/check-macho.py" \
  "DirectConnectLLM-$VERSION/tools/"
mkdir -p "DirectConnectLLM-$VERSION/runtime-bin" \
  "DirectConnectLLM-$VERSION/bundle"
# Binaries ship once, inside the app bundle; duplicating them
# in runtime-bin/ would add ~13 MB compressed to the download.
# Provenance + licence still ship here for the source tree.
cp "$RUNTIME_BIN/PROVENANCE.txt" "$RUNTIME_BIN/LICENSE-llama.cpp" \
  "DirectConnectLLM-$VERSION/runtime-bin/"
cp "$HERE/bundle/Info.plist" "$HERE/bundle/DirectConnectLLM" \
  "$HERE/bundle/RUNTIME-NOTICE.txt" "DirectConnectLLM-$VERSION/bundle/"
cp "$HERE/resources/models.json" "DirectConnectLLM-$VERSION/models.json"
cp "$ENTRIES" "DirectConnectLLM-$VERSION/model-entries.json"
cp "$GATES" "DirectConnectLLM-$VERSION/gate-families.json"
cp "$HERE/renders/"*.png "DirectConnectLLM-$VERSION/renders/"
cp "$HERE/build-0.2.0.sh" "$HERE/verify-0.2.0.sh" \
  "$HERE/directconnectllm-verify.yml" "DirectConnectLLM-$VERSION/"
chmod -R a+rX "DirectConnectLLM-$VERSION"
find "DirectConnectLLM-$VERSION" -exec touch -t 202612270000 {} +
zip -q -X -r "DirectConnectLLM-$VERSION.zip" "DirectConnectLLM-$VERSION"
zip -q -X -r "DirectConnectLLM-$VERSION.zip2" "DirectConnectLLM-$VERSION"
if ! cmp -s "DirectConnectLLM-$VERSION.zip" "DirectConnectLLM-$VERSION.zip2"; then
  echo "deterministic zip FAIL: two zips of same staging differ"; exit 1
fi
rm "DirectConnectLLM-$VERSION.zip2"
echo "deterministic zip OK: two zips byte-identical"
rm -rf "DirectConnectLLM-$VERSION" app
cp "DirectConnectLLM-$VERSION.zip" "$HERE/DirectConnectLLM-$VERSION.zip"
cp DirectConnectLLM.jar "$HERE/DirectConnectLLM.jar"
echo "zip OK: $(wc -c < "$HERE/DirectConnectLLM-$VERSION.zip") bytes"
sha256sum "$HERE/DirectConnectLLM.jar" "$HERE/DirectConnectLLM-$VERSION.zip"
unzip -l "$HERE/DirectConnectLLM-$VERSION.zip" | tail -1
