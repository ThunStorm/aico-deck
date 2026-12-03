# Phase 4 实施与验收 · Aico Deck Cast 0.5.0/11

2026-12-03。目标机 X08A，固件 924 user，Android 9/API 28，32 位 ARM，1280 × 800/160 dpi，USB ADB。Mac 为 Apple M4、macOS 26.6.2 (25G83)，现场初始枚举一块 1920 × 1080 活动显示器。阶段按 [Phase 4 实施准备](../plans/pro8-cast-next-phase-4-preflight.md)、[正式编号](../plans/pro8-cast-next-requirements.md) 和 [验收矩阵](pro8-cast-next-acceptance.md) 执行。

## Phase 3 准入审计

本地 `dev/deck` 的 `183ddba` 包含 Phase 3 的 `25c82c3` 和 `cc9d5cb`，其双端源码与 `cc9d5cb` 比较无差异。已执行 `git fetch origin`，当时远端 `origin/dev/deck` 为 `3e6612c`，本阶段依用户已批准的本地集成提交启动。现有隔离 Worktree `aico-deck-cast-p4` 和分支 `codex/cast-phase-4` 起点均为 `183ddba`，执行前工作树干净。

Phase 3 0.4.2/10 的固定 Mac App 严格验签，ZIP 可执行文件与固定入口一致，X08A 回拉 APK 与原件逐字节一致。用户已批准 Phase 3，画面同拍 52 组 P95 158.07 ms，10 分钟真实窗口稳定，五轮实体 USB 首帧 0.588–1.641 秒。仍持键时撤权、独立 Mac 双屏负坐标、Launcher 共存和静态负载依接续计划取证。音画偏移量化保留在 Phase 7。以上证据归属 [Phase 3 决议](pro8-cast-next-phase-3-results.md#phase-3-验收决议与集成)。

## 实施与测试覆盖

| 需求 / 用例 | 候选路径与验收状态 |
|---|---|
| R04.03–04/09 · T16 | Pro 8 按常用、显示器、扩展屏、应用窗口分类，可按显示名、窗口名和 bundle ID 搜索。Mac 以应用 bundle ID 或显示器 UUID 记常用来源。选择仍绑定当前代次，关闭/最小化时重新解析可用整屏，窗口控制校验 PID 和实际命中。 |
| R04.05 / R06.05 · T17 | 创建过程中核对初始主显示器仍在线、虚拟屏非镜像且保持原主屏。当前环境 0.4.2、0.5.0 均观察到原主屏被 WindowServer 替换，只有虚拟屏短时在线。0.5.0 放弃扩展并恢复非虚拟镜像，USB 投屏重新实显。独立双屏、拖窗、排列和负坐标转入最终验收。 |
| R04.01/06–08 / R07.03 · T10/T18 | 文字档上限 1280 × 800、20 FPS/9 Mbps，标准/省资源保留。自动档以有界发送队列压力为依据，约 1.5 秒持续过载后调整 AVC 目标 6→3 Mbps 及编码提交节奏 30→约 20 FPS，稳定约 8 秒后恢复。静态场景跳过采集空闲帧，并逐行比较 NV12 的两平面以跳过完全相同的帧。稳定后约每 4 秒保留 IDR，积压或变化可立即恢复。控制协议离线通过，真实文字阅读、真实拥塞收益分列。 |
| R05.01–05 · T11/T19 | Android 本地开关和投屏增益，焦点变化暂停冲洗 AudioTrack，PCM 播放队列有界并丢弃过期块。Mac 出声策略要求默认输出提供可写的 CoreAudio 静音属性，退出/断开恢复本次修改。Launcher 同曲短时/长时焦点与音画观感单独记验收，音画量化保留 Phase 7。 |
| R06.01–04/06/07 · T20 | 当前前台投屏的类型化动作，Mac 以 AppKit、Quartz 及 AX 执行。窗口操作使用可见且归属匹配的目标，显示桌面和锁屏依赖系统快捷键，调度中心使用系统应用。缺权限、来源失效或能力不可用走失败回执。 |
| R06.09 · T21 | Pro 8 和 Mac 各有一次确认，Mac 确认期间暂停输送远程输入，只有 Mac 本机确认后才停止会话并打开 macOS 确认框。自动回归范围限取消及传输拒绝。 |

协议保留 VC2 v1，新增可选 `0x0040`。离线夹具覆盖旧能力、错误帧、代次和序号、只读拒绝、新画质 CONFIG、未知动作、显式 STOP、30 轮合成重进及日志脱敏。Android Java 8/SDK 34 构建与视口夹具通过，Mac 原生 Swift 构建及 warnings-as-errors 类型检查通过。QA 构建单独通过。QA 时钟修复 `8065cb7` 后隔离重建发行版，分别取已测和新构建可执行文件的副本去除签名，逐字节一致。Java lint 保留已有的沉浸式和返回 API 警告，搜索框额外使用 API 28 对应的软键盘 resize 标志。[消息格式](../design/pro8-cast-next-protocol.md#10-phase-4-可选画质与-mac-操作)

## 产物与回退

候选代码包含 `84798e4`，最终修复提交为 `863a84e`。本阶段使用原 Android 开发签名和 Mac Apple Development 同 Team。包名分别为 `local.aicodeck.pro8.cast` 和 `local.aicodeck.mac.cast`。固定位置为主工作树 `Build/Aico Deck Cast.app`，严格验签及旧指定要求校验通过，0.5.0/11 APK 同签名安装与回拉一致。

| 正式签名产物 | Phase 3 原件 | Phase 4 候选 | 增量 |
|---|---:|---:|---:|
| Android APK | 49,579 B | 53,675 B | +4,096 B，约 8.26% |
| Mac ZIP | 181,830 B | 208,394 B | +26,564 B，约 14.61% |
| Mac App 磁盘占用 | 524 KiB | 600 KiB | +76 KiB |

APK SHA-256 `e501319798831811e269be9ad6eb2e8cc005e617de7a928a33da754087d1b95c`。Mac ZIP SHA-256 `24ed5d3e2daf467ac9945a0284e38b9198f9ed9022e26b09cf6680cee5a74788`。构建入口为 `android/cast/build.sh` 和 `VIBE_MAC_SIGN_IDENTITY=… VIBE_CAST_BUILD_DIR=… mac/cast/build.sh`。在独立 Worktree 构建 Android 时引用同一开发密钥。

证据目录 `android/cast/build/phase-4-evidence/`。其中 `phase3-rollback/` 保留 Phase 3 原签名 Mac App、ZIP 和原 APK，并另备由 `183ddba` 原 Android 源码仅提升 versionCode 至 11 重建的同签名回退 APK（版本名 0.4.2，SHA-256 `242296f87c067fa6ddc877f572a958ccc670caf0c345dccb7a65e28d038e3947`）。回退时正常退出固定 Mac App，验证并原位恢复，再用同签名回退 APK 覆盖安装及回拉，保留设备数据。本轮已构建回退件，尚未实机演练覆盖回退。

## 同机标准档性能

物理 USB、同一 X08A 924、同一 Mac 固定运行位置，双端各三轮合成动态标准档。每轮 3 个取样窗口。FPS 取 SurfaceFlinger 实际呈现时间戳，Android CPU 取 `top` 同窗口，Mac RSS 和 CPU 取 `ps`。两版分别回拉并按包标识、源码和签名归属。细目见 `phase3-baseline-*-*.txt` 与 `phase4-verified-*-*.txt`。

| 指标 | Phase 3 0.4.2/10 中位数（范围） | Phase 4 0.5.0/11 中位数（范围） |
|---|---:|---:|
| 实显 FPS | 30.00（29.84–30.15） | 30.08（29.99–30.08） |
| Android 活动 PSS，MiB | 27.26（26.01–27.48） | 27.65（26.37–28.61） |
| Android CPU，% | 16.60（11.40–31.40） | 30.00（6.40–46.60） |
| Mac CPU，% | 14.20（11.90–15.10） | 13.40（5.50–14.60） |
| Mac RSS，MiB | 54.89（54.80–58.70） | 56.20（55.97–59.33） |

标准档达到 27 FPS 实显目标。Android PSS 增量 0.39 MiB。Android CPU 中位数增加 13.40 个百分点，单窗口波动较大。上表仅覆盖合成动态标准档，未用来判定文字收益、温度、硬件 RTT、物理同拍延迟或两小时长稳。

## X08A USB 联调

- T16/T10/T18 较早的 0.5.0/11 签名 QA 样本选中真实 Cocoa 窗口，按本机键盘输入 `Endurance` 搜索并完成切源。文字优先、省资源、自动与标准档实际呈现样本分别为 19.80、19.95、29.25、29.11 FPS，关闭窗口后重新实显整屏。该样本确认切档和失效回退。文字阅读收益、自动档压力降档与恢复仍待独立现场证据。
- T18 macOS 环回夹具在压力采样入口注入积压计数，保留生产 VideoToolbox、节流和 VC2 传输实现。自动档帧节奏为 30.21 → 20.08 → 29.98 FPS，并依次收到拥塞降档和恢复状态。证据见 `pressure-injected.log`，实际 USB 链路压力与阅读收益后置。
- T17 记录见 `extension-baseline-2.log`、`hardware-extension.log`。Phase 3 原主屏 ID 254，启用后只有虚拟 ID 255（800 × 500 后进入 1280 × 800），释放后整屏重新枚举为 ID 256，旧候选接收端未恢复。Phase 4 从 ID 256 开始，只有虚拟 ID 257 的状态被拒绝，随后 ID 258 恢复 1920 × 1080 整屏及接收端出帧。以上样本均在当前 Mac 环境。用户确认本轮无可接入的实体 Mac 显示器，T17 独立副屏待实体屏复验。
- T11/T02 较早的签名样本使用真实 ScreenCaptureKit 48 kHz 系统试音确认 AudioTrack 活动，开关关闭后释放、恢复后重新建立。有声进入 X08A Mico 锁屏，媒体 TCP、视频 Surface 和音轨停止上界分别 0.386、1.552、0.482 秒，保持停止，显式进入后恢复。这里的试音不涵盖 Launcher 曲目与焦点优先级。
- T31 最终签名包 30 轮注入显式返回与重新进入均出帧。Mac 媒体连接关闭中位数 0.211 秒（0.067–0.237），视频层移除中位数 1.508 秒（1.161–2.748），显式重进首帧中位数 2.207 秒（1.355–5.029）。探针未拔线。证据见 `hardware-reentry-verified.log`。
- T19 最终签名包向 X08A 投送本机试音，在 Pro 8 选择切换 Mac 本机静音。CoreAudio 默认出声设备静音状态从 0 变为 1，Pro 8 AudioTrack 保持活动。退出接收端后静音恢复至 0 且 AudioTrack 释放。证据见 `hardware-local-output.log`。Launcher 曲目焦点和接收端实际增益仍待现场。
- T18/T20 最终签名包在真实静态 Cocoa 窗口取样约 12.10 秒，SurfaceFlinger 记录 3 个新呈现。相同夹具的前一候选在同长度窗口填满了 127 条历史环形记录。X08A 注入点击后，Mac 收到点击且接收端采样点由红变蓝。最大化、最小化、恢复均收到 Mac 系统窗口通知，窗口从 720 × 482 最大化为 1920 × 971，恢复后回到 720 × 482。证据见 `hardware-static-final.log`、`static-window.log`。
- T07 最终签名包完成 30 次设备注入，按操作中心 UI 层的 SurfaceFlinger 实显时间戳取样，P50 54.209 ms、P95 73.734 ms，达到 ≤100 ms 建议目标。证据见 `hardware-panel-verified.log`。
- T20 最终签名包从 Pro 8 执行“打开访达”，确认 Finder 成为 Mac 前台应用，随后恢复先前前台。其他系统动作继续按矩阵验收。
- T21 接收端选“重新启动 Mac…”后点“返回”，未发起 Mac 二次确认，原投屏继续。Mac 取消和实际系统锁定仍待现场，关机与重启实操需用户确认。

## 真实窗口稳定性

最终签名 0.5.0/11 运行固定入口，标准档选择真实动态 Cocoa 测试窗口。每分钟记录 SurfaceFlinger 实显时间戳、Android PSS 和 Mac 进程资源，每 6 秒检查同一 Mac PID 及同一 USB TCP 会话。前 30 分钟共 31 次取样，达到 1800.67 秒，呈现时间戳逐次推进，USB TCP 会话保持一致。实显 FPS 中位数及范围为 29.19（28.27–29.48），Android PSS 为 34.44（34.03–34.58） MiB，Mac RSS 为 49.45（34.39–54.86） MiB。同一会话继续到 7,200.73 秒，121 次呈现时间戳逐次推进，6 秒级采样的 Mac PID 和 USB TCP 会话保持一致。两小时实显 FPS 中位数 29.11（28.27–29.48），Android PSS 34.46（34.03–34.87）MiB，Mac CPU 4.80%（3.20–5.50），Mac RSS 34.72（34.39–54.86）MiB。30 分钟标准档及 2 小时自动长稳均通过。测试使用动态窗口，Launcher 共存和真实操作属于后置项目。测试窗口关闭后，固定 Mac 入口和 X08A 视频层在正常镜像继续运行。证据见 `hardware-endurance-verified.log` 和 `hardware-endurance-link.log`。

## 集成与最终验收

2026-12-03 用户批准将 Phase 4 集成本地 `dev/deck`，取消 Phase 4 到 Phase 5 的启动门禁。待验项及手测步骤统一转入[最终验收清单](pro8-cast-next-acceptance.md#最终验收清单)。Phase 5 从本次实际集成提交建立独立工作树。T17 保留当前环境下的镜像恢复结果，独立副屏仍待实体屏复验。
