#!/bin/bash
# 打一个新版本：改版本号 → 构建 → 存档 → git tag
# 用法: bash release.sh 0.2.0 "改了什么"
set -e
cd "$(dirname "$0")"
VER="$1"
NOTE="$2"
if [ -z "$VER" ]; then echo "用法: bash release.sh <版本号，如 0.2.0> [说明]"; exit 1; fi
[ -z "$NOTE" ] && NOTE="v$VER"

DEST=/sdcard/Download/DSH-Go/buguplayer-releases
mkdir -p "$DEST"
STAMP=$(date +%Y%m%d)

# 1) 写版本号进清单（versionCode = 主*10000 + 次*100 + 修订）
IFS=. read -r MAJ MIN REV <<< "$VER"
CODE=$(( MAJ*10000 + MIN*100 + ${REV:-0} ))
sed -i -E "s/android:versionCode=\"[0-9]+\"/android:versionCode=\"$CODE\"/" AndroidManifest.xml
sed -i -E "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VER\"/" AndroidManifest.xml

# 2) 构建
bash build.sh

# 3) 存档：APK + 源码 tar.gz/zip + git bundle
NAME="BuguPlayer-src-v$VER-$STAMP"
cp out/BuguPlayer.apk "$DEST/BuguPlayer-v$VER.apk"
rm -rf /tmp/pkg && mkdir -p /tmp/pkg/"$NAME"
git archive --format=tar HEAD | tar -x -C /tmp/pkg/"$NAME"
(cd /tmp/pkg && tar czf "$DEST/$NAME.tar.gz" "$NAME" && zip -qr "$DEST/$NAME.zip" "$NAME")
git bundle create "$DEST/buguplayer-git-v$VER.bundle" --all

# 4) 提交 + tag
git add -A
git commit -q -m "v$VER：$NOTE" || echo "(无改动可提交)"
git tag -f "v$VER" -m "v$VER $NOTE"

echo
echo "=== v$VER 已归档到 $DEST ==="
ls -lh "$DEST" | tail -6
