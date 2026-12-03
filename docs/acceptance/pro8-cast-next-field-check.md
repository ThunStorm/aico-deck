# Aico Deck Cast 0.7.0/13 · 自测手册

正式配对包为 Mac `local.aicodeck.mac.cast` 和 Pro 8 `local.aicodeck.pro8.cast`。继续从主工作树的 `Build/Aico Deck Cast.app` 启动，配套 APK 为同目录 `aico-cast-pro8.apk`。日常 APK、时钟和原片版本用 [Phase 7 记录](pro8-cast-next-phase-7-results.md) 核对。命令在 Phase 7 工作树根目录执行。表里的「现场」记录实际操作，「阻塞」记录缺失的条件。

## 当前版本能力

| 已有能力 | 适用范围 |
|---|---|
| USB ADB 投屏 | 单路显示器或应用窗口，整屏与窗口切换，关窗回到镜像。按需停止，主动退出、锁屏或熄屏后手动重进。省资源 20、标准 30、文字、自动四档。 |
| 画面和虚拟输入 | Fit/Fill/Original、缩放及平移、只读、直接触控、触控板、虚拟鼠标、中文输入法、普通修饰组合及主动纯文本同步。窗口命中与可见性限制生效。 |
| 声音和 Mac 动作 | 前台 Mac 系统音频、Pro 8 出声开关和音量、Mac 本机输出控制。已有桌面、调度中心、应用及窗口动作，重启/关机保留二次确认。独立扩展路径待实体条件验收。 |
| Control Deck | Launcher 应用直达、纯 USB 控制、可编辑按钮和每应用设置、应用定位、工作空间、授权后终端和 LocalAiMux 聚合状态。逐任务来源、正式 PTY 本机确认分别验收。 |
| Phase 7 探索 | 60 FPS 在 924 实测失败；基础多指仲裁有合成证据；AOA、麦克风、独立音箱、Mac 睡眠及 LX04 按独立实验条件验证。 |

## 准备

~~~sh
run_dir=$(mktemp -d /tmp/aico-cast-field.XXXXXX)
python3 mac/cast/tests/field_check.py doctor | tee "$run_dir/device.json"
xcrun swiftc -swift-version 5 mac/cast/tests/field_window.swift -o "$run_dir/field-window"
"$run_dir/field-window" --state | tee "$run_dir/mac-before.txt"
open mac/cast/tests/t30-capture.html
~~~

`doctor` 需要已授权的 USB 连接。多台设备时先运行 `adb devices -l`，把 `--serial 序列号` 加在 `doctor`、`watch`、`usb` 子命令之前。如果 Mac 有两个 ADB 客户端，设 `VIBE_ADB` 指向 SDK 自带的 `platform-tools/adb`；整个测试使用同一路径。Python 需要 3.9 或以上，取原片帧时间和声响候选另需本机 `ffprobe` 和 `ffmpeg`。Swift 窗口需 Xcode 命令行工具。命令会把采样写入新的临时目录；保留时将该目录整体移入个人验收目录，原片也只在本机保存。

先记双端版本、固件、物理主屏布局、来源、画质与设备音量。输入、窗口及剪贴板使用测试文本；声音用短试音或现有曲目。`watch` 只输出 USB 状态、Cast 呈现时间戳和 Cast 音轨活动状态，可在实体操作前另开终端运行。

~~~sh
python3 mac/cast/tests/field_check.py watch --seconds 45 | tee "$run_dir/media-watch.jsonl"
~~~

在另一个终端运行命令时，可复用首次输出的绝对 `run_dir`。需要记录已安装产物的本机双端文件时，可对主工作树 `Build` 中的 APK 和 ZIP 运行 `shasum -a 256`，与 Phase 7 的正式哈希比对。

## 复跑离线检查

~~~sh
mac/cast/tests/field_auto.sh
~~~

入口涵盖视口、终端输出、声音探针编译、C/Swift 类型和告警检查，以及生产 VC2 的隔离回环。运行不替换或安装日常包。隔离测试与现场结果分别记录。

## 现场用例与工具

