# Aico Deck Cast · Phase 0 实测结果

2026-12-01 · X08A 924 user · Aico Deck Cast 0.3.0/3。源码基线为 `3e6612c8e613033fc386cbc2dd25a8fdd8256234`，文档提交为 `28557d0c3e840f5af99317830c4fff190c66f698`。发行回归使用从该提交构建的双端包。帧率矩阵使用同一个接收 APK 和本阶段独立 QA Mac 主机。旧 Vibe 0.2.0 的证据见[历史验收](pro8-adb-cast.md)。

## 环境与产物

| 项目 | 回读 |
|---|---|
| Pro 8 | X08A，`XiaoAiTongXue/mi_x08a/mi_x08a:9/PPR1.180610.011/924:user/dev-keys`，API 28，`armeabi-v7a,armeabi`，1280 × 800、160 dpi，MemTotal 986128 kB，WebView 72.0.3626.121 |
| Mac | Mac16,10，arm64，macOS 26.6.2 (25G83)，Xcode Command Line Tools；发行版录屏和辅助功能由用户手动授权。整屏回归捕获当前 Mac 的 1920 × 1080 会话显示器「UU远程 1」。实体显示器共存仍需验证。 |
| USB | 单台已授权 X08A；经 USB 2.0 Hub，设备 `0e8d:201c`、High-Speed 枚举。线材型号未记录。 |
| Android APK | [0.3.0 安装回拉 APK](../../android/cast/build/phase-evidence-archive/phase-0/installed.apk)，`local.aicodeck.pro8.cast`，25,003 B，min/targetSdk 28，无 JNI；SHA-256 `d79c160a762dff3b6ed5692f2dcb5e6e4be00923671ba46ab6b9fcf1a1d988d3` |
| Android 安装与签名 | 同一现有开发证书 SHA-256 `9d419eaa0b5ef1b151a9b18318c1a902e10314c9c193cd24ddfc2a0e503a2af0`。新版并行安装成功，回拉与产物逐字节一致。旧 `local.vibeconsole.pro8.cast` versionCode 2 仍在装。 |
| Mac 发行 ZIP | [aico-cast-mac.zip](../../mac/cast/build/aico-cast-mac.zip)，`local.aicodeck.mac.cast`，0.3.0/3，arm64，min macOS 14，ad hoc 签名通过严格校验，ZIP 完整校验通过。136,448 B，App 磁盘占用 416 KiB（`du -sk`）；SHA-256 `b85578aede785242a927a8cd6805cd3cf021a76a3bf877861ee96c0d8194e29d` |
| Mac QA ZIP | [aico-cast-mac.zip](../../mac/cast/build/qa/aico-cast-mac.zip)，148,453 B，SHA-256 `10d27aa70e59f92083a09f5caf5a2e66331711136244f897b8f6e8eb1a9b4a21`；与正式 ZIP 分目录构建。 |

复现使用 JDK 17、Android SDK 34 / Build Tools 34.0.0、Xcode CLT。独立工作树的默认 Cast 签名路径引用原工作树已有开发密钥，沿用原证书。

```sh
android/cast/build.sh
mac/cast/build.sh
VIBE_CAST_QA=1 VIBE_CAST_BUILD_DIR="$PWD/mac/cast/build/qa" mac/cast/build.sh
```

## 新版现场回归

