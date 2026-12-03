# Phase 5 实施与验收 · Aico Deck Cast 0.6.0/12

2026-12-03。目标机为 USB 直连 X08A 924 user，Android 9/API 28，armeabi-v7a，1280 × 800/160 dpi，WebView 72.0.3626.121，MemTotal 986128 kB。Mac 为 Apple M4、arm64、macOS 26.6.2 (25G83)。沿用[实施计划](../plans/pro8-cast-next-implementation.md#8-phase-5--control-deck-和-launcher)、[正式需求](../plans/pro8-cast-next-requirements.md)和[验收矩阵](pro8-cast-next-acceptance.md)。

## Phase 4 集成审计

本地 `dev/deck` 与 `codex/cast-phase-4` 均为 `237b4343867ced0dae92f1c172ec6731a59fab2b`，均干净。已验证 `863a84e` 发行候选、`8065cb7` QA 时钟修复均为该提交祖先，`8065cb7` 以后双端源码无差异。执行 `git fetch origin` 后远端 `origin/dev/deck` 为 `3e6612c`。从已批准的本地集成提交创建 `codex/cast-phase-5` 及独立 Worktree `aico-deck-cast-p5`。

Phase 4 固定 Mac App 严格验签，通过与归档 ZIP 内可执行文件的逐字节比较。设备回拉 APK 与 53,675 B 原件一致，APK/ZIP 两个 SHA-256 与阶段报告一致。前序的 30 轮重进、30 分钟及两小时连续真实窗口与同机性能有据。用户已取消 Phase 5 启动门禁，实体副屏、真实手指、实体拔插、同拍、Launcher 共存等余项按原标准保留于[最终验收清单](pro8-cast-next-acceptance.md#最终验收清单)。[Phase 4 结果](pro8-cast-next-phase-4-results.md)

## 需求与实施

| 需求 / 用例 | 实施与已取证结果 |
|---|---|
| R03.07/08 · T22 | Control Deck 自定义单组按键和修饰键，按 bundle ID 绑定。通过待测应用的前台 PID 和 AX 焦点核验后派发。X08A 自定义 Command+A，真实 Cocoa 目标收到按键回执。 |
| R08.02 · T22 | 独立保存按应用的来源、四档画质和输入模式。来源为应用窗口或窗口所在显示器。X08A 保存配置、强停冷起后按配置发起投屏，Cocoa 窗口实际呈现，设备面板回读文字优先和虚拟鼠标。另保存“窗口所在显示器”并冷起，来源列表确认实选显示器。ART 小夹具通过未知按钮类型、无效按键/修饰键/标识以及图标和配置回退。 |
| R08.03 · T22 | 原生按钮网格，长按编辑、移动、删除，内置小型字符图标，最多 24 个条目。真机确认添加、排序、强停冷起保留、编辑图标和删除，取证后恢复初始按钮。 |
| R08.01、R06.04 · T23 | Cast APK 增加可固定的 `.ControlDeck` Launcher 别名，沿用应用枚举和明确组件启动。已装 Launcher 从应用列表及临时固定项打开，并返回原任务。真机执行访达及独立 Cocoa 样本启动/定位，确认未运行的样本从零启动，用户点击全屏后才转入投屏。 |
| R08.04 · T23/T31 | USB 回环复用 ADB reverse、DUMP 和一次性凭据。纯控制只处理心跳、停止和类型化动作。Mac 侧校验只读、辅助功能、动作、参数及目标，窗口投屏另验录屏并等待有效来源。媒体和输入在切换时释放。环回验证拒绝未知类型、路径形式、无效键、过期会话、缺能力和错误模式。真机确认无窗口、启动失败和仅观看拒绝回执，音量调节后恢复原值。应用窗口出帧及退出清层通过，整屏 48 kHz 试音确认声音关闭释放、重新开启恢复，返回控制台后无 Cast AudioTrack 或视频层。 |
| 全局 · T32 | Launcher 与音乐源码无差异，0.2.0 两产物均重建，Manifest 和 DEX 与此前本地产物相同。设备当前的 `local.vibeconsole.pro8` 0.1.9 可打开天气、音乐、文件、常用应用及新入口。已临时固定新增入口、移动次序、打开后返回，再移除临时项并核对原排序。默认 HOME 与既有账号保留。 |

Control Deck 选用现有 Cast APK 新 Activity，复用同一进程、鉴权、传输和回授。Launcher 侧使用已有应用管理能力。首次从无录屏权限的 Mac 启动时可监听纯控制，普通投屏仍要求录屏授权。默认按钮为访达、Safari 与 Mac 音量减/加。[VC2 v1 扩展](../design/pro8-cast-next-protocol.md#11-phase-5-usb-control-deck)

## 构建、质量和产物

双端实现提交 `9f356ef`，Mac 菜单状态修复为 `8dd4f45`，最终 Mac 发行代码含 `7a78ed4` 的仅观看协商修复。Android Java 8/SDK 34、min/target 28 构建通过，视口夹具通过。Java lint 现有 API 28 沉浸/返回/软键盘兼容及串行化警告保留。Mac Swift warnings-as-errors、发行和独立 QA 构建通过。生产传输环回含 30 轮合成出帧/退出、旧版能力、ADB 映射所有权、版本/鉴权、边界/截断、有界回授、来源代次、仅观看、画质、虚拟输入及 Phase 5 控制隔离。真机运行的是发行包。

| 正式签名产物 | Phase 4 · 0.5.0/11 | Phase 5 · 0.6.0/12 | 增量 |
|---|---:|---:|---:|
| Android Cast APK | 53,675 B | 65,963 B | +12,288 B |
| Mac ZIP | 208,394 B | 228,101 B | +19,707 B |
| Mac App 磁盘占用 | 600 KiB | 656 KiB | +56 KiB |

- `local.aicodeck.pro8.cast` APK SHA-256 `37006c0778f47e7d2334bedead2d8120fb72c92bfb3e9a47e411872a8c8d1afa`，与 X08A 同签名覆盖安装回拉一致。
- `local.aicodeck.mac.cast` ZIP SHA-256 `b8da37f000735487c0758db4929406be363e451b3f366c9c1458c90b421d951d`。固定入口沿用 Apple Development、Team `GF3CW7827F`，符合旧指定签名要求。ZIP 与固定入口可执行文件一致，真实录屏及辅助功能已取证。
- 构建入口为 `android/cast/build.sh` 和 `VIBE_MAC_SIGN_IDENTITY=… VIBE_CAST_BUILD_DIR=… mac/cast/build.sh`。Android 使用既有开发签名，Mac 签名从钥匙串引用。用于验收的发行包在主工作树 `Build/`，独立构建和证据在 Phase 5 Worktree。
- 回退原件在 `android/cast/build/phase-5-evidence/phase4-rollback/`。同目录另备仅提升 versionCode 的 0.5.0/12 同签名 APK，SHA-256 `d0f58f9f7a7676327bfbe2246fffe5b1251c81c1eec1c219373af1cbc8f8515a`。覆盖回退保留 Android 数据，Mac 正常退出后验签并在固定入口原位恢复。尚未执行回退安装。

## 同机性能与回归

阶段证据目录为 `android/cast/build/phase-5-evidence/`。性能以同一 USB X08A、同一 Mac 及其固定运行路径为条件，标准档分别三轮，每轮三次窗口。Phase 4 使用当时的归档签名包，Phase 5 使用上述回拉一致的发行包。实际 FPS 来自 SurfaceFlinger 呈现时间戳。Android CPU 取 `top`，PSS 取 `dumpsys meminfo`，Mac CPU/RSS 取 `ps`。

| 指标 | Phase 4 · 0.5.0/11 中位数（范围） | Phase 5 · 0.6.0/12 中位数（范围） |
|---|---:|---:|
| 标准档实显 FPS | 30.00（29.40–30.71） | 30.00（29.78–30.08） |
| Android 活动 PSS，MiB | 27.41（25.96–27.59） | 26.16（24.79–26.34） |
| Android CPU，% | 12.90（6.60–30.00） | 16.60（6.40–26.40） |
| Mac CPU，% | 11.80（8.70–12.70） | 11.80（4.20–13.30） |
| Mac RSS，MiB | 55.94（55.86–56.17） | 51.80（50.92–60.02） |

标准档达到 ≥27 FPS 实显目标，接收端 PSS 中位数减少 1.25 MiB。Android `top` 中位数比基线高 3.70 个百分点，单窗波动较大，保留同口径读数。对应样本为 `phase4-baseline-*-*.txt` 及 `phase5-release-final-*-*.txt`。真实应用窗口、音频和 Launcher 用例在实现提交 `9f356ef` 的发行包上完成。最终 Mac 候选含菜单状态及最小控制能力握手时保持仅观看的修复，后者加了协议回归。冷启动纯控制与最终性能对照均使用 `7a78ed4` 的签名包。

纯控制三轮各三次取样。Android PSS 为 26.88 MiB（25.72–27.39），Mac RSS 为 55.73 MiB（55.64–55.77），Mac CPU 为 0.30%（0.00–0.60）。三轮 Android 回环接收约 7.12、4.06、3.73 kbps，含 ADB 转发以外的同机回环流量。三轮来自动态标准档退回控制台，含前序同进程缓存。短窗 Android `top` 为 16.60%（2.80–34.30），读数不稳定。另在终止原投屏、重新选择 Mac“仅连接 Control Deck”后实测冷启动。Mac 配好 USB 后未拉起 Android 投屏，设备手动打开控制台后真实启动访达，全程无设备视频层，Mac 菜单显示纯控制。设备进程持续 15 秒的用户态与系统态 CPU 时间计数合增 1 tick。证据见 `phase5-pure-control-final.log` 和 `hardware-native-deck-release.log`。

输入与媒体回归证据见 `hardware-release-deck.log`、`hardware-release-av.log`、`hardware-release-negative*.log`、`hardware-release-profile-display.log` 及 `deck-fixture-events.log`。整屏试音通过，所选 Cocoa 窗口场景下来自另一进程的试音未观察到接收端音轨，分开记样本。Launcher 证据见 `hardware-launcher.log` 和 `hardware-launcher-sort*.log`。

## T30 标准档长稳与重复进出

最终签名包由固定入口运行标准档动态合成源，物理 USB、X08A 解码及面板实际呈现。连续 **1,800.71 秒**，31 次每分钟取样的 SurfaceFlinger 呈现时间戳逐次推进。每约 6 秒检查 Mac 进程和同一 127.0.0.1 USB TCP 会话。稳态实显 FPS 中位数 30.00（29.93–30.16），首个未积满的呈现采样窗估算 33.87 FPS，单列为冷启动样本。Android PSS 26.15 MiB（24.94–26.49），Mac RSS 47.78 MiB（46.33–59.72），Mac CPU 11.00%（9.30–13.20）。Android 回环接收平均 0.356 Mbps，为该合成源在系统回环的观测值。设备资源管理器确认一个活动视频解码资源。924 温度读数未取到，Mac 无热告警，未量化音频欠载。画面同拍 P95 沿最终验收清单取证。证据 `hardware-release-soak.log`。

复用 Phase 4 常驻 Android 注入探针，在最终签名包上执行 30 轮退出与显式重进。30 轮均重新实显。探针回执中位数 0.095 秒（0.040–0.270），Mac 媒体连接关闭 0.216 秒（0.184–0.399），视频层释放 1.481 秒（1.159–1.839），均达到 3 秒停止目标。显式重进至实显 2.171 秒（1.535–4.383），该组保持物理 USB，计时不代替实体拔插。证据 `hardware-release-timed-final.log`。前期直接运行 ADB `input keyevent` 的计时包含命令启动，保留原日志供追查，本次按与 Phase 4 可比的常驻探针判定。

## Phase 6 启动条件

同签名 0.6.0/12 候选已具备 T22、T23、T31、T32 与本阶段 T30 性能回归证据。用户验收并批准集成本地 `dev/deck` 后，Phase 6 才从实际集成提交创建独立分支和 Worktree。Phase 4 已转入[最终验收清单](pro8-cast-next-acceptance.md#最终验收清单)的实体副屏、实体拔插、真实触控、同拍和音乐共存继续按原标准取证。
