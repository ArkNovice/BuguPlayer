#!/bin/bash
# 布谷演奏器 一键构建：aapt(v1) -> javac -> d8 -> zip -> zipalign -> apksigner
set -e
cd "$(dirname "$0")"

# JAVA_HOME：优先用环境里已有的，否则找本机 jdk
if [ -z "$JAVA_HOME" ]; then
  for d in /usr/lib/jvm/java-17-openjdk-* /usr/lib/jvm/java-21-openjdk-* /usr/lib/jvm/java-11-openjdk-*; do
    [ -x "$d/bin/javac" ] && JAVA_HOME="$d" && break
  done
fi
if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "找不到 JDK，请先安装 openjdk-17-jdk 或设置 JAVA_HOME"; exit 1
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# 缺 SDK 文件就提示先跑 setup-tools.sh
if [ ! -f tools/android.jar ] || [ ! -f tools/d8.jar ]; then
  echo "缺少 tools/android.jar 或 tools/d8.jar，先运行： bash setup-tools.sh"; exit 1
fi
for t in aapt zipalign apksigner zip; do
  command -v $t >/dev/null 2>&1 || { echo "缺少命令：$t（apt install aapt zipalign apksigner 或 android-sdk-build-tools）"; exit 1; }
done

OUT=out
rm -rf $OUT
mkdir -p $OUT/classes $OUT/dex

echo "[1/6] aapt package"
aapt package -f -M AndroidManifest.xml -S res -A assets -I tools/android.jar -F $OUT/base.apk

echo "[2/6] javac"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath tools/android.jar \
  -d $OUT/classes \
  $(find src -name '*.java')

echo "[3/6] d8"
java -cp tools/d8.jar com.android.tools.r8.D8 \
  --min-api 24 --lib tools/android.jar \
  --output $OUT/dex $(find $OUT/classes -name '*.class')

echo "[4/6] package dex"
cp $OUT/base.apk $OUT/app.apk
(cd $OUT && zip -q -j app.apk dex/classes.dex)

echo "[5/6] zipalign"
zipalign -f 4 $OUT/app.apk $OUT/aligned.apk

echo "[6/6] sign"
# 签名口令从环境变量读；没设就用本地 signing/password（不进 git、不分发）
KS=signing/release.store
if [ -z "$BUGU_KS_PASS" ]; then
  if [ -f signing/password ]; then
    BUGU_KS_PASS=$(cat signing/password)
  else
    BUGU_KS_PASS=$(head -c 18 /dev/urandom | base64 | tr -d '/+=' | head -c 20)
    mkdir -p signing && printf '%s' "$BUGU_KS_PASS" > signing/password
    chmod 600 signing/password
  fi
fi
if [ ! -f $KS ]; then
  keytool -genkeypair -keystore $KS -alias buguplayer \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$BUGU_KS_PASS" -keypass "$BUGU_KS_PASS" \
    -dname "CN=BuguPlayer, O=Bugu, C=CN" >/dev/null 2>&1
fi
apksigner sign --ks $KS --ks-pass pass:"$BUGU_KS_PASS" --key-pass pass:"$BUGU_KS_PASS" \
  --out $OUT/BuguPlayer.apk $OUT/aligned.apk
apksigner verify $OUT/BuguPlayer.apk
aapt dump badging $OUT/BuguPlayer.apk | head -6
ls -la $OUT/BuguPlayer.apk
echo "OK: $PWD/$OUT/BuguPlayer.apk"