| 用例 | 如何自测 | 如何判断 |
|---|---|---|
| T02/T03 · 退出、锁屏、USB | 标准档播放动态源，运行下面的拔插计时器。每轮按提示断开数据线，等待提示后重新接入，保持 Pro 8 供电。另做一轮有声锁屏、熄屏/唤醒和主动退出，在 `watch` 输出中标注动作时刻。 | 五轮 ADB 恢复至新呈现目标 ≤5 秒。熄屏或退出后应停止媒体，唤醒或仍插线时仅在明确重进后恢复。ADB 计时是轮询观测，报告保留样本及未出帧项。 |
| T04/T07–T09/T12–T15 · 按键、触点及授权 | 启动 `field-window`，选择该窗口投屏。做四角和黑边、工具面板、三种指针模式、双指缩放与滚动、选字/拖窗、左键锁定、键盘、中文/Emoji 与双向剪贴板。仅观看时重复点击和键盘。输入一段测试文字后用搜狗键盘的下箭头收起，检查画面恢复到编辑栏上方、文字仍在。再次点编辑栏应能重新弹出键盘。在测试窗口保持拖拽或锁键，从 Mac 系统设置撤销 Cast 辅助功能，事后恢复。 | 在窗口顶部点按或拖拽，日志有 `DOWN`、`DRAG`、`UP` 等回执。黑边和工具区不产生目标点击，仅观看时无输入。撤权后检查活动媒体与 `field-window --state` 的 `mouse_left`，确认复权后正常；分别记录实际目标 PAD_UP 与 Quartz 状态，修饰键状态与测试前基线对照。 |
| T10/T16–T18 · 来源、扩展屏、画质 | 接实体 Mac 主屏，留档 `field-window --state`，启用扩展并排列到主屏左右两侧，拖动同一测试窗口后点四角。切显示器、最小化/关闭所投窗口并恢复。用同一测试文本比较四档，静态停留后滚动，现场有真实 USB 压力时记录自动降档和恢复。 | 主屏持续有效，扩展独立、坐标正确。断开后再次运行 `--state`，拓扑复原。窗关闭回镜像，静态保持且交互后有新呈现；真实拥塞单独记录。 |
| T11/T19 · 声音、共存、声画 | 试音期间切 Pro 8 声音和音量，在 Mac 切本机输出，边切源和退出边运行 `watch`。再用同一首现有 Launcher 曲目，分别试短时与长时焦点占用。声光偏移按下节录原片。 | `watch` 中音轨应随开关和退出释放。手记 Mac/Pro 8 实际响度和音乐进度；既有长时回收行为单列。声光原片只有一个确定来自 Pro 8 的起音。 |
| T20/T21 · Mac 系统动作 | 测试窗中验证显示桌面、调度中心、应用切换、移窗、最大化/最小化与恢复。电源动作先在 Pro 8 取消，再在 Mac 取消。实际关机/重启由在场用户确认并观察；需要时打开终端另录现象。 | 目标正确，取消保持当前运行。窗口程序可记录移动/尺寸/关闭；系统级动作由现场观察。 |
| T22/T23/T25/T32 · 控制台、布局、Launcher | 记下原固定与排序。经 Launcher 打开 Control Deck，新增一枚临时快捷键、换序、重进，执行后用窗口日志确认组合键，由用户恢复原顺序。投屏与返回纯控制同时运行 `watch`。分别核对从投屏打开控制台后返回投屏，以及从 Launcher 打开控制台后回 Launcher。将测试窗口移位后从 Mac 保存/恢复布局，关闭一窗重验降级；天气、文件、音乐和应用页逐一访问。 | 原 Launcher 任务和配置可恢复；纯控制无媒体，恢复投屏有新呈现。布局位置或跳过结果可核对，窗口程序记录尺寸和位置。 |
| T24 · Agent | 在 Control Deck 打开 Agent，先核对未授权提示。本机菜单授权后观察来源、更新时间与聚合数，撤销并退出。经授权的逐任务来源可用后补任务名、状态和待确认字段。 | 真实数据可追溯，关闭停止面板访问，无投屏视频。当前正式配对包的 LocalAiMux 聚合授权与撤销已有真实 USB 回归。 |
| T26 · 正式终端 | 在 Pro 8 请求 USB 终端，Mac 本机点「允许本次」，输入下面的只读命令和临时进程。调整终端可见行数后再看一次 `stty size`。记录 PID 并退出；另开一轮断开 USB。 | 用户 UID 非 root，终端列/行随窗口变化。Mac 侧 `ps` 查不到两轮临时进程，诊断摘要不应包含终端正文。 |
| T27 · AOA | 用下文的只读协议探针和 `doctor` 取版本、USB 起点。完整测试需已有可用 AOA 实验客户端、附件认证及物理恢复条件。 | 工具只检验 EP0 回包。免 ADB 的握手、实际音画输入、五轮拔插及恢复 ADB 是独立门禁。 |
| T28 · 麦克风与音箱 | 用独立声音探针分别跑 `speaker` 与 `mic`。音箱听合成试音及退出。麦克风在 Pro 8 手动授权，安静一秒后拍手或说测试词，再退出。 | 音箱链路有真实试音，无视频。麦克风模式有明显采集指示，Mac 收到 PCM，停止/离开时连接终止。音箱系统声音采集和麦克风虚拟输入驱动另有门禁。 |
| T29/T33 · Mac 睡眠、LX04 | 在现场可唤醒的条件下开 `watch`，按需要手动睡眠 Mac，恢复后核对 USB、手动重进及锁屏。Mac 锁定会停止主机会话，唤醒并解锁后在 Mac 菜单栏选择「开始自动连接」。Mac 睡眠期间主机采样会有时间缺口。LX04 接线后独立运行 `doctor`。 | 保留睡眠前后状态与恢复路径，Mac 保持锁屏时不自动解锁。LX04 另记 API、ABI、分辨率、密度、内存和 WebView；正式 0.7.0/13 的 API 28 安装下限高于当前 LX04 记录的 API 27。 |

