# Aico Deck Cast · Phase 1 实施与验收

依据[执行指南](../plans/pro8-cast-next-agent-guide.md)、[分阶段实施计划](../plans/pro8-cast-next-implementation.md#4-phase-1--会话治理及可观测性)和[验收矩阵](pro8-cast-next-acceptance.md)。

## 2026-12-02 · Phase 1 候选 0.3.3/6

用户批准后，本地 `dev/deck` 从 `28557d0` 快进至 `414c06d`。核验规范提交 `28557d0` 和最新双端源码提交 `02162f9` 均已集成，再从 `414c06d` 创建 `codex/cast-phase-1` 与 `aico-deck-cast-p1`。本次双端候选源码与协议提交为 `3effdef`。Phase 0 的源码、历史实测和用户已有未提交审计文档均保留，远端引用为 `3e6612c`。

- **R01.08、R07.01/04/08。** Android 前台退出、退后台、灭屏和 Surface 销毁释放本地状态并尝试发送 STOP；Mac 停止该会话的媒体和输入。一次性凭据在 USB DUMP 授权路径签发和消费，历史会话凭据失效；同一 USB attach 的映射修复不会重复拉起。前台异常恢复有界，界面可主动重连。保留 USB 回环及 reverse 所有权检查。
- **R02.09 会话部分。** 新版协商使用会话 epoch、来源 generation 和控制序号。切源前释放按下状态，丢弃旧来源或重复控制，选源列表与当前代绑定；仅观看由主机端禁止输入。退后台与锁屏分支回收触控状态，权限撤销检测及底层断开也走释放路径。
- **R07.02/05。** Mac 本地聚合采集、编码及发送完成数；Pro 8 每约 10 秒汇报收到、解码与提交 Surface 的计数。面板实际呈现另取 SurfaceFlinger 记录。Mac 菜单导出最多 256 条本地事件，仅包含时间、固定事件名和数字。诊断未增加会话外的采样 UI。

[协议候选契约](../design/pro8-cast-next-protocol.md#7-phase-1-双端候选契约)记录命令、字段、最大长度、兼容及异常行为，现场验收未完成前状态为候选。

### 产物与代码质量

从本工作树运行 `android/cast/build.sh`、`VIBE_CAST_QA=0 mac/cast/build.sh`，Android 沿用原开发签名。Android 为 `local.aicodeck.pro8.cast`、min/targetSDK 28，Mac 为 `local.aicodeck.mac.cast`、arm64、macOS 14+。双端均为 0.3.3/6。APK 验签、严格代码签名检查、ZIP 完整性、`git diff --check` 通过。Android 只有既有 API 弃用提示。真机仅升级 Cast 包，回拉 APK 与候选逐字节一致。

| 产物 | 0.3.2 | 0.3.3 候选 | 增量 | 候选 SHA-256 |
|---|---:|---:|---:|---|
| [Android APK](../../android/cast/build/aico-cast-pro8.apk) | 25,003 B | 29,099 B | +4,096 B | `1dd69af4b1d01d7aaadf25853451525f998da5b91d7825d650eb44d4f44d472b` |
| [Mac ZIP](../../mac/cast/build/aico-cast-mac.zip) | 145,238 B | 162,446 B | +17,208 B | `9a63820675ff230a57a50f9e8cf2b0d45c82c5fd77daeb748b7ddbbd909ef128` |
| Mac App 磁盘占用 | 436 KiB | 480 KiB | +44 KiB | — |

`python3 mac/cast/tests/session.py` 使用实际 Mac 传输和编码实现、合成 ADB 及测试客户端，验证旧版本、能力缺失、失效凭据、错长、握手和认证后截断、两台设备、其他 reverse 所有权、错误 epoch、旧来源和重复序号、安全停止与诊断导出。30 轮合成重进，每次使用不同 epoch，HELLO 至实际编码首帧为 0.019–0.155 秒，STOP 至 Mac socket 关闭为 0–0.001 秒。回绕后保有 256 条最近事件，导出样本未含任一测试凭据。该结果覆盖 Mac 协议路径与合成输入，实体 USB、Android 资源及人手交互另验。

### 同机三轮性能对照

X08A 924 user / API 28、Mac16,10 arm64 / macOS 26.6.2，同一 USB 链路、两端发行包及 1280×800 @30 FPS 合成源。每版三轮，每轮首帧后等待 10 秒并采 3 次。下列为 9 个样本的中位数（范围）。Android CPU 采用 `top` 的第 2 个 1 秒样本，PSS 来自 `dumpsys meminfo`，Mac CPU/RSS 来自 `ps`，呈现 FPS 来自指定 SurfaceFlinger 层。两个版本均确认 `OMX.MTK.VIDEO.DECODER.AVC`，候选首轮前段断开一次并自动恢复，其后采样持续出帧。发行包资源对照与 0.3.0 的 QA 历史基线各自保留。

| 指标 | 0.3.2 | 0.3.3 | 中位数差 |
|---|---:|---:|---:|
| SurfaceFlinger 呈现 FPS | 30.00（29.83–30.15） | 30.00（30.00–30.08） | 0.00 |
| Android 活动 PSS MiB | 32.93（32.64–33.25） | 27.90（26.59–27.97） | −5.03 |
| Android CPU % | 10.00（6.40–10.00） | 6.40（3.20–9.60） | −3.60 个百分点 |
| Mac CPU % | 15.00（12.40–15.60） | 13.00（9.00–15.40） | −2.00 个百分点 |
| Mac RSS MiB | 54.86（50.00–58.75） | 52.62（47.75–55.06） | −2.24 |

此表代表本轮合成源采样，升级前后的接收进程状态不同，资源差不能归因到单一改动。光学端到端延迟和音画偏移不由 SurfaceFlinger 取样推算。复算脚本、原始采样及升级回拉件位于本地 [Phase 1 证据目录](../../android/cast/build/phase-1-evidence/)。

### 已完成的真机退出重进

30 轮在同一物理 USB 连接、合成源和生产构建上完成。每轮退出后均确认 Mac 已断开、Android 投屏 Activity 离开前台及视频层消失；原 reverse 保持，观察期间未自动重拉，随后显式重进恢复首帧。退出综合自动化回读中位数 2.889 秒（2.487–3.211 秒），有 11 轮的回读完成时间超过 3 秒。该时间包含 `input` 与多次 ADB 状态读取，待按双端单独采样复核 3 秒目标。重进首帧中位数为 1.191 秒（1.054–1.941 秒）。7 次重进后 PSS/RSS 采样中，Android 中位数 25.059 MiB（22.605–26.004），Mac 中位数 40.109 MiB（27.047–55.547），未观察到持续增长。另有 HOME 返回后双端状态复核 1.801 秒，灭屏后的复核 0.121 秒，测试后唤醒设备。原始文件为 `reentry-result.txt` 和双端采集日志。

### 用例状态及 Phase 2 启动条件

| 用例 | 当前判定 |
|---|---|
| T00 核心回归 | 0.3.3 USB 自动启动、硬解整屏等比合成画面与手动重进真机通过。真实屏幕与窗口、遮挡、五种手势、系统音频需待 Mac 手动授权后复验。 |
| T02 · R01.08/R07.08 | 合成源下 30 轮退出抑制、HOME、灭屏释放真机通过。退出 3 秒目标仍需从注入、Mac 断开、Pro 8 界面／媒体释放分别取时；独立锁屏、切应用、单独销毁 Surface 与有声释放待测。 |
| T03 · R07.01/04 | 保持 USB 时显式重进和首轮异常自动恢复均有真机证据。物理拔插五轮及从 ADB 在线开始的逐轮首帧时间待验。 |
| T04 · R02.09 | 离线验证旧会话、旧来源、重复序号均未改变状态。真机需验证正在拖拽时切源、断线、权限撤销、仅观看；后续虚拟键盘修饰键随 Phase 3 验证。 |
| T05 · R07.02/05 | 合成夹具通过汇总粒度、日志回绕、导出和脱敏检测。Pro 8 硬解提交和实际呈现已有独立采样。可视菜单导出和无会话渲染待现场复查。 |
| T06 · R07.01/08 | Mac 实际传输的离线用例已覆盖版本能力、空/错凭据、错长及截断、重放/过期控制、多设备与其他 reverse。DUMP 保留；无权限应用启动和队列饱和的双端实机复验待测。 |
| T30 / T31 | 三轮同机合成源/包体对照及 30 次真实 USB 退出重入已记录。真实内容端到端延迟、音画偏移仍缺原始量化样本，30 分钟与 2 小时长稳沿阶段计划下一轮补齐。静态核对仅本地回环与 USB reverse、无新增 Android 权限、JNI 或 Mac 动态库依赖。 |

Phase 2 以 Phase 1 已集成、双端协议冻结、T00 及 T02–T06/T30/T31 通过为启动条件。当前仍有现场回归与时间门禁缺口，状态为候选。

### 现场授权与回退

0.3.3 已部署到原固定 Mac 路径。macOS TCC 记录旧录屏授权的签名要求与 0.3.3 不匹配，真实桌面链路等待手动重新授予屏幕与系统音频录制及辅助功能。恢复后从真实整屏到窗口、退出和焦点重新验证，再做物理拔插五轮。正式验收前保留独立的 Phase 1 分支，Phase 2 需等待门禁结论与后续集成。

如需恢复 0.3.2，可先正常停止候选 Mac 应用，核对自有 reverse 已移除，再用本地 [回退目录](../../android/cast/build/phase-1-evidence/rollback/) 中的原 Mac 应用恢复固定路径，并使用同证书的 `aico-cast-pro8-0.3.2-code6.apk` 同版本号覆盖安装。回退 APK 从 `414c06d` 构建，仅调整 versionCode 以允许在 924 user 上覆盖，保留 Android 应用数据。恢复后确认双端均为 0.3.2，并复核系统授权。

### 2026-12-02 · 授权后真实整屏与有声退出复验

固定路径里的 0.3.3 已恢复录屏与系统音频，X08A 前台持续出帧。用户随后启用辅助功能并重开，Pro 8 内容描述回读为「Mac 画面，可触控」。本轮仍使用 `3effdef` 双端产物。

真实 Mac 整屏播放本地试音，Android `AudioTrack` 回读为 `started`。首组五轮每次启动一条 ADB 输入命令，最慢视频层回读 4.505 秒、音频回读 3.959 秒。改用预启动的输入探针并并行回读三项，第二组五轮均在 3 秒内观察到释放。计时从本机发出注入命令至各项首次确认，包含注入和回读开销。每轮检查同一 USB 会话未自动拉回，显式重进后恢复。以下为常驻探针组中位数（范围）。

| T02 分项 | 时间（秒） |
|---|---:|
| 触碰注入确认 | 0.059（0.020–0.230） |
| Mac 已无媒体 TCP 对端 | 0.177（0.084–0.397） |
| Android 已无活跃 Cast AudioTrack | 0.480（0.166–0.879） |
| Android Cast 视频层消失 | 1.185（1.060–1.428） |

本组 T00 真实整屏与系统音频链路通过，T02 有声退出的释放时限通过。独立锁屏、切应用与单独销毁 Surface 仍需对应实测。证据在 [Phase 1 本地目录](../../android/cast/build/phase-1-evidence/) 的 `audio-exit-timing-result.txt` 与 `audio-exit-persistent-result.txt`，临时设备注入探针已移除。

### 2026-12-02 · 实体 USB 和窗口真机复验

- **T03 通过。** 用户对 X08A 的 USB 数据线实际拔插五轮，电源保持。Mac 检测每轮 ADB 先离线再在线，并读取新的 Android 硬解首帧日志。ADB 在线至首帧观察上界依次为 1.010、1.556、0.673、1.303、1.023 秒，中位数 1.023 秒。五轮全部满足 5 秒目标。该方法以首次观察到两端事件为准，含 ADB 轮询延迟。
- **T00 指定窗口链路通过。** 从 Pro 8 的「来源」选真实 Cocoa 测试窗口，单击、双击、右键、拖拽和双指滚动均取得 Cocoa 回执。用另一普通窗口遮挡时两窗都无误派，移开后恢复触控。关闭目标窗口回到可触控整屏。测法为 X08A 输入注入，前序用户的真实手指结果保留其版本归属。
- **T04 仅观看及断线释放通过。** 初始未取得 Mac 辅助功能授权时，Pro 8 显示「仅观看」，选定窗口后注入点击，Cocoa 未收到事件。用户启用授权后同窗口能操作。另在 Pro 8 按住并开始拖拽，在未发送抬手前正常终止 Mac 主机，Cocoa 收到释放的 mouse-up，原 reverse 已清理，固定路径重开恢复画面。
- **T04 动态撤销复验。** 用户在 Mac 应用仍运行时关闭辅助功能。第一段轮询未覆盖实际开关时刻；随后系统日志确认对 `local.aicodeck.mac.cast` 的权限改为拒绝，固定路径进程收到拒绝结果。实机回查 Mac 仅余回环监听、原 USB reverse 保留，Pro 8 显示「连接已停止，可手动重连」。此项验证动态撤销后停止并保留设备连接，未计为拖拽期间撤销的输入释放实测。
- **T04 拖拽中切源通过。** Cocoa 收到鼠标按下和拖动后，使用 Pro 8 键盘焦点打开来源菜单，Cocoa 在 Android 探针发抬手前收到 mouse-up，随后同一 USB 会话选中整屏并恢复可触控画面。探针进程在后置取消动作确认前停止，Cocoa 抬手与新画面的证据均已先行取得，临时文件已清理。
- **T00 黑边与 T02 切应用通过。** 真实整屏上边黑区点击无 Cocoa 回执，中心点击取得 down/up。由投屏切到系统设置，Mac 媒体对端在 0.162 秒内消失、Android Cast 视频层在 1.388 秒内消失，等待后仍停，显式回投屏恢复。切应用与有声退出的证据分开记录。
- **T05 实际菜单导出通过。** 用户从 Mac 菜单导出本地 JSON，核对 24 条事件、5,117 字节。含 10 条 Mac 采集、编码、发送完成样本与 10 条 Pro 8 收到、解码、提交 Surface 的样本，字段严格限定为时间、事件类型和数字。未检出凭据格式。实机导出保存在用户下载目录，仓库仅保留验证摘要。
- **T06 双端传输压力及 Android 异常帧。** Mac 候选源码接入独立模拟 ADB 和不消费媒体的回环对端，密集换源触发发送上限，诊断回读一次 `send_queue_full` 和一次 `disconnected`。Android 用同一台 X08A 和候选 APK，经独立回环测试主机拒绝旧版空 OK、超长帧和截断 RESET，在真实 AVC 配置后的 200 帧非节流启动突发中关闭连接。该组为协议压力测试，临时 reverse 按归属移除，正式 Mac 应用恢复固定路径。无 DUMP 进程的阴性 Activity 启动仍待对应环境。
- **T31 实机复核。** 运行中的正式候选仅监听 `127.0.0.1`，活跃设备通过 USB reverse 建立会话。回读 APK 与 Mac 固定路径的可执行文件仍对应报告中的候选产物。

原始回执包括 `physical-usb-result.txt`、`window-current-result.txt`、`drag-release-result.txt`、`drag-switch-final.txt`、`mirror-black-edge-result.txt`、`switch-app-result.txt`、`live-diagnostics-check.txt`、`transport-queue-result.txt` 和 `android-transport-result.txt`，位于 [Phase 1 本地目录](../../android/cast/build/phase-1-evidence/)。设备上的临时拖拽探针已移除。

当前以 0.3.3 候选继续验收。仍待独立锁屏与单独销毁 Surface、拖拽期间动态撤销权限、无 DUMP 进程的阴性 Activity 启动，以及现场同拍延迟和音画偏移的量化证据。Phase 2 启动依赖这些门禁收尾、双端协议冻结、Phase 1 审核与集成。真实授权已恢复，Cast 继续使用原固定路径。

### 2026-12-02 · Build 安装交付与同签名更新验证

当前本机固定运行位置迁移至主工作树 `aico-deck/Build/Aico Deck Cast.app`。新 Mac 包用 `3effdef` 对应源码按原构建入口重建，使用经验证的本机 Apple Development 签名，保留 Bundle ID `local.aicodeck.mac.cast` 和 Team `GF3CW7827F`；Android 继续使用本报告的同一已验 APK。Mac 正式 ZIP 为 163,068 B · SHA-256 `1d07ecbf3811a9f0b3e81783e2d68f3dae70aba36281956c1703bea092038dac`，较原 ad hoc 同版 ZIP 增加 622 B。两版真实硬件回归的版本和产物签名在相应段落保留。

首次迁移签名后用户手动授予两项系统权限。随后同路径按 0.3.3/6 → 0.3.3/6.1 → 0.3.3/6 覆盖重开。6.1 为本地验证副本，只改变构建号后重新用同一身份签名，两个 CDHash 不同，指定签名要求双向匹配。三次均在 X08A 上验证真实画面和系统试音 `AudioTrack`，并由 Cocoa 测试窗收到点击 down/up。覆盖与恢复过程无需重新授权。最后 `Build` 运行原版 0.3.3/6，并留配套 Mac ZIP 与 APK。六份冗余安装副本已移入废纸篓，阶段证据和回退包保留。测试结果见本地 `build-signed-update-result.txt`；该验证完成本机安装迁移，Phase 2 产品门禁仍以上段余项和集成为准。

### 2026-12-02 · 用户手测回报

- **T02 部分通过。** 用户用 0.3.3/6 播放视频后进行熄屏、锁屏，报告约 3 秒后视频暂停。亮屏后无需主动重开，投屏自动恢复。停止现象已有用户证据，开屏自动恢复与当前会话保持停止的验收要求有差异。独立锁屏与熄屏各自的双端媒体、音频和输入释放还需分开取证。
- **T30 用户手测通过。** 画面延迟、触控延迟和音画同步由用户报告通过，尚未收到原片、逐帧样本或量化数值。
- **多显示器鼠标现象。** 用户报告从 Pro 8 手动控制时，Mac 其他显示端的鼠标有概率消失。待记录复现时投屏来源、显示器布局和鼠标是否可通过本机移动恢复。当前未定位原因。

### 2026-12-02 · T04 拖拽中撤销辅助功能

`Build` 里的 0.3.3/6 对 X08A 924 串流真实 Cocoa 测试窗。通过 Pro 8 临时探针按下并拖动，Cocoa 收到 `DOWN` 和 `DRAG`，探针保持按下。用户在 Mac 系统设置将该应用的辅助功能关闭。系统于 02:23:28.469 记录授权为拒绝，固定路径进程随后收到拒绝结果；02:23:29.065 回读媒体 TCP 消失，约 0.60 秒，Mac 进程仍在且 USB reverse 保留。撤权后的观察窗内，Cocoa 未收到 `UP`；Android 探针直到记录完成才发送取消并成功清理。本项 **停止投屏通过，拖拽释放失败**。全局按键取样同时包含操作系统设置时的本机鼠标动作，无法据此判定 Mac 系统残留按下。证据在本地 `t04-held-revoke-result.txt`、`t04-held-revoke-cocoa.txt` 和 `t04-held-revoke-tcc-summary.txt`。

停止后设备回读「连接已停止，可手动重连」。用户重新开启辅助功能后，从同一 `Build` 路径重开原 0.3.3/6，真实画面、系统试音和 Cocoa 单击 down/up 均恢复，见 `t04-held-revoke-restoration.txt`。本次仅更新验收。Phase 2 仍需等待 T02 不自动恢复和 T04 撤权释放缺陷处理、Surface 与无 DUMP 启动验证、T30 量化后再冻结协议与集成。

### 2026-12-02 · 0.3.4/7 会话收尾候选

- **T02 实现。** Android 将暂停、熄屏和 Surface 销毁统一视为前台会话终点，清除凭据与重试，恢复 Activity 或重建 Surface 后保持等待；点重连、明确打开桌面入口或收到受保护的新 USB 启动时才能重新建立会话。异常断线的前台有限重连继续沿用，VC2 帧格式未变化。
- **T04 实现。** Mac 用独立 Quartz 事件源生成投屏输入，取消其对物理输入的默认短时抑制。在授权仍有效时发出匹配抬手；撤权后立即结束会话、清理本地拖拽与事件源，并记是否带着拖拽撤权。当前 Mac 只回读到一个在线显示器，用户报告的其他显示端指针消失尚未复现。[Quartz 事件源](https://developer.apple.com/documentation/coregraphics/cgeventsourcestateid?changes=_4_5&language=objc)
- **T02 独立 Surface 与 T06 已补测。** X08A 924/0.3.4 使用独立签名验收探针，在 Activity 仍前台时隐藏 SurfaceView，68 ms 内回读 `surface=null`、`session=null`。Surface 恢复后观察 4 秒保持停止，按重连后收到首帧。探针以普通应用 UID 运行，在自查无 `DUMP` 权限后启动 `.UsbStart`，系统抛出 `SecurityException`。两项结束后移除探针包，生产 APK 的权限及入口保持原样。证据为 `0.3.4-surface-result.txt`、`0.3.4-surface-timeline.txt`、`0.3.4-dump-result.txt`。
- **构建及协议回归。** 0.3.4 使用原 Android 证书、原 Apple Development 身份，严格验签与原 Mac 签名要求匹配，沿用 `Build` 原位更新。正式 APK 29,099 B，SHA-256 `943c7515ddefb01bc496a8880f4d08fb3ee8f3926a0a7cadf735df54f0d75226`，与设备回拉一致。Mac ZIP 163,479 B（较签名 0.3.3 +411 B），SHA-256 `024da16e990482edab44e730414f67fa9370f109e61c4f7458b5f4f5c36ba498`。Mac 合成传输 30 轮首帧 0.021–0.124 秒，STOP 至 socket 关闭 0–0.001 秒，版本、凭据、长度、映射、代次、诊断回归通过。`0.3.3-signed` 回退副本含原签名 Mac App 和可同版本号覆盖的 0.3.3 APK（code 7）。
- **T04 复验仍有缺口。** 0.3.4 测试窗收到 Cocoa `DOWN`、`DRAG`，当时 Quartz 的组合会话和 HID 左键均为按下。系统于 08:15:13.180 记录撤权，至 08:15:13.569 观察到媒体断开，约 0.39 秒，USB 映射仍在。断开时两项 Quartz 左键回读均为松开，期间用户操作过本机鼠标开关，单次取样无法孤立各来源。测试窗始终未收到 Cocoa `UP`，目标窗口释放场景仍未通过。设备注入探针在后置确认前停止，临时文件已清理。证据为 `0.3.4-t04-held-revoke-result.txt`、`0.3.4-t04-held-revoke-cocoa.txt`、`0.3.4-t04-tcc-summary.txt`。
- **T02 熄屏亮屏与普通页面返回通过。** X08A 注入 `KEYCODE_SLEEP` 后回读屏幕确已 OFF，三轮 Mac 媒体对端关闭耗时 1.447、1.588、1.481 秒。`KEYCODE_WAKEUP` 后回读屏幕 ON，连续约 4.5 秒保持断开，由明确重连动作恢复。另从投屏切到系统设置再按返回，使旧投屏 Activity 恢复前台，仍保持停止，点「重连」才出帧。独立锁屏入口仍待同机区分。原始记录为 `0.3.4-lifecycle-result.txt`。
- **授权恢复及核心回归。** 用户重新开启辅助功能后，从 `Build` 重开相同 0.3.4/7，实机验证真实画面、系统音频及 Cocoa 单击回执恢复。选指定窗口复验单击、双击、右键、拖拽和双指滚动，遮挡无误派，移开恢复，关窗回整屏。`Build` 继续运行该候选，证据为 `0.3.4-restored-av-and-touch.txt` 与 `0.3.4-window-result.txt`。

## 2026-12-02 · Phase 0 最新交付与 Phase 1 启动门禁

**Phase 0 核心阻塞修复已验收，集成待批准。** Phase 0 分支头为 `414c06df746f949876c97c76c3dc4e9369cd6f09`。双端最新源码为 `02162f955b1fcf7f25f8d814be626b77ef597887`，其后两笔只更新交接和工程规则。`git fetch origin` 成功，本地 `dev/deck` 为 `28557d0`，`origin/dev/deck` 为 `3e6612c`。本地集成引用是 Phase 0 的祖先，历史可快进，但两处引用均未包含最新双端源码。根工作树原有两份未提交审计文档，Phase 0 工作树干净。Phase 1 分支及路径空闲，创建依赖获批后实际集成的提交。

### 前序验收证据及剩余缺口

| 用例 | 核验结果 |
|---|---|
| T00 核心链路 | 0.3.1/4（`4575bb2`）在 X08A 924 的授权后真机复测中，五种窗口手势到达 Cocoa，覆盖时无误派、移开恢复。常规重进 4 轮、进程冷起重进 1 轮，主动退出观察期间未自动拉起。活跃音频时退出，首轮采样媒体连接、音频播放器和视频层均为 0。 |
| T00 0.3.2 专项回归 | `02162f9` 的真机原始记录显示三种窗口尺寸共 9 个注入触点，最大偏差 1 个 Cocoa 逻辑点；关窗后同 USB 会话回到整屏，自动化回读为 2.78 秒；保持 USB 时手动重进 1 轮通过。0.3.1 的完整窗口手势、遮挡及音频退出证据保留原版本归属，0.3.2 只有专项复验。 |
| T01 及 T30 基线 | 复算 0.3.0 H0/H1 三轮，呈现中位数 20.00/30.00 FPS，Android PSS 27.27/28.56 MiB，Mac RSS 54.95/54.97 MiB。60 FPS H2/H3 失败，H4 未测；AOA 仅协议版本 2 探测。以上不计作 0.3.2 或 Phase 1 的性能。 |
| 现场量化及 Launcher | 五轮物理拔插、整屏真手势为前序用户回报。拔插首帧逐轮计时、同拍画面与触控 P95、音画偏移仍缺；天气、文件、快捷位和排序未回报完整证据。长时打断后的音乐页回收已定位并由用户接受。 |

依据 [Phase 0 实测结果](../../../aico-deck-cast-p0/docs/acceptance/pro8-cast-next-phase-0-results.md) 及其本地 `blockers/`、`window-fix/` 采样。只读回查确认 X08A 924 user（API 28）前台在用 0.3.2/5，设备 APK 与 0.3.2 真机原件逐字节哈希一致；Mac 仍从 Phase 0 产物路径运行，现有 reverse 保留。本机无有效 macOS 代码签名身份，实测 ad hoc 更新不能承诺继承授权。后续真机候选需实查录屏、系统音频及辅助功能，使用工程约定中的固定路径和签名策略。

### 代码质量、构建和包体对照

`git diff --check`、Git 对象连通性检查与构建脚本语法检查通过。从 `git archive 414c06d` 隔离重建 `android/cast/build.sh` 和 `VIBE_CAST_QA=0 mac/cast/build.sh`，原 Android 证书校验、Mac ad hoc 严格校验和 ZIP 完整性检查通过。Android 只有既有 API 弃用提示。重建 APK 的 `classes.dex` 与在装原件一致，重建 Mac 可执行文件与 0.3.2 验收件逐字节相同。Android `local.aicodeck.pro8.cast` 0.3.2/5、min/target 28，Mac `local.aicodeck.mac.cast` 0.3.2/5、arm64。

Phase 0 的 T31 静态复核通过。两端继续使用 `127.0.0.1` 与 USB ADB reverse，Android 权限清单和 Mac 包身份无变化，正式可执行文件未检出 QA 档参数，APK 无 JNI 库。差异未增加依赖、Launcher 变更或其他传输入口。Phase 1 的运行时 T31 仍待当阶段候选验证。

| 正式构建 | APK | Mac ZIP | Mac App 磁盘占用 |
|---|---:|---:|---:|
| 0.3.0 真机原件 | 25,003 B | 136,448 B | 416 KiB |
| 0.3.1 真机原件 | 25,003 B | 140,703 B | 416 KiB |
| 0.3.2 真机原件与本次重建 | 25,003 B | 145,238 B | 436 KiB |
| 0.3.2 相对 0.3.0 | 0 B | +8,790 B | +20 KiB |

| SHA-256 | 0.3.2 真机原件 | `414c06d` 隔离重建 |
|---|---|---|
| APK | `6f6eebfca50bcc874b35fae45e4e89d8af9d8eef924dbc9a3ecafdfc4ec3ee0b` | `87d8ab4fa81e48cf84aaa6ca0ff98e2f5012e833fc5ed3ba32b06399e8187805` |
| Mac ZIP | `74a6a1d52d7f53cb6eb5f8b06002d754ec8bc6758b948d1cb7d385b855642734` | `d10b5f1d9415ae56c2ff1bbe6e0b29566ad728e7787b4beeb0af95b9074b69b7` |

### Phase 1 最小实施顺序与验收准备

0.3.2 仍使用 VC2 封包。下方历史帧表需加三处变化：类型 12 `REOPEN` 为 32 字节小写十六进制请求 ID，仅在认证前接收；Mac 校验映射并限频后，以 USB ADB 向 Android 前台注册的 `DUMP` 保护接收器回授，回授需匹配本次请求。`CONFIG` 的控制字节现为 flags，bit 0 表示可触控，bit 1 表示窗口。`TOUCH` 在整屏为 9 字节，窗口为 17 字节，追加首个视频帧的 `i64 BE pts_us`；Mac 只接受与当前窗口画面一致的输入，老 Android 可观看新 Mac 的窗口视频，窗口触控需双端配套。

| 需求 | 实施范围及核验 |
|---|---|
| R01.08、R07.01/04/08 · T02/T03/T06 | 保留 DUMP 启动与显式重进、USB 选择和 reverse 所有权；在两端协商后区分主动停止和异常断开，限定重试及会话凭据生命周期。测返回、切应用、锁屏、熄屏、Surface 销毁、五轮实体拔插、前台故障重连、显式重进及退出抑制，记录 3 秒释放和 5 秒首帧目标。 |
| R02.09 会话部分 · T04/T06 | 在双端协议合同中确定会话 epoch、来源代次、序列及消息边界；沿用现有触控，验证切源、断线、权限撤销和仅观看时双方释放按下状态，拒绝过期事件。键盘与修饰键的完整回归随 Phase 3。 |
| R07.02/05 · T05 | 双端低频聚合采集、编码、发送、解码和呈现，区分 Surface 提交与实际呈现；有界本地导出，检查无凭据和输入内容、无会话无重绘。 |
| T00/T30/T31 | 以本轮核验的 0.3.2 为性能及体积对照，使用同机同场景三轮及 30 轮退出重入。复验整屏、窗口、输入与音视频，覆盖旧版本、错误帧长、截断、拥塞、过期消息、多设备与映射冲突；记录限制和恢复路径。 |

本轮为准入审计，Phase 1 全链路回归、同机性能增量及 30 轮实测待候选。待获批集成并核对规范、双端代码及证据后，从实际集成提交创建 Phase 1 Worktree。Phase 2 要求 Phase 1 完成并集成、双端协议有冻结实测证据、核心回归及 T02–T06/T30/T31 通过，30 轮退出重入无持续资源增长。现有会话未改变，无测试状态需要恢复。

## 2026-12-01 · 历史准入审计

### 当时最新复核 · Phase 0 仍未放行

- **集成检查。** Phase 0 最新提交为 `34c72f5d4085c322e958da84d9099a6f47e752fb`，工作树干净。`a6b89f6` 提交了 QA 基线代码，后续 `37d11a4`、`34c72f5` 只追加手测和音频复现记录，双端源码树一致。两者均只在 `codex/cast-phase-0`，本地 `dev/deck` 仍为 `28557d0`。本次 `git fetch origin` 遇到 TLS 超时，独立以 `git ls-remote` 查得 GitHub 的 `refs/heads/dev/deck` 确为 `3e6612c`，与本地远端跟踪引用一致。Git 连通性和候选差异空白检查通过。Phase 1 分支、工作树未创建。
- **只读真机回读。** 单台 USB X08A 为 924 user / API 28，前台为 Cast 0.3.0/3，已有一条 reverse 映射。在装 APK 的 SHA-256 仍为 `d79c160a762dff3b6ed5692f2dcb5e6e4be00923671ba46ab6b9fcf1a1d988d3`，与 Phase 0 原件一致。本轮只读包和会话状态，保留现有前台和映射。

| 用例 | 最新证据与判定 |
|---|---|
| T00 核心投屏 | USB 免码启动、整屏出帧、窗口画面／关窗回选、设备音频及常规退出有前序证据。用户确认真实手指五种整屏手势和黑边检查通过。**指定窗口触控在 Mac 实体屏手测失败**，先验证无遮挡命中，再验证遮挡时无误派；顶层窗口命中检查是现有拦截点，实际拒绝原因待取证。 |
| T00 / T02 / T03 重进 | **保持 USB 的主动退出后手动重进失败**，需在 Mac 停止后重新开始。静态路径显示，公开入口缺少启动凭据，Mac 在已有映射且已拉起该设备时跳过 `.UsbStart`。复验要同时覆盖无用户操作时不自动拉起、用户明确重进能恢复，以及五次物理拔插。物理拔插已有五轮用户通过回报，ADB 在线至首帧 ≤5 秒仍缺逐轮计时。 |
| T01 实验 | X08A 内屏公开模式为 47.12 Hz；H2/H3 均失败，H4 未测，60 FPS 维持 QA 实验结论。AOA 仅确认协议版本 2。 |
| T30 性能 | 已复算前序 H0/H1 同机三轮。用户回报画面及触控延迟通过，目前缺 ≥30 组同拍原始样本和可核验 P95（分别 ≤150 ms、≤200 ms）。Phase 1 无候选可做三轮增量或 30 轮退出重入。 |
| T19 / T32 音画与 Launcher | 用户回报声音同步，声光偏移缺量化记录；短时焦点让出后可续播，Mac 持续出声约 30 秒后停止则 Launcher 音乐未续播。天气、文件、快捷位和排序未报告。保留原共存缺口及 Phase 4 的音频相关用例。 |

行为证据取自 [Phase 0 用户手测复核](../../../aico-deck-cast-p0/docs/acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--用户手测复核)。本次完成源码、产物和记录交叉核对，未重复执行有操作的真机用例。

### 双端重建与包体复核

从 `git archive` 分别取 `28557d0` 与 `34c72f5`，运行 `android/cast/build.sh`、`VIBE_CAST_QA=0 mac/cast/build.sh`。沿用原 Android 开发证书，Android 0.3.0/3、min/target 28，Mac 0.3.0/3、ad hoc 签名；签名与 ZIP 完整性验证通过。Android 仅保留既有弃用提示。两次 APK 的 `classes.dex` 与在装原件一致；两次 Mac 正式可执行文件分别匹配 Phase 0 正式回归和正式复验件，未检出新增 QA 档标记。

| 正式构建 | APK | Mac ZIP | Mac App（磁盘占用） |
|---|---:|---:|---:|
| `28557d0` | 25,003 B | 136,448 B | 416 KiB |
| `34c72f5` | 25,003 B（+0 B） | 136,425 B（−23 B） | 416 KiB（+0 KiB） |

| 本次重建 SHA-256 | `28557d0` | `34c72f5` |
|---|---|---|
| APK | `5cf142b775d394f3592a38f168ac59cc8b355d9e0e942e44fc1a93e0626a341e` | `ae416bdc3d3b50ece49a76b8584d5aed18b6a9bcfd98722b803779ca8f2abc14` |
| Mac ZIP | `e2ed0a393f55da204c02c8611311831cf7e2eb68bbc0d8f5d1d7fb472c7ddc07` | `d7154e87bcd58f9c4e8766903a44246c282293adab8771964eff14b340a38206` |

### 下一次启动条件

1. 先关闭 Phase 0 核心回归缺陷，复测指定窗口操作与遮挡保护，以及 USB 不拔线时的退出抑制和手动重进。补录前序验收规定的拔插首帧、同拍延迟、音画偏移和 Launcher 共存证据，并以实际候选产物更新 Phase 0 结论。
2. Phase 0 通过门禁并获准集成后，核对集成提交同时包含正式规范与验收通过的 Phase 0 代码，再从该提交创建 `codex/cast-phase-1` 和 `../aico-deck-cast-p1`。Phase 1 本轮只完成准入审计，未改双端代码、未冻结协议，亦无现场状态需要恢复。
3. Phase 2 的前置是已验收并集成的 Phase 1、已验证的双端协议冻结版本、核心投屏与 T02–T06 通过、T30/T31 通过及 30 轮退出重入无持续资源增长。Phase 1 按 R01.08、R02.09 会话部分及 R07.01/02/04/05/08 执行。

## 首次准入审计 · 集成与前序门禁

- `git fetch origin` 后，`origin/dev/deck` 为 `3e6612c`，本地 `dev/deck` 为规范提交 `28557d0`，Phase 0 候选 `a6b89f60506f8751f0569f6a51cd21e51195040b` 直接继承 `28557d0`，仅由 `codex/cast-phase-0` 持有。两工作树在审计开始时干净。`git diff --check` 及 Git 连通性检查通过。独立 Phase 1 分支及路径经检查尚未占用，待准入后创建。
- Phase 0 提交包含 Mac `Stream.swift`、`main.swift` 的 `CAST_QA` 测试档、帧标记与计数，以及交接和结果文档。接收端、协议、权限和依赖无差异。20/30 FPS 正式档仍由现行 `VideoMode` 决定。审计读取 [Phase 0 工作树实测结果](../../../aico-deck-cast-p0/docs/acceptance/pro8-cast-next-phase-0-results.md)及[本地原始采样](../../../aico-deck-cast-p0/android/cast/build/phase-0-evidence/)，并重新运行其中的 `aggregate.py` 核对数据。报告也可通过 `git show a6b89f6:docs/acceptance/pro8-cast-next-phase-0-results.md` 查阅。
- `T00` 部分通过。新版 USB 免码启动、整屏出帧、窗口切换和关窗提示、整屏注入手势、黑边、音频播放链路与正常退出有前序真机证据。窗口能出帧，但注入点击未到达目标 Cocoa 窗口。当前 Mac 仍只回读到「UU远程 1」会话显示器，实体屏无遮挡复测尚缺。真实手指、光学画面和触控 P95、音画偏移、物理拔插与 Launcher 共存待补。`T01` 已取得 60 FPS 不达标的结论，`H4` 未测。AOA 仅确认 `GET_PROTOCOL` 回包版本 2。两项实验各自保留原判定。
- 本轮只读回查 X08A 924 user、API 28，Cast 0.3.0/3 在装，APK SHA-256 与 Phase 0 记录一致。旧 Vibe 接收包和 Launcher 仍在装，设备前台为 Mico 锁屏页，Cast 无运行进程，ADB reverse 列表为空。回查期间未更改设备设置、启动投屏或安装任何包。

## 代码质量与包体积对照

从 `git archive` 分别取 `28557d0` 和 `a6b89f6`，在临时目录运行 `android/cast/build.sh`、`VIBE_CAST_QA=0 mac/cast/build.sh`，另对 `a6b89f6` 运行 `VIBE_CAST_QA=1 VIBE_CAST_BUILD_DIR=<独立目录> mac/cast/build.sh`。Android 使用原开发密钥的本地引用。双端签名和 Mac ZIP 完整性通过。Android `local.aicodeck.pro8.cast` 0.3.0/3，min/target 28，无 JNI，证书 SHA-256 `9d419eaa0b5ef1b151a9b18318c1a902e10314c9c193cd24ddfc2a0e503a2af0`。Mac `local.aicodeck.mac.cast` 0.3.0/3，arm64，ad hoc 签名。Android 编译保留原有 API 弃用提示；Mac 正式可执行文件未检出新增档位和计数字符串，QA 版两个标记均存在。

| 隔离构建 | APK | Mac ZIP | Mac App 磁盘占用 |
|---|---:|---:|---:|
| `28557d0` 正式 | 25,003 B | 136,448 B | 416 KiB |
| `a6b89f6` 正式 | 25,003 B（+0 B） | 136,425 B（−23 B） | 416 KiB（+0 KiB） |
| `a6b89f6` QA | 共用同一 APK | 148,453 B | 444 KiB |

已在装 APK 的 SHA-256 为 `d79c160a762dff3b6ed5692f2dcb5e6e4be00923671ba46ab6b9fcf1a1d988d3`。两次重建 APK 的 `classes.dex` 与历史产物哈希一致。两个正式 Mac 重建可执行文件分别与 Phase 0 的正式回归件和 release-verification 件逐字节一致。ZIP 和签名 APK 的重建文件以本次自身哈希识别，实测继续绑定 Phase 0 原件。

| 审计产物（SHA-256） | `28557d0` | `a6b89f6` |
|---|---|---|
| APK | `79a13e2ad316f0c340be85afd46a1e08597745b40c140b7e41468bdbc9279905` | `0a7fb1a3dadfe7c58b11aceaec40c8f4c0115ca45ff3d132c1a4caa792b47cc6` |
| Mac 正式 ZIP | `a3806b3a940e7ca48be7fc40bff2d48032e5ef6e80e4866865084e84891510bc` | `ab472fed588b8d6545265a72e6dbe28274582036f4cc0ad0b80a5eaa82def7f4` |
| Mac QA ZIP | — | `ecc2a11845a1a46199abc5e4cc28db55ddbb521b3cfaa77b59cec6150703e9d2` |

前序同机三轮数据复算如下。每档 PSS、CPU、RSS 和 SurfaceFlinger 各 9 个样本，格式为中位数（最小–最大）。此表仅为 Phase 0 合成源证据，Phase 1 性能增量待实施后实测。

| 指标 | H0 · 960 × 600 @20 | H1 · 1280 × 800 @30 |
|---|---:|---:|
| Android 解码提交 FPS | 20.00（19.99–20.09） | 29.99（29.98–30.09） |
| SurfaceFlinger 呈现 FPS | 20.00（19.95–20.07） | 30.00（30.00–30.15） |
| Android PSS MiB | 27.27（26.47–27.61） | 28.56（28.46–29.37） |
| Android CPU % | 6.60（6.40–10.00） | 6.60（3.30–13.30） |
| Mac CPU % | 7.40（6.20–8.10） | 13.00（10.60–15.80） |
| Mac RSS MiB | 54.95（49.98–66.17） | 54.97（49.69–58.80） |

## VC2 现行帧格式与生命周期

依据 [Android CastConnection](../../android/cast/src/local/aicodeck/pro8/cast/CastConnection.java)、[CastActivity](../../android/cast/src/local/aicodeck/pro8/cast/CastActivity.java)、[Mac Transport](../../mac/cast/Sources/Transport.swift)、[Stream](../../mac/cast/Sources/Stream.swift)及 [主机生命周期](../../mac/cast/Sources/main.swift)。TCP 目标为 Android 回环 `127.0.0.1:28761` 到 Mac 随机回环端口。头部为 `u8 type + u32 BE payload_size`，下表长度仅计 payload。Android 对有符号解读成负值或大于 2 MiB 的长度关闭连接。Mac 在读 payload 前校验方向、状态与长度。

| ID | 方向 | 当前 payload 与检查 |
|---|---|---|
| 1 HELLO | Android → Mac | 36 B，ASCII `VC2:` + 32 位小写十六进制 token。Mac 当前以完整字节串比较。 |
| 2 OK / 3 REJECT | Mac → Android | 0 B；首帧握手结果。 |
| 4 CONFIG | Mac → Android | 11–4096 B，`u16 width`、`u16 height`、`u8 control`、`u16 sps_len`、Annex B SPS、剩余为 PPS。宽高分别限制在 16–1280、16–800。 |
| 5 FRAME | Mac → Android | 10 B–2 MiB，`i64 pts_us`、`u8 sync`、Annex B H.264；需已有 CONFIG。 |
| 6 HEARTBEAT | Mac → Android | 0 B，正常每秒发送，有积压时跳过。 |
| 7 TOUCH | Android → Mac | 9 B，`u8 action`、`u16 x/y`、`i16 dx/dy`。动作 1–7 为点击、右键、按下、拖拽、抬起、滚动和取消；双击由主机计时判定。 |
| 8 SOURCES | 双向 | Android 请求 0 B，Mac 返回最多 96 KiB 的 UTF-8 JSON 来源数组。 |
| 9 SELECT | Android → Mac | 1–72 B UTF-8 来源 ID，由 Mac 查询已发布的列表。 |
| 10 AUDIO | Mac → Android | 4–32768 B，4 B 对齐，48 kHz 双声道 S16LE PCM。 |
| 11 RESET | Mac → Android | 0–512 B，UTF-8 状态提示，同时释放接收端当前解码与音频。 |

`.UsbStart` 受 `android.permission.DUMP` 保护，公开 Launcher alias 忽略启动凭据。Mac 仅选择 X08A USB transport，使用 `reverse --no-rebind`，清理前比对自有设备和目标。现有 `onPause`、Surface 销毁和退出会关闭 socket，主机断线清理会释放拖拽并请求停止采集。故障与退出共享断线语义，主动退出后缺少显式抑制状态。Mac token 随主机实例生成，内部 generation 隔离媒体回调，当前 TOUCH/SELECT 消息尚未携带 epoch、来源代次和序列。Android 连接/读取超时为 1.2/5.5 秒，失败重试间隔 0.7–2 秒，当前循环无次数上限；输入队列 64、解码队列 18（已就绪时积压 9 帧即断）、音频队列 6，Mac 媒体按 `pending < 3` 调度，发送有 2 秒截止时间，来源与重置消息仍共用发送路径。Phase 1 尚无新增消息分配、协议冻结或行为验收。

## 实施范围与验收准备

前序门禁关闭后，仅实现 R01.08、R02.09 的会话部分、R07.01/02/04/05/08。沿用 USB、VC2 封包和现有触控/来源/媒体链路。优先对齐双端生命周期、输入失效与释放、全量队列上限及本地诊断，兼容行为与能力协商先于双端实现确认。现有主机仅观看行为纳入防回归，Phase 2 的仅观看界面及后续功能按各自计划启动。

| 用例 | 实施后必须核验 | 当前状态 |
|---|---|---|
| T02 · R01.08/R07.08 | 返回、退后台、锁屏、熄屏、Surface 销毁和退出，3 秒内双端释放，当前连接不自动拉起。 | 仅有 Phase 0 正常退出证据。 |
| T03 · R07.01/04 | 物理拔插五轮，ADB 在线至首帧目标 5 秒；异常和手动重连分开记录。 | 未测。 |
| T04 · R02.09 | 现有拖拽按下时切源、断线、权限撤销和仅观看，检查 release-all 和无旧来源输入。 | 未测。 |
| T05 · R07.02/05 | 核验诊断数据口径、本地导出、脱敏、有界和非会话无重绘。 | 未测。 |
| T06 · R07.01/08 | 核验权限、版本、旧会话/代次、帧校验、队列、多设备及映射所有权。 | 仅静态复核既有约束。 |
| T30 / T31 | 同机三轮性能与包体、30 轮退出重入、持续运行及范围约束。 | 前序产物和性能基线已复核，阶段实测待实施。 |

## 启动条件与回退

1. 在实体屏无遮挡环境补测窗口与真手指，复查遮挡时防误派。用手机同拍各取至少 30 组画面和触控样本，分别核对 P95 ≤150 ms 和 ≤200 ms，并采集 Pro 8 声画偏移。五次实体拔插记录 ADB 在线至首帧（目标 ≤5 秒），并核验 Launcher 音乐焦点及天气、文件、快捷位。条件和步骤沿用 [Phase 0 现场补测](../../../aico-deck-cast-p0/docs/acceptance/pro8-cast-next-phase-0-results.md#现场补测)。结果回填 Phase 0，重新审核门禁。
2. 由用户批准集成后，确认目标集成引用包含规范和已验收的 Phase 0 交付。再从该核验过的提交创建 `codex/cast-phase-1` 与 `../aico-deck-cast-p1`。本轮无设备或应用变更需要回退，审计文档留在当前工作树供集成时采用。
3. Phase 2 以已集成的 Phase 1 和冻结的双端协议为前置，要求核心投屏回归、T02–T06、阶段性能和范围检查通过，30 轮退出重入无持续资源增长。
