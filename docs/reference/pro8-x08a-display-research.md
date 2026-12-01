# 小米触屏音箱 Pro 8（X08A）刷机与投屏选型

整理日期：2026-11-27。适用场景为 Mac 有线副屏、手机局域网投屏和 Pro 8 独立看板，无需外网穿透。本文汇总原调研并核对关键上游资料，本文中的性能目标和设备兼容性仍需 X08A 真机验证。[原调研对话](chatgpt-conversation://6b085b63-c280-83e8-b17e-f9649de1e2cd)

## 开发判断

- **Mac 独立扩展屏先跑通 ADB，再验证 AOA。** 优先用 Annex 的 `adb reverse` 或 OpenDisplay 的 `adb forward` 建立 USB 基线。OpenDisplay 的 Android Open Accessory（AOA）通过验收后，可作为日常有线首选，届时投屏无需持续开启 USB 调试。扩展屏以 macOS「显示器」出现独立显示器、窗口能拖过去为准，触控回传单独验收。[Annex](https://github.com/ClassroomAdventure/ca-annex) · [OpenDisplay Android 接收端文档](https://opendisplay.app/docs/third-party/android/)
- **手机镜像先共用独立 AirPlay 接收器。** iPhone 走系统「屏幕镜像」，小米手机先试 Android Display Mirror。若要求小米原生「投屏」按钮免装 App，须另行验证 Miracast 接收能力。Mac 的局域网 AirPlay 也可共用接收器，扩展桌面能力单独验证。[Android AirPlay Server](https://github.com/jqssun/android-airplay-server) · [Android Display Mirror](https://github.com/jqssun/android-display-mirror) · [小米投屏说明](https://www.mi.com/global/support/article/KA-11621/)
- **Vibe Console 看板独立于视频串流。** Mac 提供本地状态 API，Pro 8 通过网页或轻量 APK 渲染数据。投屏验证完成后再接入连接管理、会话切换和断线回退，优先复用现有收发端。

## 设备与 HomeView 的能力边界

HomeView v0.1.5 的安装文档列出 **X08A、Android 9（API 28）、ARMv7（32 位）、1280 × 800**。部署前需刷入适配 X08A 的测试版系统并取得 USB ADB 权限，HomeView 安装器通过 ADB 部署桌面 APK。刷机前核对机型、备份和恢复路径。X08A 的 USB ADB 文件传输已通过实测，串流隧道的持续吞吐、AOA 握手和硬件解码仍待测。APK 选型同时检查最低 API 和原生库 ABI，有原生库的包需包含 `armeabi-v7a` 或兼容的 32 位构建。[HomeView 安装说明](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/docs/INSTALL.md)

HomeView v0.1.5 引用 Android AirPlay Server 0.0.36，集成的是音频接收，`LocalAirPlay.java` 中的视频数据、尺寸和镜像状态回调均为空。验证视频应安装独立的 Android AirPlay Server，首次测试先停用 HomeView 的 AirPlay 音频接收，排除两个服务同时广播带来的干扰。F-Droid 的 AirPlay Server 0.0.36 APK 包含 ARMv7，最低 Android 版本覆盖 Android 9，实际发现、解码和声音仍需验证。[HomeView 依赖说明](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/THIRD_PARTY.md) · [HomeView 实现](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/android-launcher/src/dev/pro8/homeview/direct/LocalAirPlay.java#L445-L449) · [AirPlay Server 安装包](https://f-droid.org/packages/io.github.jqssun.airplay/)

## Mac 连接方案

| 路径 | 能力与取舍 | 后续判断 |
| --- | --- | --- |
| Annex + USB ADB | 上游提供独立扩展屏、触控回传和自动连接。Mac 端要求 macOS 14+，Android 端要求 8.0+，USB 走 `adb reverse`。 | 用于首轮验证 USB 视频链路，确认 APK 能安装、画面可解码、扩展屏与触控可用。[Annex](https://github.com/ClassroomAdventure/ca-annex) |
| OpenDisplay + USB ADB | 兼容的 Android 接收端监听本地端口，Mac 通过 `adb forward` 连接。 | 与 Annex 在同一线材、画面和码率下对比，用于 AOA 不通时的回退。[社区接收端](https://github.com/josepacelli/opendisplay-android) |
| OpenDisplay + USB AOA | Mac 端 v1.28.0 起支持 Android USB 免 ADB，首次需在设备上确认 USB 附件关联。无 Google Play 时可评估支持 Android 8.0+ 的社区 APK。 | 检查 X08A 附件模式、APK ABI、首连提示、拔插重连及关闭 USB 调试后的使用体验。[v1.28.0 发布说明](https://github.com/peetzweg/opendisplay/releases/tag/v1.28.0) · [接收端文档](https://opendisplay.app/docs/third-party/android/) |
| AirPlay over USB 网络共享 | 通过 USB 虚拟网卡建立 IP 和 Bonjour/mDNS 发现，独立接收器上游已有此用法。 | X08A 的 USB 网络共享、CDC-NCM 与 macOS 互通均待测。Android 9 固件上的 RNDIS/NCM 切换不能从上游示例推定，放在 ADB/AOA 之后探索。[接收端有线说明](https://github.com/jqssun/android-airplay-server#implementation) |
| 局域网备选 | AirPlay 优先验证镜像和音频。远程操作可评估 Sunshine + Moonlight，静态终端可用 VNC/AVNC（也可经 `adb reverse` 访问 Mac 本地 VNC 服务）。后两者要作为扩展屏使用需另配虚拟显示器。 | 局域网先验证同网段发现和实播。Mac 有线接路由器、Pro 8 连 Wi-Fi 仍属于无线接收。[AirPlay Server](https://github.com/jqssun/android-airplay-server) · [Sunshine](https://github.com/LizardByte/Sunshine) · [Moonlight](https://github.com/moonlight-stream/moonlight-android) · [AVNC](https://github.com/gujjwal00/avnc) |
| 商业与硬件备选 | Duet 有 Android USB 方案，需实测侧载、账号授权和无 Google 服务场景。HDMI 采集需外接 UVC 采集卡，并验证 Pro 8 的 USB Host、UVC 驱动和供电。 | 现有资料只支持将 Pro 8 USB 作为数据连接使用，原生 HDMI/DP 输入无硬件证据。ADB/AOA 足以作为首轮验证路径。[Duet 官方接线说明](https://www.duetdisplay.com/help-center/connect-pc-to-android-via-cable) · [HomeView 安装说明](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/docs/INSTALL.md) |

Annex 一类应用由 Mac 创建虚拟显示器、采集并编码，再由 Android 的 MediaCodec 解码并渲染。Annex 使用 macOS 私有 `CGVirtualDisplay` 接口，系统更新后应回归验证虚拟屏创建、排列和卸载。若未来分发或二次开发，按具体版本核对许可证，OpenDisplay 为 GPL-3.0，Annex 为 MIT。[Annex 实现与许可](https://github.com/ClassroomAdventure/ca-annex) · [OpenDisplay 许可](https://github.com/peetzweg/opendisplay)

## 手机一键投屏

| 场景 | 首选验证路径 | 验收条件 |
| --- | --- | --- |
| iPhone 全屏镜像 | 手机和 Pro 8 在同一局域网，iPhone 控制中心 → 屏幕镜像 → 选择独立 AirPlay 接收器。 | 无需手机端 App，首次能够发现并配对，画面和声音正常，停止后返回桌面。[AirPlay Server](https://github.com/jqssun/android-airplay-server) |
| 小米 17 / MIX Flip 2 全屏镜像 | 手机装 Android Display Mirror，走 AirPlay 发送到同一 Pro 8 接收器，基础镜像无需 Root 或 Shizuku。 | 分机型验证发现、旋转、系统录屏授权和重连。自研快捷开关可记住目标并减少操作，仍须保留 Android 对新采集会话的授权步骤。[Android Display Mirror](https://github.com/jqssun/android-display-mirror) · [Android MediaProjection](https://developer.android.com/media/grow/media-projection#user-consent) |
| 小米系统原生「投屏」 | 探索 Miracast Sink，确认手机原生面板能发现并连接。 | Wi-Fi Direct 只是相关能力，仍需验证接收端协议、配对、画面和音频。真机验证通过后再考虑纳入选型。[小米投屏说明](https://www.mi.com/global/support/article/KA-11621/) |
| 视频 App、相册和音乐投送 | 评估 DLNA，Google Cast 作为发送 App 明确支持时的备选。 | 逐个验证目标 App、接收器、授权和无 Google 服务的行为。媒体投送与全屏镜像分别验收。 |

## ADB 带宽与性能目标

**ADB 能承载压缩视频，X08A 能稳定跑到哪一档由实测决定。** 1280 × 800 的 24-bit RGB 原始画面在 30/60 fps 分别需要约 737/1,475 Mbps，高于 USB 2.0 High-Speed 的 480 Mbps 标称速率。H.264 压缩后可从个位数 Mbps 起测。Annex 已用 `adb reverse` 传输 Mac → Android 视频，scrcpy 也使用 ADB 传输压缩视频，方向为 Android → 电脑。其他机型的吞吐和延迟仅说明路径可行。[Annex 串流实现](https://github.com/ClassroomAdventure/ca-annex#how-it-works) · [scrcpy](https://github.com/Genymobile/scrcpy)

| H.264 测试档 | 分辨率与帧率 | 视频码率 |
| --- | --- | --- |
| 低负载 | 960 × 600，20 fps | 2–4 Mbps |
| 日常副屏 | 1280 × 800，30 fps | 4–8 Mbps，建议从 6 Mbps 开始 |
| 高帧率探索 | 1280 × 800，60 fps | 10–16 Mbps |

初步判断以 **Mac → Pro 8 接收端实测**为准。低于 5 Mbps 先排查链路，5–15 Mbps 试低负载档，稳定 15 Mbps 以上再优先验证日常档。码率都是测试设置，实际要观察关键帧峰值、音频开销、排队、丢帧、解码、渲染和长时间运行。ADB/TCP 的可靠传输可能在拥塞时累积延迟，若自行管理串流，限制发送队列并在拥塞时降码率，跳过过期帧时保留解码所需的参考帧或从关键帧重新同步。

### X08A（Pro 8）的 USB ADB 文件传输实测

2026-11-28，ADB 通过 USB 识别到 X08A，系统报告 Android 9 / API 28、MT8167、`armeabi-v7a`，固件为 `mi_x08a-userdebug 9 PPR1.180610.011 572 release-keys`。使用同一个 256 MiB 随机文件逐轮 push、pull，以 Mac 端命令耗时计算吞吐。三轮回传均逐字节校验通过，测试后清理了 Mac 和设备端临时文件。测试未主动清空系统页缓存，文件读取可能受缓存影响。

| 测试与方向 | 三轮结果（MiB/s） | 平均 |
| --- | --- | --- |
| `adb push`，Mac → X08A | 12.19 / 12.10 / 12.15 | 12.15 MiB/s，101.88 Mbit/s |
| `adb pull`，X08A → Mac | 22.52 / 27.91 / 27.90 | 26.11 MiB/s，219.02 Mbit/s |

**X08A 的文件传输结果支持直接试跑有线副屏。** 视频同方向的实测约 102 Mbit/s，H.264 日常副屏的 4–8 Mbit/s 约占 4–8%，高帧率档的 10–16 Mbit/s 约占 10–16%。先验证 1280 × 800、30 fps 的扩展桌面，观察硬件解码、持续帧率和端到端延迟。文件测速只建立了当前固件和连接下的带宽基线，未测试实际串流。

### LX04 的 USB ADB 文件传输实测

2026-11-28，用户在 LX04（Android 8.1 / MT8167）上以 USB ADB 传输 256 MiB 随机文件，测试前后均清理了缓存。

| 测试与方向 | 三轮结果（MiB/s） | 平均 |
| --- | --- | --- |
| `adb push`，Mac → LX04 | 12.0 / 12.0 / 12.1 | 12.0 MiB/s，约 101 Mbit/s |
| `adb pull`，LX04 → Mac | 20.2 / 20.8 / 20.8 | 20.6 MiB/s，约 173 Mbit/s |

**LX04 的 USB 带宽足以进入有线副屏实测。** 以与视频同方向的 `adb push` 作量级参考，6–8 Mbit/s 的 H.264 视频约占其 6–8%，10–16 Mbit/s 约占 10–16%。这是文件传输的端到端结果，包含文件读写与 ADB 文件同步开销。实际串流仍需观察 TCP 隧道的持续吞吐与排队延迟，以及解码器、屏幕刷新和掉帧。建议先用 LX04 实际屏幕分辨率试跑 Annex USB、H.264 30 fps，在连续滚动和播放视频时验证画面和触控，稳定后再测试 60 fps。这组数据适用于测试时的 LX04 固件和连接条件。

## 真机验收顺序

1. **识别设备和连接。** 正常开机后确认 `adb devices -l` 稳定识别 USB 设备。在 Mac 上用 `system_profiler SPUSBDataType` 看设备协商速率，12 Mb/s 是 Full-Speed，480 Mb/s 是 High-Speed，显示值用于识别链路等级。用 `adb shell getprop ro.product.cpu.abilist`、`adb shell getprop ro.build.version.sdk` 和 `adb shell wm size` 核对安装前提。
2. **测 USB ADB 的接收吞吐。** 确认 ADB 使用 USB，暂时断开 Pro 8 Wi‑Fi。Mac 准备 iperf3，Pro 8 准备兼容 Android ARMv7 的 iperf3 可执行文件，并放在 `/data/local/tmp/iperf3`。用 TCP 隧道和接收端报告，避开 `adb push` 文件落盘速度的影响。[iperf3 参数说明](https://software.es.net/iperf/invoking.html)

   ```bash
   # Mac 终端 1
   iperf3 -s -B 127.0.0.1

   # Mac 终端 2，-R 让 Mac 发送、Pro 8 接收
   adb -d reverse tcp:5201 tcp:5201
   adb -d shell /data/local/tmp/iperf3 -c 127.0.0.1 -p 5201 -R -t 60 -i 1
   adb -d reverse --remove tcp:5201
   ```

3. **验证有线扩展屏。** Annex、OpenDisplay ADB 分别在同一组测试条件下运行。Mac 首次使用时授予屏幕录制权限，测试触控时授予辅助功能权限。OpenDisplay 社区接收端启动后，可用 `adb -d forward tcp:9100 tcp:9000` 建立转发，再用 `open -a OpenDisplay --args -host 127.0.0.1 -port 9100` 发起连接。记录分辨率、码率、帧率、掉帧、端到端延迟、触控和音频，通过 `adb shell dumpsys media.codec` 或客户端诊断确认实际选中的 H.264 解码器。用滚动文字、视频和静态内容验证持续运行与拔插恢复。[Annex 安装说明](https://github.com/ClassroomAdventure/ca-annex#install) · [OpenDisplay 社区接收端](https://github.com/josepacelli/opendisplay-android#usage)
4. **验证 AOA。** `adb shell pm list features` 中的 `android.hardware.usb.accessory` 可作为线索，以实际握手、设备附件提示、可播放、重连和关闭 USB 调试后仍可工作为通过条件。
5. **验证手机与待机回退。** 分别测试 iPhone、小米 17、MIX Flip 2 的发现、授权、画面、声音和断线恢复，最后做 HomeView 共存测试，记录原桌面切换、休眠唤醒及进程重启后的行为。

记录实测时带上设备型号、固件版本、APK 和 Mac 客户端版本、macOS 版本、线材/转接方式、USB 协商速率和解码器名称，便于后续比较。

## Vibe Console 可复用的产品方向

- **独立信息桌面。** 优先验证 Agent 任务状态（如 Codex、Qoder、WorkBuddy）、LocalAiMux 服务与额度、Mac 系统监控、待人工处理事项和触控快捷操作。状态通过局域网 JSON 更新，先查实际 WebView 版本并验证持续运行。日历、待办、时钟、相框、Home Assistant、RTSP 子码流、AirPlay 音乐和 3D 打印状态可作为后续用途，摄像头作为视频源的能力另行确认。
- **会话切换。** 建议以 HomeView/看板为默认界面。Mac 有线建立会话后进入副屏，空闲时可接收手机镜像，副屏占用时由用户确认切换，手机停止后恢复仍有效的原会话，断开最后一个会话后返回看板。真机确认第三方接收器的启动与断开信号、原生桌面切换后，再决定自动化程度。
