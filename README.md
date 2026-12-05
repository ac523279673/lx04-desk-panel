# 把小爱触屏音箱 LX04 改造成桌面信息面板

> 一台 2018 年的小爱触屏音箱，刷成 Android 8.1 + root，卸掉全部小米服务，装上 [PhoneBox](https://github.com/ersinkoc/phonebox) 当桌面，再补一个自建的自动背光服务把这块又暗又钝的屏幕救回来。
>
> 本文记录的是**实测跑通的完整路径**（含踩坑），命令可以直接抄。

![面板效果](docs/panel-home.jpg)

**目录**：0. 基线 · 1. 刷机与 root · 2. 准备 · 3. 精简预装 · 4. 装 PhoneBox · 5. 去灰带 · 6. 设为桌面 · 7. 自动亮度 · 8. 命令速查 · 9. 踩坑清单

---

## 0. 这台机器的基线

| 项 | 值 |
| --- | --- |
| 型号 | LX04（小爱触屏音箱） |
| 固件指纹 | `XiaoAiTongXue/mi_lx04/mi_lx04:8.1.0/O11019/1616131169:userdebug/test-keys` |
| 系统 | Android 8.1.0 / SDK 27，userdebug，test-keys |
| ABI | armeabi-v7a |
| 屏幕 | 800×480，240 dpi |
| Root | `/system/xbin/su`，`adb root` 可用 |
| 签名 | AOSP testkey（可以自己签系统级 APK 直接装） |

---

## 1. 刷机与 root（MTK 下载模式）

### 1.1 LX04 没有 fastboot

LX04 是 MTK 平台，国内原厂固件既不给可用的 fastboot，也没有带菜单的 recovery。所谓「刷机模式」其实是联发科的 **Preloader / BROM 下载模式**，配合 SP Flash Tool 或 mtkclient 使用。

### 1.2 进入下载模式

1. 拔掉电源线——LX04 没有电池，拔线就是彻底断电，等屏幕完全黑掉
2. 按住顶部的「音量+」键**不要松手**
3. 保持按住，把能传数据的 Micro-USB 线插进电脑
4. 设备管理器里出现 `MediaTek PreLoader USB VCOM (Android)` 或 `MediaTek USB Port` 就说明进了下载模式，此时可以松手；屏幕全程黑屏是正常的

本机实测（Win11 + 普通数据线）：插上瞬间先枚举 **BROM** `MediaTek USB Port (PID_0003)` → COM7，约 5 秒后切到 **PreLoader** `MediaTek PreLoader USB VCOM (PID_2000)` → COM8，再 3 秒就消失了——没人应答，它自己继续启动进系统。

所以**不要用「插上看一眼有没有反应」判断成败**，Preloader 只挂 3~5 秒是常态。

### 1.3 驱动

刷机包里一般带 `Mediatek-Drivers-Install.bat`，双击跑完看到 "All done" 即可。Win10/Win11 多数情况免驱。

本机核到的是 MediaTek 的 `cdc-acm.inf`（oem3.inf，3.0.1504.0，微软签名），硬件 ID 正好覆盖三个关键口：

| PID | 阶段 |
| --- | --- |
| `PID_0003` | BROM（BootROM） |
| `PID_2000` | PreLoader |
| `PID_2001` | DA（Download Agent） |

它底层调系统自带的 `usbser.sys`，不需要额外装东西。**SP Flash Tool 不需要 UsbDk**；只有跑 mtkclient（Python 那套）才要装 UsbDk。

### 1.4 顺序错了就永远刷不上

```text
音箱断电 → SP Flash Tool 先点 Download 进入等待 → 再按住音量+插线 → 抓到 PreLoader 开始跑进度 → 松手
```

反过来「先插线、再开工具」必失败：那 3 秒窗口在你打开工具的功夫就过去了。

### 1.5 SP Flash Tool 选项

- 模式选 `Download Only` 或 `Firmware Upgrade`
- **绝对不要选 `Format All + Download`**：它会连 `proinfo`、`nvram` 一起清掉，序列号和射频校准数据随之报废，原系统也回不去
- 刷之前先用 mtkclient 备份单机数据（nvram 是每台机器独有的）：

```bash
python mtk.py r proinfo proinfo.img --noreconnect
python mtk.py r nvram   nvram.img   --noreconnect
python mtk.py da seccfg unlock        # 解锁 bootloader
```

> 刷本文这份官改包可以跳过解锁这步——它本身已解锁并预置 root（见 1.9）；只有刷官方原版固件才需要自己解。

### 1.6 刷完黑屏起不来

基本都是 preloader 没对上。给 X04G 国际版固件刷机时，需要把 `boot1_for_microx04g.bin` 单独写进 preloader 分区再断电重启；刷国内版固件则用回原包里的 preloader，别混用。

> 国际版 X04G 是 Android 10、动态分区、自带 recovery，能进 fastboot；国内版 8.1 只能靠 Preloader 刷。两套固件不通用，刷错就是黑屏。

### 1.7 附带：怎么进 recovery

关机状态下同时按住「音量+」和「音量-」，再插电，屏幕出现 **No Command** 就是 recovery。在这个界面先按住静音键、再点一下「音量+」可以调出菜单。国内原版固件没有 fastboot 入口；刷了 X04G 国际版后菜单里才有 `Enter fastboot`。

### 1.8 刷完验收

```bash
adb devices
adb root                                  # 期望：adbd is already running as root
adb shell id                              # 期望：uid=0(root) ... context=u:r:su:s0
adb shell getprop ro.build.fingerprint
# 本例：XiaoAiTongXue/mi_lx04/mi_lx04:8.1.0/O11019/1616131169:userdebug/test-keys
adb shell su 0 id                         # 走 su 取根，同样应返回 uid=0
```

### 1.9 刷完直接就是 root，不用再折腾

这份官改包是**预置 root** 的，刷完开箱即用：不用 Magisk、不用 `mtk.py da seccfg unlock`、也不用再刷 boot 补丁。

| 证据 | 本机实测 |
| --- | --- |
| `adb root` | `adbd is already running as root`（无授权弹窗） |
| `adb shell id` | `uid=0(root) ... context=u:r:su:s0` |
| `ls -l /system/xbin/su` | `-rwsr-x--- 1 root shell 16264` —— setuid root，App 也能申请 |
| `getprop ro.debuggable` | `1` |
| `getprop ro.build.type` | `userdebug` |
| `getprop ro.build.tags` | `test-keys` |
| `getenforce` | `Enforcing`（su 运行在 `u:r:su:s0`，不受限） |

两个容易踩的点：

- 这是**老式 su**，语法为 `su 0 <命令>`，**不认 `su -c`**（会报 `su: invalid uid/gid '-c'`）
- `ro.secure=1` 但 `ro.debuggable=1`，所以 `adb root` 直接有效；换正式版固件就没这个待遇

因为已经是 root，后面所有步骤都不用额外提权：卸载系统应用、改 `/system`、用 AOSP testkey 自签 APK 直接装。

### 1.10 固件与资料出处

**固件网盘（本文设备所用，夸克网盘，无需提取码）**：<https://pan.quark.cn/s/f1a62989311a>

目录 `lx04 刷机` 里三个文件：

| 文件 | 大小 | 用途 |
| --- | --- | --- |
| `驱动.exe` | 23.1 MB | MediaTek VCOM 驱动，等同 1.3 节的 `Mediatek-Drivers-Install.bat` |
| `Lx04官方刷机工具.zip` | 57.5 MB | SP Flash Tool + scatter，刷机主工具 |
| `↑小爱触屏-LX04_2.99.99-官改-SP4 (最新).7z` | 652.9 MB | 官改固件，带 root，刷完即 `userdebug/test-keys` |

本文这台机器刷的就是这份官改包，指纹 `mi_lx04:8.1.0/...:userdebug/test-keys` 与之一致，**刷完就是 root**（详见 1.9）。

其他参考：

- XDA 原帖（X04G 解锁、装自定义应用、LX04↔X04G 互刷）：<https://xdaforums.com/t/4666408/>
- 国内版刷国际版的实操记录（含踩坑）：<https://www.bilibili.com/opus/952926687514853379>
- View-Assist 的 LX04/X04G 设备页（recovery、fastboot 说明）：<https://dinki.github.io/View-Assist/docs/supported-devices/android-devices/xiaomi-smart-clock>

> 网盘流传的固件包质量参差，有 MD5 就校验一下；刷之前务必先备份 `proinfo` 与 `nvram`。

---

## 2. 准备

**设备侧**

- 已按上一节刷好 userdebug 固件并能 `adb root`
- USB 驱动装好，`adb devices` 能看到设备

**电脑侧**

- [platform-tools](https://developer.android.com/tools/releases/platform-tools)（`adb`）
- JDK 17（`javac`）
- Android SDK 的 `android.jar`（任意 API 35 的即可，只用来编译）
- `build-tools`（`aapt2` / `d8` / `zipalign` / `apksigner`）
- `testkey.pk8` + `testkey.x509.pem`（AOSP 测试签名，自行从 AOSP 或你的 ROM 里取）

```powershell
$ADB = "C:\platform-tools\adb.exe"
$S   = "192.168.5.36:5555"      # USB 序列号带斜杠时必须加引号，建议直接用无线 adb
& $ADB connect $S
& $ADB -s $S shell getprop ro.build.version.sdk
```

> 同一网段还有别的设备时，**所有命令都要带 `-s`**，否则会把别人的机器刷了。

---

## 3. 精简预装

原厂那套东西留着没用还抢资源：爱奇艺、B 站、米家、Mesh 网关、小爱 MQTT、小爱桌面。

`pm uninstall -k --user 0` 对当前用户卸载，不动 `/system`，随时能装回来：

```bash
adb shell pm uninstall -k --user 0 com.qiyi.video.speaker                  # 爱奇艺（音箱版）
adb shell pm uninstall -k --user 0 tv.danmaku.bili                        # 哔哩哔哩 TV
adb shell pm uninstall -k --user 0 com.xiaomi.smarthome                   # 米家
adb shell pm uninstall -k --user 0 com.xiaomi.mesh.gateway                # 蓝牙 Mesh 网关
adb shell pm uninstall -k --user 0 com.xiaomi.mico.mqtt.service.application # 小爱 MQTT 服务
adb shell pm uninstall -k --user 0 com.xiaomi.micolauncher                # 小爱桌面
```

恢复：

```bash
adb shell pm install-existing com.xiaomi.micolauncher
```

保留的：`com.xiaomi.mico.gallery`（相册）、`com.netease.cloudmusic.iot`（网易云音乐），不影响使用。

---

## 4. 装 PhoneBox 面板

PhoneBox 是「手机/平板当电脑副屏面板」的开源项目：PC 端跑 Agent，设备端装 APK，走局域网通信，能显示时钟、天气、CPU/GPU/内存/网络、媒体控制，还能放一排应用快捷方式。

### 4.1 PC 端

下载 release，解压后运行 `PhoneBoxAgent.exe`。配置文件在 `%APPDATA%\PhoneBox\config.json`，关键项：

```json
{
  "lan": { "enabled": true, "port": 8766 },
  "weather": { "city": "青田县", "lat": 28.139, "lon": 120.29 }
}
```

需要开机自启就注册到 HKCU：

```powershell
New-ItemProperty -Path "HKCU:\Software\Microsoft\Windows\CurrentVersion\Run" `
  -Name "PhoneBoxAgent" -Value "E:\PhoneBox\agent\PhoneBoxAgent.exe" -PropertyType String -Force
```

### 4.2 设备端

```bash
adb install -r PhoneBox.apk      # 包名 net.oxog.phonebox.deskpanel
```

### 4.3 配对：没有摄像头怎么扫码

面板的配对是一个二维码 + 深链。LX04 没有摄像头，所以**不要扫码，直接把深链丢进 App**：

```bash
adb shell am start -a android.intent.action.VIEW \
  -d "https://ersinkoc.github.io/phonebox/pair/#v=1&pc=<配对参数>"
```

屏幕上会弹出配对确认框（显示电脑名和配对码），点「配对」即可。之后纯 Wi-Fi 通信，拔掉 USB 也不影响。

> 配对参数从 PC 端 `POST http://127.0.0.1:8765/api/pair/start` 取，或在 App 里手动输入 PC 的 IP。

### 4.4 快捷键 / 主题 / 壁纸

- **快捷键**：`config.json` 的 `shortcuts` 数组，填 exe 绝对路径即可，图标自动从 exe 提取（12 个实测正常）
- **主题**：`display.theme`（`default` / `white` / `amoled`）
- **壁纸**：需要 PNG 原始字节 POST 上去，**不是** form-data：

```powershell
$png = [IO.File]::ReadAllBytes("wallpaper-white.png")
Invoke-RestMethod -Uri "http://127.0.0.1:8765/api/settings/wallpaper" `
  -Method Post -ContentType "image/png" -Body $png
# 返回 {"version":"639320563063052873"} 表示已生效
```

改完 `config.json` 要重启面板 App：`am force-stop` + `am start`。

![快捷方式页](docs/shortcuts.png)

---

## 5. 干掉顶部那条灰带

白底主题下，屏幕顶部总有一条 36px 的灰带，看着像漏光，其实是 SystemUI 的 StatusBar 窗口（半透明底 + `fillx36`，36px = 24dp）。

```bash
adb shell settings put global policy_control immersive.full=*
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell killall com.android.systemui
```

重启 SystemUI 后 `dumpsys window` 里 StatusBar 变成 `shown=false alpha=0.0`，顶部像素回到纯白。

验证方法（截图量像素，比肉眼可靠）：

```bash
adb shell screencap -p /sdcard/s.png && adb pull /sdcard/s.png
# 顶部若干行应为纯白 255,255,255；若还是 151,151,152 就是没生效
```

---

## 6. 设为桌面（关键一步）

PhoneBox 自带一个 `HomeAlias` 桌面组件，但**默认是禁用状态**，所以直接 `set-home-activity` 会报：

```
java.lang.IllegalArgumentException: Component ... cannot be home on user 0
```

正确顺序是先让 App 自己把组件启用起来——把配置里的 `display.homeScreen` 改成 `true`，重启面板：

```powershell
$p = "$env:APPDATA\PhoneBox\config.json"
$j = Get-Content $p -Raw | ConvertFrom-Json
$j.display.homeScreen = $true
$j | ConvertTo-Json -Depth 30 | Set-Content $p -Encoding UTF8
```

```bash
adb shell am force-stop net.oxog.phonebox.deskpanel
adb shell am start -n net.oxog.phonebox.deskpanel/.MainActivity
```

然后再设默认桌面：

```bash
adb shell cmd package set-home-activity net.oxog.phonebox.deskpanel/.HomeAlias

# 验证
adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
```

生效后：开机直接进面板（没有原厂桌面的闪屏），按 Home 键也回面板。

**回退**（换回原厂桌面）：

```bash
adb shell pm enable com.gkid.gkidshow
adb shell cmd package set-home-activity com.gkid.gkidshow/l.l
```

> 原厂 Launcher 的类名被混淆成了 `l.l`，别写成 `.MainActivity`。

---

## 7. 自动亮度：系统自带的救不了，只能自己写一个

### 7.1 现象

屏幕常年暗，`/sys/class/leds/lcd-backlight/brightness` 一直是 **51/255**。

### 7.2 两个独立的根因

**根因 A：PhoneBox 自己压亮度。** `dumpsys window` 里主窗口带 `sbrt=0.2010884`，即 App 把窗口亮度钉在 `0.201×255≈51`，系统设置被完全覆盖（`mScreenBrightnessOverrideFromWindowManager=51`）。对应配置项 `display.autoBrightness`，关掉就好：

```json
{ "display": { "autoBrightness": false } }
```

关掉后 `mScreenBrightnessOverrideFromWindowManager=-1`，系统亮度重新生效。

**根因 B：系统自动亮度在这块屏上是废的。** LIGHT 传感器（MTK，handle 0x5）常年只报 **2–5 lux**，系统曲线即使把偏移拉满也只给到 55/255：

| `screen_auto_brightness_adj` | 实际亮度（255 制） |
| --- | --- |
| -0.5 | 1 |
| 0 | 3 |
| 0.5 | 51 |
| 0.9 | 46 |
| 1.0 | 55 |

结论：这条路走不通，必须绕开系统曲线自己算。

### 7.3 方案：一个 13KB 的前台服务

源码在 [`autobright/`](autobright/)，逻辑很简单：

- 监听 `TYPE_LIGHT`，取 5 点滑动平均
- `亮度 = clamp(min + (lux - 1) × slope, min, max)`
- 与上次差 ≥2 才写 `Settings.System.SCREEN_BRIGHTNESS`
- 强制 `SCREEN_BRIGHTNESS_MODE = MANUAL`，避免和系统自动亮度打架
- 前台通知 + `BOOT_COMPLETED` 自启

推荐曲线 `min=205, slope=6, max=255`（代码里的兜底默认是 `190:6:255`，装上后按下文写一次配置文件即可），实测：

| 环境光 | 输出亮度 |
| --- | --- |
| 2 lux | 211 |
| 3 lux | 217 |
| 5 lux | 229 |

因为传感器基本不动（永远是 2–5 lux），实际观感是「稳定偏亮 + 强光下再提一点」——这正是这块屏需要的。

### 7.4 编译

`autobright/build.ps1` 一条命令搞定（javac → d8 → aapt2 → 塞 dex → zipalign → apksigner）：

```powershell
.\autobright\build.ps1 `
  -AndroidJar "C:\android\platforms\android-35\android.jar" `
  -BuildTools "C:\android\build-tools\34.0.0" `
  -KeyPk8 "C:\keys\testkey.pk8" `
  -CertPem "C:\keys\testkey.x509.pem"
```

### 7.5 安装与配置

```bash
adb install -r autobright/lx04-autobright.apk
adb shell appops set com.lx04.autobright WRITE_SETTINGS allow
adb shell am start-foreground-service -n com.lx04.autobright/.AutoBrightService
```

曲线可在设备上改，不用重装（服务每 30 秒重载一次）：

```bash
# 格式：min:slope:保留位:max
adb shell run-as com.lx04.autobright sh -c 'echo 205:6:0:255 > files/autobright.cfg'
# 嫌暗就把 min 提到 215~225
```

> 为什么用 `run-as` 写私有目录而不是 `/sdcard/xxx.cfg`？因为普通 App 没有 `READ_EXTERNAL_STORAGE`，读 `/sdcard` 会静默失败并回落到默认值——这个坑我踩过了。

验证：

```bash
adb shell settings get system screen_brightness
adb shell cat /sys/class/leds/lcd-backlight/brightness
adb shell logcat -d -s LX04AB        # 应看到 "lux=3.0 -> 217"
```

---

## 8. 命令速查

| 目的 | 命令 |
| --- | --- |
| 看当前亮度链路 | `dumpsys power \| grep -E 'mScreenBrightness'` |
| 看是否有窗口覆盖 | `dumpsys window windows \| grep -A8 MainActivity \| grep -oE 'sbrt=[-0-9.]+'` |
| 看背光节点 | `cat /sys/class/leds/lcd-backlight/brightness` |
| 看传感器读数 | `dumpsys sensorservice \| grep -A 10 'LIGHT: last'` |
| 看谁在前台 | `dumpsys window \| grep -m1 mCurrentFocus` |
| 截图（别用 exec-out 重定向） | `screencap -p /sdcard/s.png` + `adb pull` |

---

## 9. 踩坑清单

| 现象 | 原因 | 解法 |
| --- | --- | --- |
| `javac` 报「编码 GBK 的不可映射字符」 | 源文件 UTF-8，Windows 默认 GBK | 加 `-encoding UTF-8` |
| `apksigner` 报 FileNotFoundException | `--key` 路径写成 `build-tools\..\testkey.pk8`，多退了一级 | 用绝对路径，别拼 `..` |
| 截图拉下来打不开 | `adb exec-out screencap -p > x.png` 在 Windows 下被 CRLF 污染 | 先 `screencap` 到 `/sdcard` 再 `adb pull` |
| App 读不到 `/sdcard/xxx.cfg` | 没申请 `READ_EXTERNAL_STORAGE` | 改成 App 私有目录 + `run-as` 写入（或 `android:debuggable="true"`） |
| `set-home-activity` 报 `cannot be home` | 目标组件是 disabled | 先让它 enabled（PhoneBox 改 `display.homeScreen=true` 后自启） |
| 改了配置没反应 | 只改了 PC 端 config，没重启面板 | `am force-stop` + `am start` |
| 重启后灰带回来 | `policy_control` 没被持久化到重启 | 重下命令 + 重启 SystemUI，或写成开机脚本 |

### 附：WebView 升级（实验，未完成）

试过从 APKMirror（走 apk.now 镜像拿真链）下 Android 8.0+ 的 armeabi-v7a WebView，改 `AndroidManifest` 与 `resources.arsc` 的包名为 `com.android.webview`、补 `android.webkit.PacProcessor` 接口、编 `classes2.dex`、AOSP testkey 重签、zipalign 后 `adb install -r`。

即使装上了，`dumpsys webviewupdate` 仍可能返回 `null`（WebViewUpdateService 只认系统预置的那份）。补救：

```bash
adb shell cmd webviewupdate install-existing com.android.webview
adb shell pm enable com.android.webview
```

这条路依赖厂商 ROM 的具体实现，**没有在 LX04 上跑通**，仅作记录。日常使用 PhoneBox 面板并不需要升级 WebView。

---

## 10. 许可与致谢

- 本文与 `autobright/` 源码：MIT
- [PhoneBox](https://github.com/ersinkoc/phonebox)：遵循其原仓库许可
- AOSP testkey 仅用于自用设备的重签，别拿去签分发件

刷机有风险，变砖自己负责。
