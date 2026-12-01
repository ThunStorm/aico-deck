# Aico Deck Cast · Phase 0 实测结果

2026-12-01 · X08A 924 user · Aico Deck Cast 0.3.0/3。源码基线为 `3e6612c8e613033fc386cbc2dd25a8fdd8256234`，文档提交为 `28557d0c3e840f5af99317830c4fff190c66f698`。发行回归使用从该提交构建的双端包。帧率矩阵使用同一个接收 APK 和本阶段独立 QA Mac 主机。旧 Vibe 0.2.0 的证据见[历史验收](pro8-adb-cast.md)。

## 环境与产物

| 项目 | 回读 |
|---|---|
| Pro 8 | X08A，`XiaoAiTongXue/mi_x08a/mi_x08a:9/PPR1.180610.011/924:user/dev-keys`，API 28，`armeabi-v7a,armeabi`，1280 × 800、160 dpi，MemTotal 986128 kB，WebView 72.0.3626.121 |
| Mac | Mac16,10，arm64，macOS 26.6.2 (25G83)，Xcode Command Line Tools；发行版录屏和辅助功能由用户手动授权。整屏回归捕获当前 Mac 的 1920 × 1080 会话显示器「UU远程 1」。实体显示器共存仍需验证。 |
| USB | 单台已授权 X08A；经 USB 2.0 Hub，设备 `0e8d:201c`、High-Speed 枚举。线材型号未记录。 |
| Android APK | [aico-cast-pro8.apk](../../android/cast/build/aico-cast-pro8.apk)，`local.aicodeck.pro8.cast`，25,003 B，min/targetSdk 28，无 JNI；SHA-256 `d79c160a762dff3b6ed5692f2dcb5e6e4be00923671ba46ab6b9fcf1a1d988d3` |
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
2. 用手机 120/240 FPS 模式同拍 Mac 和 Pro 8。Mac 播放本地有时间码的运动画面或[本轮声光样片](../../mac/cast/build/phase-0-fixture/av-sync-30fps.mp4)。逐帧标注同一时间码、指尖触屏与 Mac 窗口反馈，各取至少 30 组，分别算画面和触控 P50/P95。取有音轨的同拍录像，比较接收屏闪光与 Pro 8 扬声器哔声，记录 A/V 偏移符号和范围。若高速录像不保留声音，另用保留音轨的普通录像取声光偏移。确保能区分 Mac 本地和 Pro 8 输出。旧历史 129 ms 和本轮解码首帧均不参与这些端到端统计。
3. 让本地试音持续播放时点「退出」，记录声音、视频与输入在 3 秒内是否停止；重入后拔插数据线五次，分别记录 ADB 在线时刻和首帧。实体屏连接后再补扩展显示；观察 Launcher 音乐焦点及返回、天气、文件、已固定应用和原排序。保留原设置。
4. 本地 QA 单档由 `VIBE_CAST_TEST_SECONDS=125 'mac/cast/build/qa/Aico Deck Cast.app/Contents/MacOS/AicoCast' --test-pattern --test-profile=H1` 启动，H0–H3 各替换档名。运行前正常退出发行主机，确保无其他会话占用 `tcp:28761`。按[硬件手册](../reference/pro8-cast-next-hardware-test.md)采集，不关闭 USB 调试。

## 证据、回退和 Phase 1 门禁

主要本地证据在 [Phase 0 采样目录](../../android/cast/build/phase-0-evidence/)，包含环境、档位采样、音频与退出、触控延迟和 AOA 原始结果。Mac 构建的 QA 配置及帧计数在 `Stream.swift`、`main.swift`，重新构建普通 Mac 应用并验证了签名和 QA 标记隔离。没有新增依赖，未改变双端通信协议。旧 Mac 主机已正常退出，旧 Android Cast 未卸载。测试结束双端主机与接收进程均不在运行，ADB reverse 无本次残留，临时设备探针已清理。可通过启动原有 Vibe 双端回退。

**Phase 1 启动门禁未满足。** 新版 USB 核心出帧、窗口来源切换、整屏自动化手势、音频接收和正常退出已有真机证据。仍需关闭窗口触控及真实手指的回归缺口，补测光学/触控 P95、音画偏移、物理拔插及 Launcher 共存。60 FPS 失败、H4 未运行及 AOA 迁移未验证均按各自实验处理。此结论仅覆盖 Phase 0。
