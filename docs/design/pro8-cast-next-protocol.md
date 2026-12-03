# Aico Deck Cast · 会话与协议设计约束

本文件不是现行协议逐字节规范，也不授权预先改造所有模块；Phase 1 必须从源代码建立双端现行消息表，并选择最小兼容扩展。基线 `3e6612c8e613033fc386cbc2dd25a8fdd8256234`。

## 1. 现有事实

- Android `CastConnection.java`：回环端口 28761，HELLO `VC2:<token>`，单包上限 2 MiB；`TouchControls.java` 维护 IDLE/PENDING/DRAG/WHEEL/CONSUMED；`CastActivity` 在 onPause 调用 stop，受 DUMP 保护的 `.UsbStart` 接收启动凭据。
- Mac `Transport.swift`：USB transport 识别、回环临时 TCP listener、`adb reverse --no-rebind`、随机 session token、校验本会话映射后再移除；媒体/触控共享已认证会话。`Stream.swift` 20/30 FPS 与 3/6 Mbps、H.264；`main.swift` 管理来源、锁屏退出、捕获停止；现有窗口命中检查防误派。
- 不能将 VC2 假定为已有新能力。读取双端帧格式、所有消息 ID、方向、大小、超时、字节序、解码与触控字段，列出现有协议实表后再选新版本/能力协商方式；未知版本明确报错，不能把未知字段当旧事件执行。

## 2. 会话模型（拟）

只有显式允许的 USB 设备和可信主机。ADB 既有授权不等于普通第三方应用能调用保护入口；保留 DUMP 权限边界。AOA 独立传输适配层须经过 Phase 7 验证并提供明确主机信任、会话认证、权限提示和回退，不能用同一 token 机制假定 AOA 已安全。

状态 `idle → connecting → authenticated → active(kind) → stopping → idle`；异常 `active → reconnecting → active/idle`。kind 为 `cast/control/terminal/audio`（按阶段增加，不预实现）；cast 唯一前台且只含一个 source。主动退出、退后台、锁屏、Surface 销毁、权限取消立即停止媒体与输入，Mac 主动停止 ScreenCaptureKit/VideoToolbox；异常断开仅在前台并符合意图时有限重连。主动退出保留抑制状态直到明确重新进入、新的符合策略 USB 插入或用户 Mac 主动启动；防止同一次 USB 发现循环反复拉起。

新增 session epoch、source generation、sequence/request ID，防止旧来源、旧连接、异步返回错误控制。Mac 在输入权限丢失、切源、只读、断线、退出、看不到目标窗口时调用 release-all；Android 同步清本地状态。会话凭据随机、内存保存、不落日志/持久化，不通过剪贴板或 UI 显示。只绑定回环；不开放 Wi-Fi/LAN/公网服务；不改动无所有权映射，不自动 `adb kill-server`。

## 3. 拟扩展的逻辑消息（名称为语义，不是已分配 ID）

| 类别 | 请求/事件 | 约束 |
|---|---|---|
| 协商 | hello/capabilities/accepted/rejected | 版本与能力交集，失败不执行控制 |
| 生命周期 | start/stop/stop-ack/ping/pong | 幂等；停止无需依赖对方 ACK 才释放本地资源 |
| 来源 | list/select/config/status | 仅可选当前服务返回的来源；generation 生效后才允许输入 |
| 视频 | config/IDR/frame | 保留 codec 依赖；过期帧不能无条件丢后继续错误解码 |
| 音频 | config/pcm/mute/volume | 统一采集时间基准，过期缓冲有界 |
| 鼠标 | move_abs/move_rel/button/scroll/release_all | 坐标与来源绑定；仅观看主机侧强制拒绝 |
| 键盘 | key_down/up/chord/release_all | 标准键枚举映射 Quartz；未知键拒绝 |
| 文本 | text_commit/clipboard_offer/clipboard_apply | UTF-8，字节上限、origin/revision 去重；默认关闭剪贴板同步建议 |
| 诊断 | stats/error | 数值聚合，无屏幕、输入文本、凭据 |
| 控制 | list_actions/invoke/result | 类型化动作与参数白名单；危险系统操作二次确认 |
| Agent | subscribe/snapshot/update/unsubscribe | 限频、有界、可用性与来源时间 |
| 终端 | open/stdin/stdout/resize/close | 独立显式会话、普通用户 PTY，不允许普通动作调用 shell |
| 麦克风/音箱 | 待实验后制定 | 不能在 cast 结束后隐式采集或播放 |

## 4. 传输与资源边界

