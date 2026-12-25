#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(pwd)"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/toolchain/jdk" ] && JAVA_HOME="$ROOT/toolchain/jdk"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/../toolchain/jdk" ] && JAVA_HOME="$(cd "$ROOT/../toolchain/jdk" && pwd)"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/../../toolchain/jdk" ] && JAVA_HOME="$(cd "$ROOT/../../toolchain/jdk" && pwd)"
export JAVA_HOME="${JAVA_HOME:?Set JAVA_HOME to a JDK 17}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -d "$OUT" \
  src/com/ssaid/changer/core/SsaidIds.java \
  src/com/ssaid/changer/core/SettingsLogic.java \
  src/com/ssaid/changer/core/AppLibraryLogic.java \
  src/com/ssaid/changer/core/AppCatalog.java \
  src/com/ssaid/changer/core/OverrideKeys.java \
  src/com/ssaid/changer/core/HookRestoreLogic.java \
  src/com/ssaid/changer/core/HookSettingLogic.java \
  src/com/ssaid/changer/core/RootManager.java \
  src/com/ssaid/changer/core/LogLogic.java \
  src/com/ssaid/changer/core/BackupLogic.java \
  src/com/ssaid/changer/core/TransferLogic.java \
  src/com/ssaid/changer/core/SsaidStore.java \
  src/com/ssaid/changer/core/AbxDecoder.java \
  src/com/ssaid/changer/core/RootShell.java \
  src/com/ssaid/changer/core/BatchLogic.java \
  src/com/ssaid/changer/core/PendingResultLogic.java \
  src/com/ssaid/changer/core/HookCandidateLogic.java \
  src/com/ssaid/changer/core/ExportLogic.java \
  src/com/ssaid/changer/core/AppEntry.java \
  tests/stubs/com/ssaid/changer/core/AppLog.java \
  tests/com/ssaid/changer/tests/LogicTests.java
"$JAVA_HOME/bin/java" -cp "$OUT" com.ssaid.changer.tests.LogicTests
