# Pro 8 有线交互屏开发方案

2026-11-30 · 原型 · 小米触屏音箱 Pro 8（X08A）。Mac 运行应用并负责采集、编码和计算，Pro 8 负责显示、播音、触控和选择投屏来源。日常使用打开 Mac 菜单栏应用即可，已有 USB 调试授权的 X08A 用数据线接入后自动进入投屏。首次安装双端和授予系统权限仍按各自系统流程完成。音乐作为相对成熟功能交付，投屏、桌面及其他探索功能继续按原型迭代 UI/UX 与能力。

## 用户操作

| 模式 | Mac 端 | Pro 8 端 |
|---|---|---|
| 镜像显示器 | 默认投主屏，Mac 菜单可选外接屏 | 看完整桌面、听声音，支持点击、双击、拖动、长按右键和双指滚动 |
| 定向投送窗口 | 菜单选择指定窗口，Mac 可同时处理其他工作 | 点「来源」选择全屏或指定窗口。被其他窗口遮挡时暂不派发会落到遮挡窗口上的触控 |
| 独立扩展屏 | 菜单启用「Vibe Pro 8」，在 macOS 显示器设置中排列，Mac 应用窗口可拖入 | 显示只属于扩展桌面的内容，「来源」可切回物理显示器或单窗口 |

Mac 端开启屏幕与系统音频录制、辅助功能权限。投屏默认使用 30 fps，支持 20 fps 低负载档。Android 退出或切后台时停止接收，Mac 可从菜单停止投屏和自动连接。锁屏时停止会话。物理 USB 掉线后重新发现设备并建立会话，扩展屏断开后保留短暂重连窗口，超时释放虚拟显示器。USB 调试首次信任由 Android 系统提示；Vibe 本身无配对码输入。

## 双端与协议

- **Mac** 由 Swift 菜单栏应用解析 ADB 的 USB transport，仅启动选定 X08A 上的接收端。服务绑定 Mac 回环临时 TCP 端口，使用 `adb reverse --no-rebind` 建映射。受 Android `DUMP` 权限保护的入口接收随机会话凭据并打开接收页，凭据留在内存，用户无需输入。退出时检查并移除本会话所建映射。独立扩展屏采用上游 Annex 参考的运行时 CGVirtualDisplay 桥接，接口随 macOS 版本回归。[Annex 实现与许可](https://github.com/ClassroomAdventure/ca-annex/tree/9bcc53263e0957b9247f564b77ac430e165825ae)
- **音画** 由 ScreenCaptureKit 采集，VideoToolbox 输出 AVC，Pro 8 用 MediaCodec 和 SurfaceView 硬解。音频由同一采集会话取样，转双声道 48 kHz PCM；Pro 8 用 AudioTrack 播放，有音频时申请焦点，无音频或退出时释放。切换来源时清理上一来源的解码和播放队列。保持原图比例，16:9 桌面在 X08A 上形成上下黑边。整屏分辨率上限 1280 × 800，低负载档上限 960 × 600。声音是否同时在 Mac 播放取决于本机输出设置。
- **触控与切源** 共享已认证的 TCP 会话。触控归一化后按当前显示内容区映射到 Quartz 坐标，黑边起手忽略，取消手势、切源及断线会释放按键。Pro 8 「来源」向 Mac 查询可选显示器和窗口，只能选择 Mac 返回的来源标识。Mac 菜单与 Pro 8 使用同一切源逻辑。窗口关闭或最小化后清除旧画面并允许重选。VideoToolbox 送出配置和 IDR 后开始解码；视频和音频各有队列上限，积压时丢弃过时数据或重建会话。
- **扩展给 Mac 应用** 无接口的应用直接选择它的窗口。支持专用窗口输出的应用可建立独立面板，例如 OBS 将一个 Scene 或 Source 开成窗口投影，再在 Pro 8 上选择该窗口。Macro Deck 也可作为独立 Mac 主机通过自己的 USB 客户端接进来；若需要数据级低负载面板，再按要接入的业务 API 做状态及动作映射。[Apple 窗口采集](https://developer.apple.com/documentation/screencapturekit/capturing-screen-content-in-macos) · [OBS 窗口投影](https://docs.obsproject.com/reference-frontend-api#c.obs_frontend_open_projector) · [Macro Deck USB](https://docs.macro-deck.app/guide/usb-connection/)

Annex 的 H.264 和触控链路作为架构参考，OpenDisplay 可作为另一套 ADB 对照。完整桌面、窗口、扩展屏与 Macro Deck 面板分别验收。X08A 的历史文件传输测速来自 572 userdebug，当前软件及真机验收以 924 user 为准。[X08A 设备和历史数据](../reference/pro8-x08a-display-research.md) · [OpenDisplay 社区接收端](https://github.com/josepacelli/opendisplay-android#usage)

## 验收口径

日常档用有帧号的持续运动画面跑 30 分钟，原方案目标平均呈现 ≥27 fps。相机同拍 Mac 源和音箱，每轮至少取 30 组，估算画面延迟 P95 ≤150 ms、触屏到画面响应 P95 ≤200 ms。物理拔插 5 次，目标 ADB 在线后 5 秒内出现首帧。分别记录普通应用、全屏、窗口关闭、跨屏 Retina 坐标、四角、手势、音频焦点、画面与声音偏移、锁屏，以及 Launcher 音乐共存。同机分别测冷启动、实播、切源与断开时的 PSS 和 CPU。实测结果与产物见 [原型验收与使用](../acceptance/pro8-adb-cast.md)。