尽量复用既有二进制封包；仅在证据表明 TCP 队头阻塞无法解决时评估第二个 USB 逻辑连接，不先构建新网络栈。媒体与控制采用不同优先级与有界发送队列。鼠标 move 可合并，但 button up/down、修饰键 release、stop 不可被无声丢弃；控制队列溢出应安全重置或关闭会话。视频积压时选择可恢复的 IDR 路径；音频按时间戳丢弃过期块，防持续排队延迟。长度先校验后分配，检查整数溢出、UTF-8、消息方向、状态、会话、来源、枚举和参数类型；超时有上限。拟初值：单文本/剪贴板 64KiB、单控制消息 16KiB、终端单块 16KiB、诊断每秒 1 次；均由 Phase 1 实测调整，保留现有媒体 2 MiB 上限，不能无论类型都允许 2 MiB 输入。

## 5. 权限与错误

Mac 录屏权限和辅助功能分别检查，未授权只提供说明；仅观看禁输入/剪贴板写入/终端/系统动作，用户可在本地选择恢复。重启关机需明确用户二次确认；不保存密码、不绕开系统授权、不自动提权。控制 API 不提供任意 shell 字符串，终端是分离显式权限和生命周期。Mac 捕获窗口失效、系统锁定或窗口被遮挡，不向其他窗口发送输入。日志默认脱敏（不记录输入、token、剪贴板、终端正文、二维码、账号）；记录时间、阶段、原因码及计数即可。

## 6. 冻结与测试清单

Phase 1 交付实际消息 ID/帧格式、版本策略、状态图、错误码、能力矩阵、最大长度、测试向量、端序与同步策略；同一 commit 同时更新双端。回归现有 VC2 样本，明确旧 0.2.0 与新 0.3.0 包的身份不同、不承诺跨包自动兼容。测试未知消息、错误长度、截断、重复、旧 generation、关闭后的迟到回调、队列饱和、拔插、权限撤销、只读模式、按下后断线。没有实测不得声称协议已冻结。

## 7. Phase 1 双端契约

