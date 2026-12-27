#!/bin/sh
# JavaDistro 1.4.1 macOS verification: compile committed source,
# run every suite fail-closed on exact counts, assemble the bundle
# from the published 1.4.0 asset (hash-gated) exactly as the
# release build does, assert bundle identity on assembled bytes,
# then execute the shipped-form binary on macOS: jar --version,
# bundle launcher --version, and a GUI launch smoke (process
# stays alive, then killed). Run from the repo root.
set -eu
VERSION="1.4.1"
BASE_URL="https://github.com/AutomatedTechnologies/distro/releases/download/javadistro-1.4.0/JavaDistro-1.4.0.zip"
BASE_SHA="c6f611cf4e79a1b00486f0a98f55e91aca71cd57cbb1951c8ee8aa28a71d3892"
WORK="$(mktemp -d)"
cd "$WORK"
echo "workdir $WORK"
java -version
grep -q "static final String VERSION = \"$VERSION\"" \
  "$GITHUB_WORKSPACE/javadistro/src/client/java/academy/javadistro/client/JavaDistroClient.java"
mkdir classes test-classes
find "$GITHUB_WORKSPACE/javadistro/src/client" -name '*.java' > sources.txt
javac -encoding UTF-8 --release 11 -d classes @sources.txt
for n in 512 256 128; do
  cp "$GITHUB_WORKSPACE/javadistro/icons/icon-$n.png" \
     "classes/academy/javadistro/client/icon-$n.png"
done
printf 'Main-Class: academy.javadistro.client.JavaDistroClient\nImplementation-Title: JavaDistro\nImplementation-Version: %s\n' "$VERSION" > manifest.mf
jar --create --file=JavaDistro.jar --manifest=manifest.mf -C classes .
echo "jar OK: $(wc -c < JavaDistro.jar) bytes"
javac -encoding UTF-8 --release 11 -cp classes -d test-classes \
  "$GITHUB_WORKSPACE"/javadistro/tests/*.java
run_suite() {
  name="$1"; expect="$2"; shift 2
  java -Djava.awt.headless=true -cp classes:test-classes \
    "academy.javadistro.client.$name" "$@" > "$name.log" 2>&1 \
    || { cat "$name.log"; exit 1; }
  tail -1 "$name.log"; grep -q "$expect" "$name.log"
}
run_suite CatalogueTest "12 pass, 0 fail"
run_suite ThemeTest "14 pass, 0 fail" "$WORK"
run_suite RenderTest "9 pass, 0 fail" \
  "$GITHUB_WORKSPACE/javadistro/tests/store-catalog-staged.json" "$WORK"
run_suite UpdatesTest "157 pass, 0 fail, 0 skipped"
run_suite Render130Test "24 pass, 0 fail" "$WORK"
run_suite DowngradeTest "60 pass, 0 fail"
run_suite InstallIntegrityTest "20 pass, 0 fail"
run_suite ModelTest "84 pass, 0 fail" \
  "$GITHUB_WORKSPACE/javadistro/tests/store-catalog-staged.json" "$WORK"
run_suite ModelCatalogueTest "45 pass, 0 fail" \
  "$GITHUB_WORKSPACE/javadistro/tests/store-catalog-0186-models.json"
java -jar JavaDistro.jar --version | grep -qx "JavaDistro $VERSION"
echo "jar --version OK"
# assemble shipped-form bundle from published 1.4.0 asset
curl -fL --retry 3 -o base.zip "$BASE_URL"
echo "$BASE_SHA  base.zip" | shasum -a 256 -c -
mkdir app && unzip -q base.zip "JavaDistro-1.4.0/JavaDistro.app/*" -d app
APP="$WORK/app/JavaDistro-1.4.0/JavaDistro.app"
cp JavaDistro.jar "$APP/Contents/Resources/JavaDistro.jar"
cp "$GITHUB_WORKSPACE/javadistro/icons/JavaDistro.icns" \
   "$APP/Contents/Resources/JavaDistro.icns"
python3 - "$APP/Contents/Info.plist" <<'PY'
import sys
p=sys.argv[1]; s=open(p).read()
assert s.count("<string>1.4.0</string>")==2
open(p,"w").write(s.replace("<string>1.4.0</string>","<string>1.4.1</string>"))
PY
grep -q '<key>CFBundleName</key><string>JavaDistro</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleDisplayName</key><string>JavaDistro</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleExecutable</key><string>JavaDistro</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIdentifier</key><string>com.detroitautomationacademy.javadistro</string>' "$APP/Contents/Info.plist"
grep -q '<key>CFBundleIconFile</key><string>JavaDistro</string>' "$APP/Contents/Info.plist"
grep -q '<key>LSMinimumSystemVersion</key><string>10.14</string>' "$APP/Contents/Info.plist"
test "$(grep -c '<string>1.4.1</string>' "$APP/Contents/Info.plist")" = 2
if grep -q '1.4.0' "$APP/Contents/Info.plist"; then echo "stale 1.4.0 in plist"; exit 1; fi
if grep -q '17.0.8.1' "$APP/Contents/Info.plist"; then echo "runtime version in plist"; exit 1; fi
test -x "$APP/Contents/MacOS/JavaDistro"
test -x "$APP/Contents/runtime/bin/java"
echo "identity assertions PASS"
# execute shipped-form binary on macOS
"$APP/Contents/MacOS/JavaDistro" --version | grep -qx "JavaDistro $VERSION"
echo "bundle launcher --version OK"
"$APP/Contents/MacOS/JavaDistro" --help | head -1
# GUI launch smoke: no arguments opens the client window; the
# process must stay alive (catalogue fetch failure is stated in
# the window, never a crash), then we kill it.
"$APP/Contents/MacOS/JavaDistro" > gui.log 2>&1 &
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
echo "JavaDistro $VERSION macOS verification PASS"
