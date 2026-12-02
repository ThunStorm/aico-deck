# Aico Deck Cast · Phase 0 硬件测试及后续实验手册

基线依据：[硬件调研](pro8-x08a-display-research.md)、[历史投屏验收](../acceptance/pro8-adb-cast.md)、[当前交接](../CURRENT_HANDOFF.md)。本文件为执行步骤及空白记录，不含新测量结果。目标优先 X08A；LX04 另行验证。

## 1. 安全准备及设备识别

从项目根目录执行，先查 `git status --short`、`git rev-parse HEAD`、`git worktree list`；检查已有本地构建及签名，不重建已有密钥。先选定设备再使用 `adb -s "$SERIAL"`，不盲用 `adb -d`，不覆盖默认 HOME、不刷固件、不卸载旧 Vibe、不清账号、不修改系统权限。设备未连接则记录阻塞；禁止猜测 SERIAL 或将网络 ADB 当 USB。以下是本地只读检查（仅在用户已授权的设备执行）：

```sh
adb devices -l
# 将 SERIAL 设置为明确选定的 USB 样机序列号
: "${SERIAL:?先选择 USB 样机并设置 SERIAL}"
adb -s "$SERIAL" shell getprop ro.product.model
adb -s "$SERIAL" shell getprop ro.build.fingerprint
adb -s "$SERIAL" shell getprop ro.build.version.sdk
adb -s "$SERIAL" shell getprop ro.product.cpu.abilist
adb -s "$SERIAL" shell wm size
adb -s "$SERIAL" shell wm density
adb -s "$SERIAL" shell cat /proc/meminfo
adb -s "$SERIAL" shell dumpsys webviewupdate
adb -s "$SERIAL" shell dumpsys display
adb -s "$SERIAL" shell dumpsys media.codec
adb -s "$SERIAL" shell pm list features
adb -s "$SERIAL" shell dumpsys package local.aicodeck.pro8.cast
system_profiler SPUSBDataType
sw_vers
```

`dumpsys` 能力视固件权限而定；缺失项填不可读。用测试代码查询 `MediaCodecList`、AVC decoder 的 VideoCapabilities、`areSizeAndRateSupported`、实际 codec 名称及 Android Display Mode；能力声明不等于稳定硬解或真实屏幕刷新。新版包需要 Mac 录屏/辅助功能授权，用户在系统设置完成；安装前核对签名和旧包状态，已有同包名时只允许同签名升级。不得自动授权、替换旧应用或清数据。

## 2. 构建及 QA 入口

现行入口（JDK17、SDK Platform 34、Build Tools 34.0.0、Xcode CLT）：

```sh
android/cast/build.sh
mac/cast/build.sh
shasum -a 256 android/cast/build/aico-cast-pro8.apk mac/cast/build/aico-cast-mac.zip
wc -c android/cast/build/aico-cast-pro8.apk mac/cast/build/aico-cast-mac.zip
# QA 独立产物目录，不覆盖日常 Mac 发行产物
VIBE_CAST_QA=1 VIBE_CAST_BUILD_DIR="$PWD/mac/cast/build/qa" mac/cast/build.sh
```

当前脚本环境变量仍使用 `VIBE_SIGNING_KEY`、`VIBE_MAC_SIGN_IDENTITY`、`VIBE_MAC_ARCH`、`VIBE_CAST_BUILD_DIR`、`VIBE_CAST_QA`；不要因为改名自行修改变量或暴露密钥。不同 Worktree 的 build 目录不共享，使用受控同一签名路径（仅本地）。QA 入口源码支持 `--test-pattern`、`--low`；QA 构建另有 `--test-desktop`/`--test-window`/`--test-extend`/`--test-switch`。执行前读取 `main.swift` 具体入口、授权和退出行为；确认不同时运行旧/新两套 host 争抢端口。当前没有已证实的 60 FPS 命令行参数；应只在 QA 增加最小可配置测试参数并验证实际生效，不伪造命令。构建输出不是设备已安装证据。

## 3. 新版基本回归

用户同意安装及签名校验后：启动新 host，USB 首次信任，确认自动识别新包，整屏/指定窗口/黑边/触摸/右键/双击/拖拽/滚动/声音/退出/断线、旧窗口关闭、只读状态（已有则验证）。确认新版包身份及哈希。记录是否真实手指操作、注入、模拟或离线。实体显示器连接时测试扩展屏出现、非镜像、主屏保持、窗口拖入/拖回、拔插和退出恢复；旧版虚拟屏变成主屏的情况不能视为通过。分别验证音乐播放和焦点，不能用 AudioTrack 启动替代音画同步。

