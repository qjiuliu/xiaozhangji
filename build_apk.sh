#!/bin/bash
# 一键构建记账本 APK
set -e
ROOT="D:/Tool/AndroidDev"
export JAVA_HOME="$ROOT/jdk-17"
export ANDROID_HOME="$ROOT/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/gradle-home"
export PATH="$JAVA_HOME/bin:$PATH"
cd "$(dirname "$0")"

GRADLE="$ROOT/gradle-8.9/bin/gradle.bat"
TASK="${1:-assembleDebug}"

echo "### JAVA: $("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
echo "### TASK: $TASK"
"$GRADLE" --no-daemon "$TASK"

echo "### APK:"
ls -l app/build/outputs/apk/*/*.apk 2>/dev/null || true
