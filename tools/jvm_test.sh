#!/usr/bin/env bash
# The app's pure-Java tests without Gradle or the Android SDK (core, probe and the contract): javac + JUnit 4.
# CI runs the same tests through Gradle; this is the quick local loop. JUNIT_DIR holds junit-4.13.2.jar and hamcrest-core-1.3.jar
# (downloaded from Maven Central when missing).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
J="${JUNIT_DIR:-$ROOT/.cache/junit}"
mkdir -p "$J"
[ -f "$J/junit-4.13.2.jar" ] || curl -sfL -o "$J/junit-4.13.2.jar" https://repo1.maven.org/maven2/junit/junit/4.13.2/junit-4.13.2.jar
[ -f "$J/hamcrest-core-1.3.jar" ] || curl -sfL -o "$J/hamcrest-core-1.3.jar" https://repo1.maven.org/maven2/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
CP="$J/junit-4.13.2.jar:$J/hamcrest-core-1.3.jar"
SRC="$ROOT/android/app/src"
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" $(find "$SRC/main/java/sa/urtv/doctor/core" "$SRC/main/java/sa/urtv/doctor/probe" -name '*.java') \
  "$SRC/test/java/sa/urtv/doctor/TestFiles.java" "$SRC/test/java/sa/urtv/doctor/CoreTest.java" \
  "$SRC/test/java/sa/urtv/doctor/ProbeSafetyTest.java" "$SRC/test/java/sa/urtv/doctor/QrTest.java" "$SRC/test/java/sa/urtv/doctor/FixesTest.java" "$SRC/test/java/sa/urtv/doctor/ThemeTest.java"
java -Ddoctor.root="$ROOT" -cp "$OUT:$CP" org.junit.runner.JUnitCore sa.urtv.doctor.CoreTest sa.urtv.doctor.ProbeSafetyTest sa.urtv.doctor.QrTest sa.urtv.doctor.FixesTest sa.urtv.doctor.ThemeTest
