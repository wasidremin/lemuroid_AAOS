#!/usr/bin/env bash
# Fast check of the car build's own code WITHOUT a full Android build (no Gradle sync, no network).
#
#  1. compiles every file in lemuroid-app/src/car/java and the phone twin of PlatformHooks against
#     an android.jar, with tiny stubs for R and GameSystem (the only outside symbols they use);
#  2. checks both PlatformHooks have identical public signatures;
#  3. checks every R.string the car code uses exists in car_strings.xml;
#  4. runs the src/testCar JUnit tests on a plain JVM, WITHOUT android.jar on the classpath, which
#     proves those decisions are pure.
#
# It does not check shared (src/main) code, Compose, Dagger or resources merging: the real build
# (`./gradlew :lemuroid-app:assembleFreeBundleCarDebug testFreeBundleCarDebugUnitTest`) does.
#
# Needs: java 17+, a Kotlin compiler jar directory and an android.jar.
#   KOTLIN_LIB  directory holding kotlin-compiler-embeddable-*.jar, kotlin-stdlib-*.jar, trove4j,
#               kotlinx-coroutines-core-jvm, junit-4.13.2.jar, hamcrest-core-1.3.jar
#               (a Gradle 8.x distribution's lib/ has all of them). Default: autodetected.
#   ANDROID_JAR path to an android.jar (API 34+). Default: $ANDROID_HOME/platforms/android-35/android.jar
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$ROOT/lemuroid-app/src"

if [[ -z "${KOTLIN_LIB:-}" ]]; then
  for candidate in /opt/gradle*/lib "$HOME"/.gradle/wrapper/dists/*/*/*/lib; do
    if ls "$candidate"/kotlin-compiler-embeddable-*.jar >/dev/null 2>&1; then KOTLIN_LIB="$candidate"; break; fi
  done
fi
ANDROID_JAR="${ANDROID_JAR:-${ANDROID_HOME:-}/platforms/android-35/android.jar}"
[[ -d "${KOTLIN_LIB:-}" ]] || { echo "Set KOTLIN_LIB (no Kotlin compiler jar found)"; exit 2; }
[[ -f "$ANDROID_JAR" ]] || { echo "Set ANDROID_JAR (not found: $ANDROID_JAR)"; exit 2; }

STDLIB="$(ls "$KOTLIN_LIB"/kotlin-stdlib-[0-9]*.jar | head -1)"
JUNIT="$(ls "$KOTLIN_LIB"/junit-4*.jar | head -1)"
HAMCREST="$(ls "$KOTLIN_LIB"/hamcrest-core-*.jar | head -1)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/stubs" "$WORK/car" "$WORK/phone" "$WORK/tests"

kotlinc() {
  java -cp "$KOTLIN_LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-reflect -no-stdlib -jvm-target 17 "$@" 2>&1 \
    | grep -v "^Picked up" || true
}

strings=$(grep -rhoE "R\.string\.[a-z_]+" "$SRC/car/java" | sort -u | sed 's/R\.string\.//')
missing=0
for s in $strings; do
  grep -q "name=\"$s\"" "$SRC/car/res/values/car_strings.xml" || { echo "MISSING car string: $s"; missing=1; }
done
{
  echo "package com.swordfish.lemuroid"
  echo "object R {"
  echo "  object string {"
  for s in $strings; do echo "    const val $s: Int = 0"; done
  echo "  }"
  echo "  object id { const val car_screen_fit_listener: Int = 0 }"
  echo "}"
} > "$WORK/stubs/R.kt"
cat > "$WORK/stubs/GameSystem.kt" <<'EOF'
package com.swordfish.lemuroid.lib.library
enum class SystemID { NES, SNES, GB, GBC, GBA, GENESIS }
class GameSystem { companion object { fun restrictTo(ids: Set<SystemID>) {} } }
EOF

audio="$SRC/main/java/com/swordfish/lemuroid/app/platform/GameAudioControl.kt"
echo "== compile car code"
out=$(kotlinc -cp "$STDLIB:$ANDROID_JAR" $(find "$SRC/car/java" -name "*.kt") "$audio" "$WORK"/stubs/*.kt -d "$WORK/car")
echo "$out" | grep -E "error:" && exit 1
echo "== compile phone twin"
out=$(kotlinc -cp "$STDLIB:$ANDROID_JAR" "$SRC/phone/java/com/swordfish/lemuroid/app/platform/PlatformHooks.kt" "$audio" -d "$WORK/phone")
echo "$out" | grep -E "error:" && exit 1

echo "== PlatformHooks signatures"
javap -cp "$WORK/car" com.swordfish.lemuroid.app.platform.PlatformHooks 2>/dev/null | grep "public final" | sort > "$WORK/car.sig"
javap -cp "$WORK/phone" com.swordfish.lemuroid.app.platform.PlatformHooks 2>/dev/null | grep "public final" | sort > "$WORK/phone.sig"
diff "$WORK/phone.sig" "$WORK/car.sig" || { echo "PlatformHooks twins differ"; exit 1; }

echo "== car unit tests (pure JVM)"
CAR="$SRC/car/java/com/swordfish/lemuroid/car"
pure=("$CAR/fit/GlassOutline.kt" "$CAR/fit/ScreenFit.kt" "$CAR/audio/AudioFocusPolicy.kt" "$CAR/diag/DiagnosticsFormat.kt")
out=$(kotlinc -cp "$STDLIB:$ANDROID_JAR:$JUNIT:$HAMCREST" "${pure[@]}" $(find "$SRC/testCar" -name "*.kt" -not -path "*/car/shared/*") -d "$WORK/tests")
echo "$out" | grep -E "error:" && exit 1
classes=$(cd "$WORK/tests" && find . -name "*Test.class" | sed 's#^\./##; s#\.class$##; s#/#.#g')
java -cp "$WORK/tests:$STDLIB:$JUNIT:$HAMCREST" org.junit.runner.JUnitCore $classes 2>&1 | grep -v "^Picked up" | tail -5

[[ $missing -eq 0 ]] || exit 1
echo "== car check passed"