~~~sh
# T03 · 命令先观察离线，再观察重新在线和新的 SurfaceFlinger 呈现。
python3 mac/cast/tests/field_check.py usb --out "$run_dir/usb.json"

# T04/T12/T14/T20/T25 · 保持此窗口进程运行。另一终端可记录 --state。
"$run_dir/field-window" | tee "$run_dir/input-window.log"

# T26 · 在 Pro 8 的已授权终端输入。另开一轮重复并从实体上拔线。
id -u
stty size
sleep 90 & printf 'TEST_PID=%s\n' "$!"

# 在 Mac 本地把实际 PID 代入，只查询。
ps -p 12345 -o pid=,command=

# T27 · 只读 AOA 协议查询。现脚本只匹配已测 VID/PID 的 X08A。
xcrun clang -framework CoreFoundation -framework IOKit mac/cast/tests/field_aoa.c -o "$run_dir/aoa"
"$run_dir/aoa"

# T28 · 独立测试包经 USB 临时安装，使用 SDK 和隔离签名。
python3 mac/cast/tests/field_audio.py speaker | tee "$run_dir/speaker.txt"
python3 mac/cast/tests/field_audio.py mic | tee "$run_dir/mic.txt"
~~~

运行声音探针前先退出正式投屏。声音探针在主机以回环端口接收或发送 48 kHz PCM。麦克风活动要在 Pro 8 上手动请求授权，再手动点开始。主机统计样本量及 RMS。测试结束时清理本次安装的包和 USB 映射。拔线导致无法清理时，重新接入后可从系统设置移除「Cast 声音验收」，包名 `local.aicodeck.qa.fieldaudio`。T29 的命令不会调电源设置，T27 不会改调试开关。关机/重启、批准终端、撤销或恢复权限都由现场用户完成。

## T19 / T30 原片操作

1. 画面用「画面延迟」。标准档，把 Mac 和 Pro 8 同拍，建议每秒 120 或 240 帧。逐次找同一编号在两端首次出现的原片时间，至少 30 组。帧号必须取固定帧率原片；可变帧率用帧时间表。画面 CSV 表头为 `id,mac,pro8`。
2. 音画用「音画偏移」。先让 Mac 本机输出静音并确认 Pro 8 实际可闻。手机靠近 Pro 8，选择有音轨的拍摄方式。拍到 Pro 8 的闪光，保留至少 30 次能明确辨认的单声起音；建议录 45–60 秒。音画 CSV 表头为 `id,flash,sound`，两列都记原片秒数。工具的声响定位使用 1.8 kHz 窄频，按 10 ms 分块给候选；人工听原片并核对是否单声、遮挡或双起音。记下无法采用的脉冲编号和原因。
3. 可用任何支持逐帧和显示音频波形的现有本地播放器或剪辑器标记。`frames` 输出零起始帧号与源 PTS。`pulses` 使用原片音频 PTS；两者都基于容器时间轴。若播放器计时从零另起，请保证成对标注同时使用同一偏移。工具输出 P50、P95、范围和音画偏移方向，画面门槛为 160 ms。音画绝对 P95 100 ms 为讨论目标，报告待确认门槛。

~~~sh
python3 mac/cast/tests/field_check.py frames "$run_dir/video.mov" --out "$run_dir/video-frames.csv"
python3 mac/cast/tests/field_check.py frames "$run_dir/av.mov" --out "$run_dir/av-frames.csv"
python3 mac/cast/tests/field_check.py pulses "$run_dir/av.mov" --out "$run_dir/av-pulses.csv"
python3 mac/cast/tests/field_check.py measure video "$run_dir/video-markers.csv"
python3 mac/cast/tests/field_check.py measure av "$run_dir/av-markers.csv"
# 常规固定帧率样本也可写帧序号。
python3 mac/cast/tests/field_check.py measure video "$run_dir/video-markers-120fps.csv" --unit frames --fps 120
~~~

回传时可复制[记录模板](pro8-cast-next-field-record.md)，附本轮日志和相应原片的位置。使用本机路径引用原片即可，需分析时再提供文件。先完成 T03/T04、实体双屏条件、T19/T30 及 Launcher 音乐共存，随后补自定义按钮、正式终端、具有权限的 P2 实验。
