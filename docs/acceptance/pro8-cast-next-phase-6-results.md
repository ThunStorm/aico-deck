# Phase 6 实施与验收 · Aico Deck Cast 0.7.0/13

2026-12-03。功能提交为 `4591512`，最终签名候选为 `b0a4074`，增加 shell 自然退出后的 PTY 回收。测试设备为 USB 直连 X08A 924 user、Android 9/API 28、armeabi-v7a、1280 × 800/160 dpi、MemTotal 986128 kB。Mac 为 Apple M4、arm64、macOS 26.6.2 (25G83)。[正式需求](../plans/pro8-cast-next-requirements.md) · [实施计划](../plans/pro8-cast-next-implementation.md#9-phase-6--高级生产力) · [验收矩阵](pro8-cast-next-acceptance.md)

## Phase 5 审计、集成和准入

取得远端 `origin/dev/deck` 为 `3e6612c`。独立审计确认 Phase 5 最终签名候选使用 `7a78ed4` 的产品代码，后续产品代码无差异。固定 Mac 应用严格验签，ZIP 与可执行文件一致。固定 APK 与 X08A 已装 0.6.0/12 的哈希一致。原始证据包含 1,800.71 秒连续实显、30 轮退出重进、九个性能窗口和 Launcher 排序恢复。T22/T23/T31/T32 的已测证据保留，由用户现场体验的项目列入 Phase 7。

用户取消 Phase 6 启动门禁。干净的本地 `dev/deck` 从 `237b434` 快进至 `e149c9c`，核对与 Phase 5 分支树一致。追加人工验收决议后的 `78f650a` 与 `e149c9c` 双端代码一致。由 `78f650a` 建立 `codex/cast-phase-6` 和独立 Worktree `aico-deck-cast-p6`。[Phase 5 交付](pro8-cast-next-phase-5-results.md) · [Phase 7 人工验收](pro8-cast-next-acceptance.md#phase-5-转入-phase-7-的人工验收)

## 需求和用例

| 需求 / 用例 | 本次交付和验证 |
|---|---|
| R08.05 · T24 | Mac 菜单显式授权共享真实 LocalAiMux 本机 `/api/health`。X08A 验证未授权提示、在线来源、活动请求数、更新时间和撤销授权。现有接口只提供活动请求计数，任务名称、逐任务状态和待确认字段缺少可用来源，完整 T24 待验。独立进程阻断到 8317 的连接时，正式状态解析返回离线码。现有 LocalAiMux 服务保持运行。 |
| R08.06 · T24 | Agent 仅在可见纯控制页订阅，5 秒最多查询一次，关闭和切换会取消请求。X08A 面板无视频层或 AVC 解码，返回控制台后可继续启动访达。正式包另通过整屏有声投屏、音频开关、返回控制台时释放画面和音轨。 |
| R08.07 · T25 | Mac 菜单保存位置和尺寸，按 bundle ID 及 AX 窗口角色唯一匹配。窗口、应用或显示器改变时给出跳过数量和原因。每次最多保存八个窗口，匹配不唯一时跳过，布局记录只保留在 Mac。本机 Cocoa 夹具用隔离偏好保存布局，移动后恢复原位（≤2 逻辑点），关闭窗口后报告跳过并保持关闭。 |
| R08.08 · T26 | 终端从 Pro 8 显式进入，每次打开须在 Mac 本地确认。真实 X08A 上验证发起确认后退出、取消待授权状态，再恢复 USB 控制。生产传输环回验证普通用户 Bash PTY、双向 I/O、尺寸 91×33、显式关闭、shell 自然退出与会话断开后回收后台子进程。接收端仅保留 24 Ki 个 UTF-16 单元的滚动历史，离开清除。支持基础行操作，Mac 端以 `TERM=dumb` 运行。另用隔离 QA 主机接实际 USB 和正式 X08A APK，通过真实终端 UI 执行 `stty size`，收到当前行列数，退出和 QA 连接断开时 PTY 均销毁，诊断中无正文。QA 替代了 Mac 授权回执，正式 App 点「允许本次」仍由用户现场确认。 |
| 全局 · T31 | 沿用 USB ADB reverse 与一次性凭据，生产力能力只协商到纯控制连接。新帧按长度、方向、epoch、generation 校验，普通动作拒绝越界和终端期间派发。授权时按仅观看约束终端。诊断按事件与计数记录。第三方依赖增量为零。 |

### Codex 状态接口核对

Codex App Server 的 `thread/read` / `thread/list` 返回运行状态，加载中的任务可报告 `waitingOnApproval`。本机 CLI `0.171.0-alpha.13.2` 实测其公开 `app-server proxy` 默认控制 socket 不存在。当前桌面 App Server 使用 stdio，Cast 暂无可经授权独立连接的现有实时端点。另起 App Server 会使用独立的运行状态。当前送到 X08A 的数据源仍为 LocalAiMux。[Codex App Server 官方文档](https://developers.openai.com/codex/app-server)

## 产物与代码质量

| 正式签名产物 | Phase 5 · 0.6.0/12 | Phase 6 · 0.7.0/13 | 增量 |
|---|---:|---:|---:|
| Android Cast APK | 65,963 B | 70,059 B | +4,096 B |
| Mac ZIP | 228,101 B | 260,848 B | +32,747 B |
| Mac App 磁盘占用 | 656 KiB | 780 KiB | +124 KiB |

- Android `local.aicodeck.pro8.cast` APK SHA-256 `e72e0b3a266a947191520a10f778395049e59f250e8da3f94574119989ba485a`。同签名覆盖升级，回拉与固定入口逐字节一致。
- Mac `local.aicodeck.mac.cast` ZIP SHA-256 `f5aa3d2d0aec00ce17f4ffea7e33f4a06f76edbd18365cdbd6038c11b92d9ac8`。Apple Development，Team `GF3CW7827F`。新版满足旧指定签名要求，固定入口严格验签。实际整屏、音频和辅助功能已复核。
- 构建入口为 `android/cast/build.sh` 和 `VIBE_MAC_SIGN_IDENTITY=… VIBE_CAST_BUILD_DIR=… mac/cast/build.sh`。Android 复用已有开发签名，Mac 签名从钥匙串引用。C 桥接 `-Wall -Wextra -Werror`、Swift warnings-as-errors、Java 8/SDK 34 编译通过。Java lint 仍有原有的 12 条兼容 API 与序列化告警。视口、终端 UTF-8/控制字符/历史上限检查、生产传输环回均通过。
- 正式产物在主 Worktree `Build/`。本阶段证据在 `android/cast/build/phase-6-evidence/`。回退目录 `phase5-rollback/` 含原始 0.6.0/12 双端和只提升 versionCode 为 13 的同签名 APK，后者 SHA-256 为 `09e87d4f031bceaee4ae31d122e276ab1e11eb3438cdc6d4020c1073b6e86794`。覆盖回退可沿用应用数据，Mac 在固定入口验签后原位恢复。回退包已构建，尚未执行安装。

## 同机性能与回归

使用 Phase 5 同一测法、动态合成标准档、实机 USB。三轮，每轮三个窗口。FPS 来自 SurfaceFlinger 呈现时间戳，Android PSS/CPU 来自 `dumpsys meminfo`/`top`，Mac CPU/RSS 来自 `ps`。

| 指标 | Phase 5 中位数（范围） | Phase 6 中位数（范围） |
|---|---:|---:|
| 实显 FPS | 30.00（29.78–30.08） | 30.00（29.84–30.15） |
| Android PSS，MiB | 26.16（24.79–26.34） | 26.57（24.98–27.08） |
| Android CPU，% | 16.60（6.40–26.40） | 13.30（6.40–31.20） |
| Mac CPU，% | 11.80（4.20–13.30） | 12.50（10.60–13.30） |
| Mac RSS，MiB | 51.80（50.92–60.02） | 56.39（56.33–60.23） |

标准档通过 ≥27 FPS，Android PSS 中位增加 0.41 MiB。纯控制前台的补充三样本中，Agent 授权可见的 Android PSS 中位 25.57 MiB，Mac CPU 0.10%，RSS 57.84 MiB。关闭面板后的纯控制为 25.96 MiB、0.10%、57.84 MiB。统计来自短窗取样。正式包在实际 Mac 显示器的 48 kHz 试音中，声音关闭释放 AudioTrack，开启后恢复。继续试音并返回控制台，视频层与接收音轨均释放，访达启动正常。证据为 `phase6-final-*-*.txt`、`productivity-device-final.log`、`release-av-final.log`、`session-verified-final.log`、`agent-health.log`、`workspace.log` 和 `pty-device.log`。

标准档 30 轮退出及显式重进均重新实显。与 Phase 5 同一常驻注入探针，注入回执中位 0.098 秒（0.035–0.272），Mac 连接关闭中位 0.197 秒（0.042–0.387），视频层释放中位 1.536 秒（1.122–2.140）。显式重进至实显中位 1.742 秒（1.314–4.152）。该组保持 USB 物理连接。证据 `timed-reentry-final.log`。

最终签名包连续实显 **1,800.68 秒**，31 次每分钟采样的呈现时间戳逐次推进，Mac 进程和同一 USB TCP 会话持续在线。稳态实显 30.08 FPS（29.69–30.15），首个冷启动窗口单计为 34.61 FPS。Android PSS 27.05 MiB（25.61–27.46），Mac CPU 11.80%（6.50–15.00），Mac RSS 34.92 MiB（32.28–56.42），Android 回环接收 0.357 Mbps。此轮为动态合成源，现场同拍及音画偏移继续按最终验收清单取证。证据 `standard-soak-final.log`。

## Phase 7 启动条件

从验收并集成的 Phase 6 提交建立独立工作树。T24 仍需接入经授权且提供任务名称、状态和待确认的真实接口，或由用户明确接受当前只共享聚合状态的交付范围。T26 最后现场确认用正式配套包，在 Pro 8 进入 USB 终端并请求授权，在 Mac 选择「允许本次」，执行 `id -u` 和 `stty size`，改变可见行数后复查，再退出或拔线，确认 PTY 关闭。此前各阶段人工余项仍按 Phase 7 最终验收清单执行。
