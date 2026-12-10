# 布谷演奏器 BuguPlayer

> **纯 AI 生成**
>
> 这个仓库里的全部代码、注释、文档都由 AI 编写。作者只负责提需求和挑毛病，没有手写任何一行 Java。
> 代码能跑，测试也过，但请把它当成没人做过 code review 的东西：用之前自己读一遍源码，出问题也别意外。

《星布谷地》的竖笛只有七个键，手动弹完一首两分钟的曲子，手指是真的会酸。这个 App 替你点那七个键。

谱面从 [布谷琴谱](https://bugu-tunes.yixiaojiu.com) 导入，或者自己手打。演奏靠安卓无障碍的手势接口发点击，不读屏幕内容，也不碰游戏内存。

下载：[Releases](https://github.com/ArkNovice/BuguPlayer/releases) 里的 `BuguPlayer-v0.2.2.apk`。

## 先说清楚两件事

**它只认竖笛。** 游戏里别的乐器键位不一样，现在没做。

**它是纯 Java。** APK 里只有一个 `classes.dex`，没有 `lib/` 下的原生库。所以不分 arm64、armeabi 还是 x86，一台机器能装就能跑。最低 Android 7.0（API 24）。

## 装完要做三步

1. **校准键位**：先进游戏打开竖笛界面，横屏，底部七个圆键。回 App 点「① 校准键位」，按 do→ti 的顺序在覆盖层上依次点七个位置。
2. **开无障碍**：系统设置 → 无障碍 → 已安装的应用 → 布谷演奏器 → 打开。安卓不允许 App 自己开这个开关，必须手动点。
3. **给悬浮窗权限**：允许「显示在其他应用上层」。

然后回 App 选曲子，点「▶ 演奏」。它会自己切回游戏，屏幕上留一个悬浮球，点开能暂停、继续、停止。

换手机或者改分辨率不用重新校准，坐标按屏幕比例自动缩放。真跑起来手感不对，重校一遍更快。

## 谱面怎么写

语法和布谷琴谱网站一致，一个字符一个音。

| 写法 | 意思 |
| --- | --- |
| `A S D F J K L` | do re mi fa sol la ti |
| `1` – `7` | 同一件事，数字写法 |
| `a s d` | 小写也认 |
| `\|` | 小节线 |
| `-` | 延长上一个音 |
| `0` | 休止 |
| `[ASDF]` | 把这一拍平分给括号里每个音 |

举个例子，《小星星》开头：

```
A A J J | K K J - | F F D D | S S A -
```

导入框认得三种东西：曲库链接、布谷琴谱导出的 JSON（单个或数组，能一次倒进多首）、或者直接粘谱面文字。从别的 App 分享文本过来也行。

内置了 17 首，够玩一阵。

## 快节奏曲子会吞音吗

修过一次。v0.2.1 之前相邻两个音之间没留抬手间隔，游戏把那一下当成一次长按，只听得到前一个音。

现在的做法是相邻音之间强制留 18 毫秒的抬手时间（60 Hz 屏幕刷新一帧是 16.7 毫秒，18 稍微多一点），起拍时间不变，只是按住变短。同键连按和 `[DJ] [KJ] [KJ]` 这种交替连按都覆盖到了。

还吞的话有两个办法：把速度降到 0.8x 试试，或者去提个 issue 并带上曲名。真要调，18 这个数是 `Player.RELEASE_GAP_MS`，改大一点会更容易被识别，但极端快的曲子可能开始漏音。

## 从源码构建

需要 JDK 8 以上、Android SDK 的 `android.jar`、以及 `aapt` / `zipalign` / `apksigner` / `d8.jar`。

```bash
bash setup-tools.sh   # 拉 android.jar 和 d8.jar 到 tools/，大约 90 MB
bash build.sh         # 产物在 out/BuguPlayer.apk
```

`setup-tools.sh` 要能访问 Google 的下载服务器。国内网络可能得自己想办法，我是在本机用 `fetch` 直接下的 Google 官方包，然后核对官方清单里的 SHA-1。

构建其实就是六步，没有 Gradle：

```
aapt package         资源 + 清单 + assets → base.apk
javac -source 8       编译 src/ → out/classes
d8 --min-api 24       classes → classes.dex
zip (store 不压缩)    把 dex 塞进 apk
zipalign -f 4         4 字节对齐
apksigner             签名，v2 + v3（v1 是 JAR 签名，这里没用）
```

## 签名

密钥在 `signing/release.store`，alias `buguplayer`，4096 位 RSA。`build.sh` 里生成密钥那行也写的 4096，和你手上那把一致。**这个文件不在仓库里**，`.gitignore` 挡着，而且不该出现在任何分发包里。

口令从环境变量 `BUGU_KS_PASS` 读，没设就读本地的 `signing/password`。

拿同一个包名升级，必须用同一把密钥，否则装不上，得先卸载，卸载会丢掉校准坐标和你导入的所有曲子。换机器构建记得把 `signing/` 一起带走。

顺带说一句：这个项目的旧密钥曾经跟着一份分发包漏出去过，所以 v0.2.1 换过一次密钥。换签名意味着那一版必须卸载重装。别再犯第二次。

## 测试

`tests/` 里有两个东西，都不用 Android 环境，有 JDK 就能跑：

```bash
python tests/test_parser.py          # 谱面解析：分拍、延长、休止、空分组
python tests/test_repeat_gesture.py  # 手势时序：同键连按、交替连按的抬手间隔
```

它们跑在真 JVM 上，直接反射 `Player.java` 里的静态方法，不是 mock 出来的假实现。改演奏调度之前先跑一遍这两个。

## 目录

```
src/com/bugu/player/
  MainActivity.java        主页：曲库列表、校准入口、无障碍状态
  ImportActivity.java      导入界面，三合一输入框
  SheetImport.java         判断粘进来的是什么，校验，入库
  SheetParser.java         谱面解析，网站语义的完整实现
  Song.java                曲子数据 + JSON 互转
  SongStore.java           内置曲读 assets，导入曲存 SharedPreferences
  OnlineLibrary.java       在线曲库，扫 Next.js 的 chunk 文件
  Player.java              演奏引擎，时间轴 + 无障碍手势
  Calibration.java         七个坐标的存储与缩放
  CalibrationOverlay.java  校准用的全屏半透明覆盖层
  AutoPlayerService.java   无障碍服务
  FloatingService.java     悬浮球和控制面板
  SheetViewActivity.java   看谱界面，能试听
  SheetBoard.java          看谱板，自己画的
  UiKit.java               极简代码 UI，没用 XML 布局
tests/                     两个回归脚本
assets/songs.json          内置 17 首
res/                       图标、文案、无障碍配置
```

## 已知限制

- 只做了竖笛七个键，别的乐器得另做校准方案
- 在线曲库靠扫站点打包出来的 chunk 文件，人家改版就可能失效
- 无障碍手势有系统调度延迟，BPM 很高再加 3.0x 速度时，粘连还是有可能出现
- 没做深色模式，颜色是写死的
- 只有中文

## 许可

没定。你要拿去改、拿去发，随便，出了问题别找我。谱面版权归各自作者和布谷琴谱，内置那 17 首只当作示例。
