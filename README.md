# 布谷演奏器 BuguPlayer

安卓手机自动弹《星布谷地》竖笛。从 [布谷琴谱](https://bugu-tunes.yixiaojiu.com) 导入谱面，用无障碍手势自动点游戏底部的 7 个音键（do re mi fa sol la ti）。

## 当前版本

v0.2.2 —— 见 CHANGELOG.md

## 功能

- **曲库**：内置布谷琴谱 17 首；支持在线刷新站点曲库
- **导入新谱面**：一个输入框自动识别三种内容
  - `https://bugu-tunes.yixiaojiu.top/song?id=xxxx` 链接 → 联网抓取
  - 布谷琴谱的 JSON 对象或数组 → 直接入库（可一次多首）
  - 手打谱面文字 → 存成自己的曲子
  - 也支持从别的 App「分享文本」过来、浏览器里直接点开曲谱链接
- **谱面语法**（与网站 1:1 一致）
  - `A S D F J K L` = do re mi fa sol la ti，也认小写和 `1-7`
  - `|` 分小节
  - `-` 延长上一个音
  - `0` 休止
  - `[ASDF]` 把一拍平分给括号内每个音
- **演奏**：BPM 可调、速度 0.25x–3.0x、可指定起始小节、可循环
- **校准**：全屏半透明覆盖在游戏上，依次点 7 个音键，坐标存在本机；换分辨率会自动等比缩放

## 第一次使用

1. **① 校准键位** —— 进游戏竖笛界面（横屏，底部 7 个圆形音键），依次点 do→ti
2. **② 开无障碍** —— 系统设置 → 无障碍 → 已安装的应用 → 布谷演奏器 → 打开
   （安卓不允许 App 自己开无障碍，必须手动点）
3. **③ 悬浮窗** —— 允许「显示在其他应用上层」
4. 选曲 → **▶ 演奏**（会自动切回游戏），悬浮球里可暂停/停止

## 从源码构建

依赖：JDK 8+（本项目用 17）、Android SDK 的 `android.jar` 和 `d8.jar`、`aapt`(v1) / `zipalign` / `apksigner`。

```bash
# 1. 准备 SDK 文件（不进仓库，太大）
bash setup-tools.sh

# 2. 构建
bash build.sh
# 产物：out/BuguPlayer.apk
```

`setup-tools.sh` 需要能访问 Google 的 build-tools 与 platform 包。

构建流水线：

```
aapt package          → 生成 base.apk（资源 + 清单 + assets）
javac                 → 编译 src/ 到 out/classes
d8                    → 转 classes 为 dex
zip -j (store 不压缩)  → 塞进 apk
zipalign              → 4 字节对齐
apksigner             → 签名（v2/v3）
```

签名密钥：`signing/release.store`，alias `buguplayer`，口令存在同目录 `signing/password`。
**同一个包名升级必须用同一个密钥**，否则装不上（要先卸载，会丢校准和导入的曲子）。换机器构建时记得把 `signing/` 一起带走。

## 目录

```
AndroidManifest.xml            清单（4 个组件 + 分享/深链过滤器）
build.sh                       构建脚本
setup-tools.sh                 拉取 android.jar / d8.jar
assets/songs.json              内置 17 首曲库
res/                           图标、文案、无障碍配置
signing/release.store          签名密钥
src/com/bugu/player/
  MainActivity.java            主页：曲库、校准/无障碍/悬浮窗入口、演奏
  ImportActivity.java          导入新谱面（三合一输入框）
  SheetImport.java             导入内容识别与校验
  SheetParser.java             谱面解析（网站语义的完整实现）
  Song.java                    曲子数据
  SongStore.java               曲库存储（内置 assets + 导入 SharedPreferences）
  OnlineLibrary.java           在线曲库抓取（Next.js chunk 扫描）
  Player.java                  演奏引擎（时间轴 + 无障碍手势）
  Calibration.java             7 键坐标存储与缩放
  CalibrateActivity.java       校准界面
  AutoPlayerService.java      无障碍服务
  FloatingService.java        悬浮球与控制面板
  UiKit.java                   极简代码 UI
```

## 已知限制

- 只做了竖笛（7 键）。游戏里其他乐器键位不同，需要另做校准方案
- 在线曲库靠扫 Next.js 的 chunk 文件，站点改版可能失效
- 手势点击有系统调度延迟，快节奏曲子（BPM 180 以上）可能略有粘连，可先降速度试试

## 上传到 GitHub

这个仓库可以直接推送，签名材料不在版本控制里。

### 方式一：从源码目录推

```sh
cd BuguPlayer-v0.2.0-full
git init
git remote add origin git@github.com:<你的用户名>/buguplayer.git
git add -A
git commit -m "初始提交"
git branch -M main
git push -u origin main
```

先在 GitHub 上新建一个空仓库，不要勾选 README / .gitignore / license。

### 方式二：从 git bundle 恢复全部历史

```sh
git clone buguplayer-git-v0.2.0.bundle buguplayer
cd buguplayer
git remote set-url origin git@github.com:<你的用户名>/buguplayer.git
git push -u origin --all
git push origin --tags
```

### 注意

- 仓库里**不含**签名密钥库。build.sh 首次构建会自动生成 signing/release.store，并把随机口令写进 signing/password，两者都被 .gitignore 排除，不要提交。
- 要和以前装过的版本互相覆盖安装，需要保留原密钥库；重新生成会签名不一致，得先卸载旧版。
- tools/（android.jar、d8.jar）也没进仓库，跑 ./setup-tools.sh 拉取。
