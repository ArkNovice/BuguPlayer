#!/bin/bash
# 拉取构建需要的 Android SDK 文件（体积大，不进版本库）
set -e
cd "$(dirname "$0")"
mkdir -p tools

BASE_ANDROID_JAR="https://dl.google.com/android/repository/platform-34_r03.zip"
BASE_BUILD_TOOLS="https://dl.google.com/android/repository/build-tools_r34-linux.zip"

if [ ! -f tools/android.jar ]; then
  echo "下载 android-34 platform ..."
  curl -L "$BASE_ANDROID_JAR" -o /tmp/platform-34.zip
  unzip -p /tmp/platform-34.zip "android-14/android.jar" > tools/android.jar
  rm -f /tmp/platform-34.zip
fi

if [ ! -f tools/d8.jar ]; then
  echo "下载 build-tools 34（只要 d8.jar）..."
  curl -L "$BASE_BUILD_TOOLS" -o /tmp/bt34.zip
  unzip -p /tmp/bt34.zip "android-14/lib/d8.jar" > tools/d8.jar
  rm -f /tmp/bt34.zip
fi

echo "OK: $(ls -lh tools/)"