下表为用户手测前的现场证据。后来补报的结果见[用户手测复核](#2026-12-01--用户手测复核)。

| 用例 | 结果 | 观察 |
|---|---|---|
| T00 双端与 USB 整屏 | 真机通过 | 新 Mac 主机启动后，USB ADB 自动拉起 `.UsbStart`，建立 `tcp:28761` 映射并持续出帧。 |
| T00 指定窗口、关窗与返回整屏 | 真机通过（出帧与状态） | 从设备「来源」选本地测试窗口，日志记录配置后首帧 302 ms；关闭窗口后设备提示「窗口已关闭或不可采集，请选择来源」，重选整屏后重新持续出帧。首帧时间从接收端解码器启动算起。 |
| T00 整屏触控与黑边 | 真机输入注入通过 | Mac Cocoa 测试窗口记录单击、双击（`clickCount=2`）、长按右键、拖拽、双指滚动。触碰整屏上黑边时事件总数保持 16。真实手指待现场。 |
| T00 窗口触控 | 当前环境未通过 | 选定的 QA 窗口正常出帧；注入点击、双击、长按及拖动，目标窗口未收到 Cocoa 回调。Mac 会话显示器的顶层窗口检查亦观察到中心点命中其他图层，与当前窗口防误派逻辑相符。具体原因须在无遮挡、实体屏场景复测。 |
| T00 音频 | 真机通过（设备播放链路） | Mac 播放本地 48 kHz 试音；Android 音频焦点归新版接收端，48 kHz 双声道 AudioTrack 报告 `state:started`。扬声器听感、音画偏移、焦点恢复和 Launcher 音乐共存待现场验证。 |
| T00 / T02 退出 | 正常退出真机通过；扩展场景待测 | 试音持续时设备 AudioTrack 活跃，Mac 有一个媒体 TCP 对端。点「退出」约 1 秒后的首轮回读中，对端、活跃 AudioTrack、Cast SurfaceView 均为 0，前台回到 Mico；另一次退出的三次采样未重拉起。正常停 Mac 主机后移除自有 reverse。锁屏、后台和长期抑制仍待正式验收。 |
| T03 物理拔插 | 未测 | QA 主机逐轮正常终止、移除自身映射，并在下一轮自动连接。物理拔插 5 轮及 ADB 在线到首帧尚无证据。 |
| T17 独立扩展屏 | 未测 | 当时使用 Mac 会话显示器；需接实体屏再验证非镜像、主屏保持、拖窗及断开恢复。 |
| T31 / T32 边界及 Launcher | 部分 | QA 参数仅在 `CAST_QA` 下；协议、权限、发行画质和接收端代码沿用。旧主机正常退出，旧 APK 与用户数据保留。设备仍装有旧 Launcher（versionCode 10），新版 Launcher 尚未安装。音乐、天气、文件及快捷位行为待同机回归。 |

## 硬件与 AOA

- **刷新上限。** `dumpsys display` 的内屏只有 1280 × 800 @ 47.12 Hz 一个公开模式。`SurfaceFlinger --latency` 第一行 21,222,411 ns，折算 47.12 Hz。由当前固件公开模式及系统合成节拍可知，54 FPS 的呈现初筛门槛高于内屏刷新上限。面板光学刷新由现场相机复核。
- **AVC 能力。** 通过临时 `MediaCodecList` 读取 `OMX.MTK.VIDEO.DECODER.AVC`，系统声明支持 H0–H3 的尺寸与速率组合。QA 串流使用该硬解。能力列表中的 `getAchievableFrameRatesFor` 范围来自固件声明，数据见本地 `avc-capabilities.txt`。924 的 `dumpsys media.codec` 无可用服务，不能用它取得运行队列数据；`dumpsys thermalservice` 及可读 thermal sysfs 均未取得温度值。
- **AOA 阳性。** 系统有 `android.hardware.usb.accessory`。使用现有 IOKit 对这台 X08A 的 EP0 发起只读 `GET_PROTOCOL`（vendor IN 51），回包 2 字节、协议版本 **2**，探测后 USB ADB 仍在线。附件身份设置、切换、授权、退出和免 ADB 音画输入留到 Phase 7。测试工具位于本地忽略目录。[AOSP AOA 协议](https://source.android.com/docs/core/interaction/accessories/aoa)

## 画质与资源基线

合成源沿用彩条和移动标记，QA 在画面上部加入 16 位序号（白色定位块后从高位到低位）及 10 秒统计。负载小于高细节实录，H.264 有效载荷反映该画面；设置码率是编码器目标，USB 速率和链路饱和点由独立实测决定。源按各档输出尺寸重绘，条带每生成帧前进 11 像素，因此各档每秒运动速度随帧率变化。使用数据判断帧处理上限，并记录每档实际有效码率。

采样采用 Mac QA 生成/编码回调/交付发送队列，Android 提交 Surface 日志，另取 SurfaceFlinger 指定 SurfaceView 的非空去重呈现时间戳。SurfaceFlinger 是合成器证据；光学呈现另测。Android 接收进程 PSS 以 `dumpsys meminfo` 采样，CPU 取 `top` 第二个 1 秒样本。Mac 主机的 CPU 与 RSS 来自同阶段 `ps` 快照。画面光学延迟、手指到可见反馈及音画偏移需另测。

### 20/30 FPS 同机采样

每档三轮，第一轮 125 秒，后两轮各 75 秒，均使用相同的 QA 合成图案、USB 连接和接收 APK。表内格式为中位数（最小–最大）。帧率保留稳定窗口。PSS、CPU、RSS 和 SurfaceFlinger 各 9 个样本。三轮均有持续出帧，复测轮未见断流。首轮设备日志部分滚动，余下两轮留有连续输出与首帧记录。

| 指标 | H0 · 960 × 600 @20，目标 3 Mbps | H1 · 1280 × 800 @30，目标 6 Mbps |
|---|---:|---:|
| Mac 生成 / 完成编码 / 交付发送队列 FPS | 20.00 / 20.00 / 20.00 | 30.00 / 30.00 / 30.00（各 29.99–30.02） |
| AVC 有效载荷 Mbps | 0.20（0.19–0.20） | 0.38（0.37–0.39） |
| Android 解码提交 FPS | 20.00（19.99–20.09） | 29.99（29.98–30.09） |
| SurfaceFlinger 呈现 FPS | 20.00（19.95–20.07） | 30.00（30.00–30.15） |
| Android 接收进程 PSS MiB | 27.27（26.47–27.61） | 28.56（28.46–29.37） |
| Android 接收进程 CPU % | 6.60（6.40–10.00） | 6.60（3.30–13.30） |
| Mac QA 主机 CPU % | 7.40（6.20–8.10） | 13.00（10.60–15.80） |
| Mac QA 主机 RSS MiB | 54.95（49.98–66.17） | 54.97（49.69–58.80） |
| Android 解码启动到首提交 ms，各两次 | 116（112–120） | 118（116–120） |

发行整屏实景另有一次取样，Surface 提交为 288–293 帧 / 约 10 秒，Android PSS 27,484 KiB，Mac 主机 RSS 51,216 KiB、`ps` CPU 4.4%。系统的进程 CPU 快照和合成负载数据各自记录。当前表覆盖接收进程与 Mac 主机。设备的媒体服务占用及 USB TCP RTT 尚无可用同窗基线。测试后的空闲回读未找到 Cast 接收进程。 退出后 `StorageStatsManager` 一次回读为代码 118,784 B、数据 184,320 B（含缓存 163,840 B）。30 分钟、2 小时和 30 轮实景测试待后续阶段执行。

### 延迟和音频证据

- **整屏输入软件路径。** 预启动 Android 注入进程，Mac 用同一单调时钟量测从发出测试指令到收到 Cocoa mouse-down 回执。30 组中位数 **17.2 ms**、P95 **29.7 ms**、范围 10.1–30.7 ms。该路径包含 ADB 注入触发和回执读取，未采集真实手指与可见反馈。逐次重启 `adb shell input` 的首次试法有进程启动干扰和一次未捕获，原样保留但不参与汇总。
- **视频延迟。** 表中只记录 Android 从启动解码器到首个 Surface 提交。没有画面同拍数据，150 ms 的画面 P95 门槛和物理拔插后 5 秒首帧门槛仍待证实。
- **音频。** Android 48 kHz 双声道 AudioTrack 缓冲 4,104 帧，测试音触发播放和焦点获取，退出后播放消失。音画偏移、实体扬声器听感及其他应用的焦点恢复待测。

### 60 FPS 判定

| 档位 | H.264 目标 | 结果及呈现证据 |
|---|---:|---|
| H2 · 960 × 600 @60 | 8 Mbps | 失败。约 1 分钟内记录 20 次断流，主动结束试跑；两个 SurfaceFlinger 样本为 17.96–18.01 FPS，包含重连影响。 |
| H3 · 1280 × 800 @60 | 12 Mbps | 失败。22 秒内记录 8 次断流。设备明确记录 `java.io.IOException: 解码队列积压`。三个 SurfaceFlinger 样本为 17.95–26.46 FPS，包含重连影响。 |
| H4 · 1280 × 800 @60 | 16 Mbps | 未测。H3 未达到稳定性门槛。 |

H2/H3 均实际选择 MTK 硬解并出首帧，单个会话持续时间不足以产出完整的 10 秒编解码统计。60 FPS **不建议在 X08A 924 上进入正式开发**：当前显示模式上限 47.12 Hz，低于 54 FPS 初筛阈值，双档也无法稳定串流。此结论针对本机固件、当前链路和已测档位。20/30 FPS 可继续作为当前版本基线。

## 现场补测

1. 启动独立工作树的发行版 Mac 应用，使用已授权的 USB 线和 Android 新版接收包。关闭旧 Mac 主机。Pro 8 验证真实手指单击、双击、长按右键、拖动、双指滚动，分别走整屏和测试窗口，轻触整屏上下黑边检查 Mac 无点击。窗口移至遮挡后再测当前窗口命中。
2. 用手机 120/240 FPS 模式同拍 Mac 和 Pro 8。Mac 播放本地有时间码的运动画面或[本轮声光样片](../../android/cast/build/phase-evidence-archive/phase-0-mac-fixture/phase-0-fixture/av-sync-30fps.mp4)。逐帧标注同一时间码、指尖触屏与 Mac 窗口反馈，各取至少 30 组，分别算画面和触控 P50/P95。取有音轨的同拍录像，比较接收屏闪光与 Pro 8 扬声器哔声，记录 A/V 偏移符号和范围。若高速录像不保留声音，另用保留音轨的普通录像取声光偏移。确保能区分 Mac 本地和 Pro 8 输出。旧历史 129 ms 和本轮解码首帧均不参与这些端到端统计。
3. 让本地试音持续播放时点「退出」，记录声音、视频与输入在 3 秒内是否停止；重入后拔插数据线五次，分别记录 ADB 在线时刻和首帧。实体屏连接后再补扩展显示；观察 Launcher 音乐焦点及返回、天气、文件、已固定应用和原排序。保留原设置。
4. 本地 QA 单档由 `VIBE_CAST_TEST_SECONDS=125 'mac/cast/build/qa/Aico Deck Cast.app/Contents/MacOS/AicoCast' --test-pattern --test-profile=H1` 启动，H0–H3 各替换档名。运行前正常退出发行主机，确保无其他会话占用 `tcp:28761`。按[硬件手册](../reference/pro8-cast-next-hardware-test.md)采集，不关闭 USB 调试。

## 证据、回退和 Phase 1 门禁

主要本地证据在 [Phase 0 采样目录](../../android/cast/build/phase-evidence-archive/phase-0/)，包含环境、档位采样、音频与退出、触控延迟和 AOA 原始结果。Mac 构建的 QA 配置及帧计数在 `Stream.swift`、`main.swift`，重新构建普通 Mac 应用并验证了签名和 QA 标记隔离。没有新增依赖，未改变双端通信协议。旧 Mac 主机已正常退出，旧 Android Cast 未卸载。测试结束双端主机与接收进程均不在运行，ADB reverse 无本次残留，临时设备探针已清理。可通过启动原有 Vibe 双端回退。

## 2026-12-01 · 用户手测复核

用户在 Pro 8 与带实体显示器的 Mac 上补测。以下为用户回报，保留前述自动化数据和测试条件。

| 用例 | 本次回报与验收状态 |
|---|---|
| T00 窗口画面与视口 | 可以选择并打开 Mac 窗口投屏，Pro 8 仍按原比例适配，不能填满屏幕。0.3.0 的 `CastActivity.fitVideo()` 采用等比适应。填充裁切由 R01.05 / T08 覆盖，补测同时验证触控坐标。 |
| T00 窗口触控 | **失败，已在实体显示器场景复现。** 指定窗口完全无法触控，遮挡分支未能验证，关窗切回未报告。本轮整屏触控通过。Mac 端窗口输入经过 `MouseControl.hits()` 的顶层窗口匹配，真实拦截原因仍待取证。 |
| T00 整屏真实手指 | **用户手测通过。** 单击、双击、右键、拖动、双指滚动、黑边检查通过。 |
| T03 USB 物理拔插 | **用户报告五轮通过。** 逐轮秒数未提供，ADB 在线至首帧 ≤5 秒未取得可核验的数值。物理拔插与 USB 保持连接时手动重进分别验收。 |
| T30 画面与触控延迟 | **用户报告测试通过。** 帧率、帧差或 P95 未提供。画面 150 ms、触控 200 ms 门槛保留，由原始测量核验。 |
| T19 音画与无线麦 | 用户报告声音同步，偏移数值未提供。使用无线麦克风时 Pro 8 扬声器能听见麦克风回声。当前接收端无麦克风采集权限，Mac 主机采集系统音频。需区分 Mac 软件监听进入系统音频与现场扬声器串音，本次未定位来源。 |
| T19/T32 Launcher 音乐 | 短时 Mac 出声会使正在播放的 Launcher 音乐暂停，Mac 停声后能自动续播。**Mac 连续出声约 30 秒后停止，Launcher 原音乐不自动续播**，用户确认 30 秒指 Mac 连续出声的时长。定位时用同一首曲目分别做短时和 30 秒来流对照，记录 Mac 停声后 Cast 是否归还焦点、Launcher 是否有播放页回收日志及进度是否推进。源码中 Cast 在无 PCM 约 2 秒后释放已获焦点，Launcher 离开页面约 20 秒后检查空闲回收。该时序有待真机日志验证。天气、文件、快捷位和排序未报告。 |
| T00 / T02 / T03 保持 USB 时手动重进 | **失败。** 从 Pro 8 打开投屏应用、或退出回桌面后重新打开，无法自行恢复投屏；需在 Mac 停止再开始自动连接。源码中公开入口拿不到新会话凭据，Mac USB 轮询记得已拉起的设备，映射仍在时跳过再次发起受保护的启动。后续需验证显式重进建立会话，同时保留主动退出后的拉起抑制。 |

用户新增音频输出偏好为**可单独选择 Mac 或 Pro 8 出声**，记录到 R05.01/R05.03 相关验收场景，Mac 本地输出控制依平台能力验证。无线麦回声和长时焦点恢复随 R05.04/R05.05 定位。上述反馈未触发实现或安装变更。

**Phase 1 启动门禁仍未满足。** 当前明确的核心失败为指定窗口触控、USB 连着时主动重进。整屏真手势和五轮拔插已有用户通过回报，画面／触控延迟及音画仍缺量化记录，Launcher 共存只完成部分。60 FPS 和 AOA 延续原实验判定。

## 2026-12-01 · 0.3.1 阻塞修复与复测

仍在 Phase 0 独立 Worktree。0.3.1 的包身份及开发签名沿用 0.3.0，两个构建号均升至 4。X08A 924 仅覆盖升级 Cast 新包，回拉与实际构建逐字节一致。旧 Vibe Cast 和 Launcher 未卸载或替换。

| 产物 | 大小 / SHA-256 |
|---|---|
| [0.3.1 安装回拉 APK](../../android/cast/build/phase-evidence-archive/phase-0/blockers/installed-0.3.1-final.apk) | 25,003 B · `6b5e0e1ceb0d58d153d141201966c17a837c3c9a310a3298509d13fca562f726` |
| [0.3.1 Mac ZIP](../../mac/cast/build/repair/aico-cast-mac.zip) | 140,703 B · `a547e8815a400f365d090f1301d245677f13dc048152b97967e3d7e6d7ef494e` |

构建使用 `android/cast/build.sh` 与 `VIBE_CAST_BUILD_DIR="$PWD/mac/cast/build/repair" mac/cast/build.sh`。双端编译、APK 同签名升级和 Mac 签名、ZIP 检查通过。

- **退出后手动重进。** 前台接收端可在现有回环映射上发 VC2 类型 12，负载固定为 32 字节小写十六进制请求 ID。Mac 对请求限频、校验映射归属，并经既有 USB ADB 向仅在前台注册且要求发送方拥有 `DUMP` 的接收器下发新凭据。接收端仅接收本次请求对应回执，再走原 VC2 HELLO。主动退出会停止接收、注销监听，回执不会打开页面。接收端请求发出后保持连接，直到主机读完关闭。X08A 合成源连跑 4 次，退出后均保持停止，手动重进均重新取得画面，USB 映射始终不变，逐轮核验用时约 3.3–3.7 秒（包含 UI 自动化采样）。另将退出后的接收进程结束，再打开，实际桌面重新出帧。该次冷起的 Mac 仍为仅观看，留存约 29.2 FPS 的接收日志。
- **指定窗口触控。** 本机 Core Graphics 在屏幕中心返回一个名为 Dock、层级 20、与显示器同尺寸的系统窗口。0.3.1 核对目标窗口 ID、普通窗口层叠与进程归属。对 Dock 的显示器大小显示层仅在显示器工作区域内排除，对其他上层覆盖使用 macOS 辅助功能命中结果。上一候选的设备回读显示「仅观看」，不能用其注入结果判定触控。对最终候选的同一命中函数，用本机两个真实 Cocoa 窗口验证：目标无遮挡命中、普通窗口覆盖拦截、移开覆盖恢复、目标关闭拦截。Pro 8 到指定窗口的 Cocoa 事件回执仍需在最终 Mac 候选的辅助功能和录屏授权生效后复测。
- **Launcher 音乐长打断已定位，用户同意接受现有行为。** 在已播放的 Launcher 曲目上用 0.3.0 播放 36 秒 Mac 试音。22:17:43 看到 Launcher `LOSS_TRANSIENT`、Cast 持有临时焦点，22:17:59.498 在试音仍进行时出现 `Releasing idle music view`，22:18:19 停声后的焦点采样显示 Cast 已释放焦点，旧 Launcher 播放器未恢复。该情况按现有离开音乐页后的空闲回收记录，移出本轮修复及 Phase 1 阻塞条件。未改变 Launcher 的资源回收或音频策略。
- 继续按已定阶段处理窗口填充、双端出声开关及无线麦监听回声。此候选保持原视口模式、媒体配置与音频焦点策略。

本轮主要真机日志位于 [Phase 0 阻塞复测采样](../../android/cast/build/phase-evidence-archive/phase-0/blockers/)。

**授权前门禁。** 正常与冷启动重进通过自动化观察；长打断后的音乐页回收由用户接受。指定窗口的 Mac 层命中已验证，最终 0.3.1 的 Pro 8 到 Mac 窗口完整输入链路待 Mac 系统授权，Phase 1 暂未启动。

## 2026-12-01 · 0.3.1 授权后真机复测

对修复提交 `4575bb2` 的同一套 0.3.1/4 双端产物复测。Mac 重开应用后设备回读「Mac 画面，可触控」。验证环境仍是 X08A 924 user 与 USB ADB。使用 Pro 8 上的输入注入和两扇真实 Cocoa 测试窗口，通过接收端页面及 Mac 目标窗口的事件回执判定。

| 检查 | 真机结果 |
|---|---|
| T00 指定窗口输入 | 单击、双击（Cocoa `clickCount=2`）、长按右键、拖拽与双指滚动均在选定窗口收到回执。普通窗口覆盖测试点时，两扇窗口都未收到点击。移开覆盖后恢复触控。关闭目标后设备提示窗口不可用，重选整屏恢复。 |
| T00 / T02 / T03 保持 USB 时主动重进 | 4 轮常规退出重进及 1 轮冷进程重进通过。退出后在观察窗口内均未自动拉起，重开均回到可触控画面，USB reverse 映射保持一致。逐轮核验耗时 4.28、3.35、3.36、3.45、3.36 秒，含 UI 自动化回读。物理拔插证据仍取此前五轮用户手测。 |
| T00 / T02 活跃音频时退出 | 试音时设备回读 1 个活跃 Cast 播放器。点击退出后首轮采样均为 0 个活跃播放器、0 个 Cast 视频层、0 个 Mac 媒体连接。手动重新打开后整屏会话恢复。 |

追加证据位于本地 `phase-0-evidence/blockers/`，文件为 `window-authorized.txt`、`window-gesture-authorized.txt`、`reentry-authorized.txt` 与 `authorized-audio-release.txt`。临时输入探针已从设备移除。APK 与 Mac ZIP 的哈希及签名复核仍与上节一致。

**Phase 0 核心门禁通过，可启动 Phase 1。** 指定窗口输入、保持 USB 时的主动重进及正常退出均已在修复候选复测通过。长时音频打断属于用户接受的 Launcher 空闲回收行为。画面和触控延迟及音画偏移的原始现场数值仍未归档，独立扩展屏、长稳及无线麦等沿用既定阶段安排。本轮收尾停在 Phase 0。

## 2026-12-01 · 0.3.2 窗口铺满、关窗回退及尺寸同步

本轮在同一 Mac 和 X08A 924 user 真机上完成，USB ADB，标准 30 FPS 档。Mac 应用在授权后重开并回读「可触控」。接收端保留包名 `local.aicodeck.pro8.cast`、min/targetSdk 28、原证书，0.3.2/versionCode 5 覆盖升级并逐字节回拉一致。Mac 包名 `local.aicodeck.mac.cast`、0.3.2/5、arm64、最低 macOS 14，签名与 ZIP 完整性校验通过。

| 产物 | 大小 / SHA-256 |
|---|---|
| [0.3.2 APK](../../android/cast/build/aico-cast-pro8.apk) | 25,003 B · `6f6eebfca50bcc874b35fae45e4e89d8af9d8eef924dbc9a3ecafdfc4ec3ee0b` |
| [0.3.2 Mac ZIP](../../mac/cast/build/window-fix/aico-cast-mac.zip) | 145,238 B · `74a6a1d52d7f53cb6eb5f8b06002d754ec8bc6758b948d1cb7d385b855642734` |

复现构建使用 `android/cast/build.sh` 与 `VIBE_CAST_BUILD_DIR="$PWD/mac/cast/build/window-fix" mac/cast/build.sh`。

| 验收 | 实测结果 |
|---|---|
| R01.05 / T08 窗口填充 | 「无线麦」实际窗口约 1278×929 逻辑点。在 Pro 8 上点按切换，填充显示区为 `[0,0][1280,800]`，等比适应显示区为 `[90,0][1190,800]`。另用 360×620 测试窗采样面板截图左右边缘，验证填充有像素、适应为黑边，适应黑边点按未派给 Mac。填充保持比例并居中裁切，窗口工具栏可随时切回适应。 |
| R04.04 / T16 关窗自动回整屏 | 关闭指定 Cocoa 窗口、保留其应用进程。Pro 8 自动恢复 1280×720 整屏画面，前台 Activity 和 USB 映射保持一致，无须重新选来源。关窗到脚本确认 UI 为 2.78 秒（含自动化回读）。实现优先回最近仍在连接的镜像显示器，其次当前主显示器和可用显示器；本轮在现有单显示器会话验证。 |
| R01.04 / T08 窗口尺寸变化后的触控 | 同一个 Cocoa 窗口从 360×620 改到 780×400，再改到 320×700。硬解日志确认三次编码尺寸分别为 464×800、1280×656、364×800。三组共 9 个真机注入触点，对照 Cocoa 回执与填充逆变换，任一轴最大误差约 1 个 Mac 逻辑点。目标窗测试时置于前台。 |
| T00 / T02 手动重进 | 额外做一次 Pro 8 退出后手动打开，USB 映射保持，恢复可触控整屏。 |

轮询确认新窗口尺寸稳定后，Mac 重新配置采集和 AVC 流。窗口尺寸与当前画面不一致时，Mac 释放正在拖拽的输入并屏蔽触控。VC2 的 AVC CONFIG 标志第 1 位标记窗口，窗口触控附随当前首个视频帧的 64 位时间戳，主机据此丢弃上一窗口几何的输入。整屏继续使用 9 字节触控负载。窗口填充和触控需要 0.3.2 双端搭配；旧 Android 端能解码新 Mac 的窗口视频，旧格式窗口触控会被新版 Mac 丢弃。没有新增依赖。

证据位于本地 [窗口专项采样目录](../../android/cast/build/phase-evidence-archive/phase-0/window-fix/)，包含 `geometry-result.txt`、`receiver-geometry.txt`、`wireless-result.txt`、`close-window-only-result.txt` 和 `reentry-smoke.txt`。30 分钟及 2 小时稳定性、多显示器回退和现场光学延迟沿用先前计划。本轮为窗口专项修复，停在 Phase 0。