2026-12-02，随 0.3.4/7 双端源码 `3558069` 集成本地 `dev/deck`，冻结 VC2 v1 / `0x000f` 为 Phase 1 基线。依据为双端构建、VC2 异常与重连夹具，以及 X08A 924 的 USB 会话和生命周期实测。有声锁屏的剩余现场验收见 [后续手测流程](../acceptance/pro8-cast-next-acceptance.md#phase-2-手测接续)。

继续使用 VC2 的 `u8 type | u32 BE payload_size` 帧头及 USB 回环。所有多字节字段为大端。版本 `1` 的能力掩码 `0x000f` 顺次表示显式停止、会话和来源代次、单调控制序号及聚合诊断。四位均为本版必需；不支持的版本或必需能力缺失时拒绝，端点不降级到旧输入格式。0.3.2 和 Phase 1 候选应成对使用。旧 36 字节 HELLO 收到旧格式空 REJECT，新端连旧主机时由接收端显示配套版本提示。

| ID | 方向 | 负载 |
|---|---|---|
| 1 HELLO | Pro 8 → Mac | 40 B，`VC2:`、32 位十六进制一次性凭据、`u16 version`、`u16 capabilities` |
| 2 OK | Mac → Pro 8 | 20 B，`u16 version`、`u16 capabilities`、`u64 epoch`、`u64 generation` |
| 3 REJECT | Mac → Pro 8 | 1 B，1 凭据无效或过期、2 版本或能力不兼容；旧 HELLO 为空 |
| 4 CONFIG | Mac → Pro 8 | 19–4104 B，`u64 generation` 后接既有 AVC CONFIG，flags bit 0 可触控、bit 1 窗口 |
| 5 FRAME、10 AUDIO | Mac → Pro 8 | 沿用 0.3.2，分别为 10 B–2 MiB、4–32768 B（4 B 对齐） |
| 6 HEARTBEAT | 双向 | Mac 发 0 B ping，Pro 8 回 8 B 当前 `u64 epoch`，Mac 逾 6 秒未收到有效回应则关闭 |
| 7 TOUCH | Pro 8 → Mac | 33 B，控制头后接 9 B 既有触控。新 generation 同时覆盖窗口几何和整屏来源 |
| 8 SOURCES | 双向 | 请求为 24 B 控制头，响应 `u64 generation` + 最多 96 KiB UTF-8 JSON |
| 9 SELECT | Pro 8 → Mac | 25–96 B，控制头 + 1–72 B UTF-8 来源 ID |
| 11 RESET | Mac → Pro 8 | 8–520 B，新 `u64 generation` + 最多 512 B UTF-8 状态，释放旧输入/音视频 |
| 12 REOPEN | Pro 8 → Mac | 沿用 0.3.2 的 32 字节请求 ID，仅认证前；凭据经受 DUMP 保护的 USB ADB 回授 |
| 13 STOP | Pro 8 → Mac | 9 B，`u64 epoch` + `u8 reason`，1 返回/退出或退后台、2 灭屏、3 Surface 销毁；Mac 收到立即释放，EOF 仍走同一释放路径 |
| 14 STATS | Pro 8 → Mac | 24 B，`u64 generation`、`u32 interval_ms`、`u32 received`、`u32 decoded`、`u32 submitted`。提交 Surface 独立于实际面板呈现 |

控制头为 `u64 epoch | u64 generation | u64 sequence`。单次连接从序号 1 开始，严格递增，旧来源和重复序号不执行。新来源发 RESET 再发 CONFIG，首帧就绪后才开放该代触控。凭据在认证成功后消费，异常恢复由当前前台重新请求凭据。停止优先于排队输入，短超时后关闭底层连接，双方释放不依赖 ACK。Mac 主动停止或锁屏关闭会话及本机映射。

```mermaid
stateDiagram-v2
    [*] --> 等待USB
    等待USB --> 协商中: 首次USB接入或前台显式重进
    协商中 --> 前台投屏: 凭据及必需能力通过
    协商中 --> 停止: 版本不兼容或重试耗尽
    前台投屏 --> 前台投屏: RESET后收到同代CONFIG和首帧
    前台投屏 --> 停止: 退出、退后台、锁屏或Surface销毁
    前台投屏 --> 协商中: 前台异常断开且可重试
    停止 --> 协商中: 用户重进或新USB接入
```

以下十六进制测试向量只用示例 epoch `1`、generation `2`，实际 epoch 由 Mac 生成。旧接收端 HELLO 对应的 REJECT 为 `03 00000000`。

| 测试向量 | 十六进制帧 |
|---|---|
| OK | `02 00000014 0001 000f 0000000000000001 0000000000000002` |
| 新版不兼容 REJECT | `03 00000001 02` |
| SOURCES 请求，序号 1 | `08 00000018 0000000000000001 0000000000000002 0000000000000001` |
| 前台退出 STOP | `0d 00000009 0000000000000001 01` |

## 8. Phase 2 可选接收端控制

0.4.0 沿用 VC2 v1，HELLO 可额外提供 `0x0010`。Mac 在 OK 只回显双方支持的位，`0x000f` 仍必需。缺少可选能力时沿用 Phase 1 帧格式，接收端的画质与仅观看切换入口停用，画面、已有来源、触控及本地声音开关仍可使用。

| ID | 方向 | 负载 |
|---|---|---|
| 15 RECEIVER_CONTROL | Pro 8 → Mac | 25 B，既有控制头 + `u8 command`。1 仅观看，2 恢复操作，3 省资源，4 标准，5 订阅诊断，6 关闭订阅。未知命令不执行。 |
| 16 HOST_SAMPLE | Mac → Pro 8 | 24 B，`u64 generation`、`u32 interval_ms`、`u32 captured`、`u32 encoded`、`u32 send_completed`。只在诊断订阅开启且发送队列可用时发布约 10 秒聚合样本。 |

启用可选能力后，CONFIG 既有 flags 增加 bit 2 接收端主动仅观看、bit 3 省资源档。bit 0 仍代表有效的 Mac 触控能力，受 Mac 授权、Mac 菜单设置和接收端仅观看共同约束。观看和画质切换释放输入并触发新一代 RESET、CONFIG 和首帧。Mac 在仅观看期间不创建该来源的输入执行器，接收端在切换和只读状态都阻止远程输入。接收端的观看决定保留在当前 Mac 主机会话中，诊断订阅在断开时清除。

来源仍使用 SOURCES/SELECT。当现有扩展模式可启用时，列表可发布同一来源代次下的 `extension` 选项，复用 Mac 已有扩展流程及原断开回收策略。声音开关为接收端播放设置，关闭时释放 AudioTrack 并跳过后续 PCM，切源和退出清除旧声音。设备诊断的提交 Surface 与面板实际呈现各自记录。

## 9. Phase 3 可选虚拟输入

0.4.1 沿用 VC2 v1，HELLO 可提供 `0x0020`。OK 只回显交集。缺位时沿用 Phase 2 手势 1–7，设备禁用相对指针、电脑键盘、IME 发送与剪贴板入口。新消息均复用 24 B 控制头，绑定 epoch、generation 和严格递增的 sequence。Mac 在 CONFIG 发送后才接受输入，Pro 8 等本代首帧；切源、仅观看和退出撤销旧输入。客户端发送队列仍为 64 条，溢出关闭会话，释放按下状态。

| ID | 方向 | 负载 |
|---|---|---|
| 7 TOUCH 扩展 | Pro 8 → Mac | 33 B，复用 `u8 action + u16 x + u16 y + i16 dx + i16 dy`。新增 8 全部释放、9 相对移动或拖动、10 左击、11 右击、12 中击、13 左双击、14 左键锁定、15 释放左键、16 相对滚动。相对移动与滚动使用 dx/dy，其余字段发 0。相对坐标以 Mac 当前指针或正在拖拽的点为基准。 |
| 17 KEY | Pro 8 → Mac | 27 B，控制头加 `u8 operation + u8 code + u8 modifiers`。0/1 松开/按下修饰键，code 0–3 依次为 Command、Option、Control、Shift，modifiers 为 0。2 表示立即按下并抬起一个白名单 Quartz 键码，modifiers 低四位按同序表示组合键，完成后释放。 |
| 18 TEXT | Pro 8 → Mac | 控制头加 1–65,536 B UTF-8。显式提交本机 IME 文本，Mac 用 Quartz 向当前有焦点的目标分批发送。 |
| 18 TEXT | Mac → Pro 8 | 17 B，`u64 generation + u64 request_sequence + u8 status`。0 表示 Mac 已派发全部事件，1 表示拒绝或未完成。应用是否接收以目标内容回读验收。 |
| 19 CLIPBOARD | Pro 8 → Mac | 控制头加 1 B 操作。0 关闭，1 启用，2 推送（另带 1–65,536 B UTF-8），3 拉取。启用状态仅当前来源代次有效，无周期读取。 |
| 19 CLIPBOARD | Mac → Pro 8 | 17–65,553 B，`u64 generation + u64 request_sequence + u8 status + text`。0 成功，有文本时对应拉取，空响应对应成功推送。1 禁用或不可操作，2 无可用文本或写入失败。 |

键盘仅控制有效前台来源，对指定窗口核对应用与焦点窗口。安全文本框和系统安全输入拒绝键盘文本及剪贴板传送。文本走 Quartz Unicode，不临时改写 Mac 剪贴板。剪贴板两端默认关闭，启用后需点击明确的方向按钮，每个响应只接受当前代次和当前请求，接收更新不触发反向传送。诊断不记录正文。

## 10. Phase 4 可选画质与 Mac 操作

0.5.0 沿用 VC2 v1，新增可选能力 `0x0040`。OK 只回显协商交集。缺位时 SOURCES 沿用原字段，15 只接受旧指令，画质回退到标准或省资源，保留旧接收端输入和本地音频。Phase 4 的声音开关和音量由 Android 本地控制，AUDIO 帧格式保持原样。

| ID | 方向 | 负载 |
|---|---|---|
| 8 SOURCES | Mac → Pro 8 | 本阶段可选 JSON 字段 `group`（0 显示器、1 扩展屏、2 窗口）、`app`（bundle ID）、`favorite` 和 `pinnable`。SELECT 仍只使用本代提供的瞬态 ID。 |
| 15 RECEIVER_CONTROL | Pro 8 → Mac | 增加命令 7 文字优先、8 自动。两者沿用 RESET → CONFIG → 首帧。CONFIG flags 的 bit 4–5 为档位 0 标准、1 省资源、2 文字优先、3 自动。自动档内部变更保持当前分辨率和来源代次。 |
| 21 MAC_ACTION | Pro 8 → Mac | 25 B，控制头 + `u8 action`。1 切换当前常用来源，2 显示桌面，3 调度中心，4 切换/激活应用，5 访达，6 Safari，7 移入扩展屏，8 最大化，9 最小化，10 恢复，11 锁屏，12 请求重新启动确认，13 请求关机确认，14 切换 Mac 本机静音。 |
| 21 MAC_ACTION | Mac → Pro 8 | 17 B，`u64 generation \\| u64 request_sequence \\| u8 result`。0 请求已接受，1 只读或权限不足，2 来源或系统能力无法执行，3 Mac 用户取消。锁屏和确认后的电源操作结束会话。 |
| 22 VIDEO_PRESSURE | Mac → Pro 8 | 10 B，`u64 generation \\| u8 congested \\| u8 reduced`，两个状态字节均为 0/1。仅在状态转变时推送。 |

MAC_ACTION 受既有认证、序号与代次校验，要求已发 CONFIG、可控、未切源且辅助功能仍有效。Mac 按动作再次检查来源、拓扑与窗口可见性。重启及关机先由接收端显式确认请求，再由 Mac 本机确认；Mac 确认期间冻结该会话的远程输入，继续前关闭投屏并请求 macOS 原生对话框。

## 11. Phase 5 USB Control Deck

0.6.0 复用同一 USB reverse、127.0.0.1、DUMP 回授与一次性凭据。普通投屏 HELLO 保持 40 B 和既有协商。Control Deck 必须协商 `0x0080`，HELLO 追加 `u8 kind`：1 为纯控制（41 B），2 为应用投屏交接（73 B，后接 32 B 十六进制 nonce）。旧 Mac 不识别新增长度，设备显示配套版本提示。旧设备可继续连接新版 Mac 的普通投屏。REJECT 新增 3（交接失效或录屏权限不可用）和 4（普通投屏尚无来源）。

| 消息 | 方向 | 负载 |
|---|---|---|
| 23 DECK_ACTION | Pro 8 → Mac | 25–172 B。24 B 既有控制头，后接 `u8 action` 与下表参数 |
| 23 DECK_ACTION | Mac → Pro 8 | 17 B，`u64 generation + u64 request_sequence + u8 status`。0 完成或可交接，1 只读或辅助功能权限不足，2 启动或音量失败，3 无窗口，4 动作/参数无效，5 缺录屏权限，6 没有匹配的可操作焦点，7 忙 |

| 动作 | 参数与校验 |
|---|---|
| 1 启动应用、2 定位窗口 | 1–113 B ASCII bundle ID，按 Launch Services 或当前运行的同 ID 应用解析 |
| 3 自定义快捷键 | `u8 Quartz key + u8 modifiers + bundle ID`。沿用 KEY 的键码表及低四位修饰键。核对前台 PID 与 AX 焦点，拒绝安全输入；仅向目标 PID 派发一组按下和抬起 |
| 4 调整 Mac 音量 | `u8 direction`，0 减、1 加。使用默认输出，失败返回状态 |
| 5 准备应用投屏 | `u8 source + u8 quality + 32 B nonce + bundle ID`。source 为 0 应用窗口、1 窗口所在显示器，quality 沿用四档编号。仅用户选全屏投屏时检查录屏授权、启动/定位应用并有界等待可共享来源。成功缓存候选最多 15 秒，用一次 nonce 启动新投屏会话；失败保持纯控制 |

纯控制只处理 6、13、23，禁止音视频、通用键鼠、剪贴板及投屏系统动作；普通投屏禁止收到 23。沿用 epoch、generation、严格递增序号和挂起动作上限 1，动作间隔至少 150 ms。退后台、灭屏、退出关闭设备会话；Mac 锁屏结束 USB 会话。一步交接成功后 Android 先结束控制连接，再经 DUMP 获取新凭据。返回时先停止投屏，Mac 等待既有捕获与编码清理后再执行控制动作。公开 Launcher 入口忽略外部参数，内部投屏 Activity 只接受本包的交接数据。普通 Launcher 通过已存在的应用列表和固定入口功能打开 Cast 的 `.ControlDeck` 别名。

## 12. Phase 6 · USB 数据面板与 PTY

- 能力位 `0x0100` 仅在 VC2 v1 的 `kind=1` 纯控制 HELLO 协商。旧主机返回既有能力时，接收端仍可使用 Control Deck。媒体会话保持原能力集合和帧类型。业务请求沿用 epoch、generation、递增序号头。
- `24` Agent 请求附一字节，0 取消、1 订阅。主机回复 generation 后接状态字节，0 在线，1 未授权，2 离线或接口错误。在线再附 8 字节 Unix 秒与 4 字节无符号活动请求数，均为大端。Mac 菜单授权在本次运行内有效。仅在订阅时读取 LocalAiMux 的 `127.0.0.1:8317/api/health`，每 5 秒最多发起一次、有界超时及响应大小。现有健康接口只返回聚合活动请求数，任务名称及待确认保持未知。
- `25` 终端与类型化动作独立。请求状态 0 请求打开、1 写入、2 改尺寸、3 结束。打开和改尺寸附 2 字节列数及 2 字节行数，范围 20–240 列和 4–120 行。写入附 1–4096 字节。主机回复 generation 后接状态字节，0 已打开、1 输出、2 拒绝、3 I/O 错误、4 已结束。输出块最大 4096 字节。Mac 每次弹出本机确认，任一侧退出或断线均释放 PTY 和所属会话进程。接收端按可见性显示并在离开时清除有界滚动历史。
- 数据、终端和投屏互斥。终端授权等待期间及会话活动时拒绝 Control Deck 动作。仅观看禁止终端及控制动作。终端正文不进入诊断或持久化日志。