## 4. 60 FPS 筛选矩阵

| ID | 档位 | FPS | Mbps | 测试目的 |
|---|---|---:|---:|---|
| H0 | 960×600 | 20 | 3 | 历史低档对照 |
| H1 | 1280×800 | 30 | 6 | 标准档基线 |
| H2 | 960×600 | 60 | 6–8 | 解码/刷新上限初筛 |
| H3 | 1280×800 | 60 | 10–12 | 全分辨率实验 |
| H4 | 1280×800 | 60 | 16 | 仅在 H3 稳定且温度可接受时做压力测试 |

每档先用同一个有帧号、持续运动的 1280×800 测试源进行约 2 分钟初筛，记录实际编码尺寸、码率、采集/编码/解码/提交/真实呈现帧率（相机或可可靠测量方式）、丢帧、队列、CPU/PSS/温度、USB RTT/吞吐、30 组端到端延迟。设备无可读温度时注明，出现过热、异常重启、UI 卡死、音频故障或持续积压立即停止。通过候选再做 ≥30 分钟同场景、真实网页/滚动、文字阅读、触摸输入；综合版本再做 2 小时验收。区分 FPS 配置、Surface 提交次数与屏幕刷新率；不要只依赖日志计数。实际呈现平均 ≥54 FPS 是建议初筛，仍需满足画面 P95 ≤160 ms、真实触控体验、资源及稳定性，只有低分辨率通过记为部分通过，失败则取消正式 60 FPS 档。H4 不是必做。

## 5. USB 与资源测量

历史 572 userdebug 文件 push 约102 Mbps 仅作量级参考，不是 924 实时链路证明；本次不开发文件传输业务。通过现有视频实际吞吐和 RTT 取样判断瓶颈；必要时用经批准的本地 USB 隧道测量工具，确认映射所有权、测试后只移除自己的映射。按[性能预算](../design/pro8-cast-next-performance.md)三轮同场景。

```sh
adb -s "$SERIAL" shell dumpsys meminfo local.aicodeck.pro8.cast
adb -s "$SERIAL" shell dumpsys gfxinfo local.aicodeck.pro8.cast framestats
adb -s "$SERIAL" shell dumpsys cpuinfo
adb -s "$SERIAL" shell dumpsys media.codec
adb -s "$SERIAL" shell dumpsys audio
adb -s "$SERIAL" shell dumpsys power
```

`gfxinfo` 主要观察 UI，不是 SurfaceView 视频实际呈现计数；Mac 用 Activity Monitor 或明确 PID/固定窗口 `ps` 等测量 RSS/CPU。画面延迟同拍源与屏幕的有帧号画面，至少 30 组；触控保留真实操作体验，必要时可同拍诊断。音画偏移在 Phase 7 用可分离的声光样本测量。每轮记录时间窗、场景、档位、版本及实际设备；日志脱敏。

## 6. 后续实验（Phase 0 只做无破坏探测，Phase 7 正式验证）

| 实验 | 最小证据与门禁 | 失败处理 |
|---|---|---|
| AOA | `android.hardware.usb.accessory` 仅为线索；真实握手、附件授权、关闭 USB 调试后仍能完成音画输入、拔插 5 次、安全信任、恢复 ADB | 保留 ADB，不刷机，不自动关闭调试导致失联 |
| 麦克风 | 检查 RECORD_AUDIO 权限、录音可用、采集指示、退出停止；Mac 实际收到音频；虚拟系统输入驱动若需要另评估 | 不加入正式包 |
| 独立音箱 | 显式入口、无 ScreenCaptureKit 视频采集/编码/解码、音量与焦点、退出停止 | 暂缓，不伪装系统 USB Audio 设备 |
| 睡眠/唤醒 | 用户批准系统睡眠测试；记录 USB 可用性、电源/权限、恢复路径；禁止自动解锁 | 文档标注限制 |
| 多指手势 | 系统操作能触发且无误点击、无卡键 | 仅保留稳定基础手势 |
| LX04 | API27、ABI、实际 dp、MemTotal、WebView、解码器、USB、真实固件分别记录；现 minSdk28 不可直接安装 | 单独适配，不影响 X08A |

## 7. 空白实验记录

`日期 / commit / 设备及固件 / Mac及系统 / APK与签名 / 线材 / 档位 / 实际FPS / P95 / PSS / CPU / 温度 / 音画偏移 / 退出重连 / 结果状态 / 证据路径 / 回退动作`。记录在 `docs/acceptance/pro8-cast-next-phase-0-results.md` 或对应阶段实际结果文件；未执行项明确未测。
