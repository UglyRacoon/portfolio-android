#!/bin/bash
set -e
cd "$(dirname "$0")/.."

# ANDROID_HOME должен указывать на Android SDK (в Android Studio обычно уже задан).
if [ -z "$ANDROID_HOME" ] && [ -z "$ANDROID_SDK_ROOT" ]; then
  echo "Задайте ANDROID_HOME или ANDROID_SDK_ROOT" >&2
  exit 1
fi

exec ./gradlew :app:assembleDebug --no-daemon --console=plain "$@"
