#!/usr/bin/env bash
# Runs ScannerTest on a plain JVM, without Gradle, Google Maven or the
# Android SDK: for machines that cannot reach them. It needs Java and a
# Gradle install, whose lib folder has the Kotlin compiler and JUnit.
# scripts/jvm holds small stand-ins; keep ScanRow.kt there equal to the
# one in data/.../db/Daos.kt.
#
#   scripts/scanner_test.sh          150 random histories, as on CI
#   scripts/scanner_test.sh 8000     more of them, before touching Scanner.kt's rules
set -euo pipefail
cd "$(dirname "$0")/.."
lib="${GRADLE_LIB:-/opt/gradle/lib}"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
cp="$(ls "$lib"/kotlin-*.jar "$lib"/kotlinx-coroutines*.jar "$lib"/trove4j*.jar "$lib"/annotations-*.jar "$lib"/junit-4*.jar "$lib"/hamcrest*.jar 2>/dev/null | tr '\n' ':')"
main=data/src/main/kotlin/dev/akkhor/reader/data
sed "s/in 1\.\.150/in 1..${1:-150}/" data/src/test/kotlin/dev/akkhor/reader/data/scan/ScannerTest.kt > "$out/ScannerTest.kt"
java -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-stdlib -no-reflect -cp "$cp" -d "$out/classes" \
  scripts/jvm "$main/db/Entities.kt" "$main/scan/Scanner.kt" "$main/scan/ScanRules.kt" "$out/ScannerTest.kt"
java -cp "$cp:$out/classes" org.junit.runner.JUnitCore dev.akkhor.reader.data.scan.ScannerTest
