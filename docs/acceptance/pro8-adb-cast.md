> 以下为 2026-11-30 Vibe 投屏 0.2.0 的历史测试和使用记录。Aico Deck 0.3.0 已重新构建，使用新包名，真机和音视频验收待重新执行。新版产物入口见[当前交接](../CURRENT_HANDOFF.md)。

# Vibe 投屏 0.2.0 · Pro 8 原型

2026-11-30。Mac 负责运行软件、采集和编码，Pro 8 为有线交互屏，负责画面、声音、触控和来源选择。[开发方案](../plans/pro8-adb-cast.md)

## 安装与使用

1. Mac 解压 [Vibe 投屏 ZIP](../../mac/cast/build/vibe-cast-mac.zip)，打开「Vibe Cast.app」。本地构建为 arm64、macOS 14+、临时签名。Mac 需要能找到 Android SDK Platform-Tools 的 `adb`，当前开发 Mac 已有 SDK。首次使用从菜单点「开始自动连接」，按提示授权屏幕与系统音频录制、辅助功能。授权后如系统要求，重新打开应用。
2. Pro 8 安装 [Vibe 投屏 APK](../../android/cast/build/vibe-cast-pro8.apk)，包名 `local.vibeconsole.pro8.cast`，versionCode 2，minSdk 28。当前 924 样机已经安装。首次连接尚未信任的 Mac 时，在 Pro 8 接受 Android USB 调试提示。
3. Mac 菜单栏出现「Vibe 投屏」后接入数据线，Pro 8 自动打开接收页并镜像 Mac 主屏。Pro 8 左下点「来源」选择一个 Mac 窗口或整块显示器，回到整屏也从同一列表选。Mac 菜单同样可以切源、启用独立扩展屏、调低负载或停止。选择窗口后，触控要求该窗口在相应落点可接收鼠标事件。
4. 播放 Mac 媒体即可在 Pro 8 播音，系统音量从 Pro 8 调整。在 Pro 8 点「退出」停止本次接收；Mac 菜单「停止投屏和自动连接」解除等待状态。

## 已测与待验

以下真机为 X08A 924 user、Android 9/API 28、armeabi-v7a、1280 × 800、160 dpi、986128 kB、WebView 72.0.3626.121。Mac 为 Apple silicon、macOS 26.6.2；连接采用 Mac 端 ADB Platform-Tools 和 USB 数据线。触摸用真机 Android 输入事件注入，Mac 用测试窗口记录普通 Cocoa 事件。首帧时间由 Android 从启动解码到提交首帧计量。

- 0.2 桌面镜像实际用 H.264 1280 × 720，设备为 `OMX.MTK.VIDEO.DECODER.AVC`。Pro 8 通过来源对话框切定向窗口再切回全屏，两次均重新解码出帧。定向测试窗口为 1280 × 794，关闭后接收端清画面并提示重选。打包版 Mac 应用启动后自动拉起接收页，1280 × 720 提交首帧样本为 129 ms。
- Mac 短测试音触发设备的 48 kHz 双声道 AudioTrack，系统报告播放器启动。相机或音频设备同录的 A/V 偏移、不同输出设备响度、锁屏和遥控冲突尚待验证。
- 在先前 USB 原型同机验证单击、双击、右键、拖动、双指滚动、黑边零误派发及 ADB 断开重连。合成 1280 × 800 运动画面连续采样约两分钟，日志约 299–300 帧/10 秒，960 × 600 档样本约 199–201 帧/10 秒。帧数为提交给 Surface 的计数。
- 独立扩展路径完成 1280 × 800 出帧与触控。早一轮原型枚举到物理主屏及位于左侧的 Pro 8 扩展屏，两个显示器均非镜像。最后一轮 0.2 在当前显示会话中，虚拟屏成为主屏，本次只计虚拟屏串流和触控通过，双显示器排列与手动拖窗需要在实体显示器连接时补验。
- 物理拔插五轮、指尖触摸与 30 分钟稳定性、真实软件的窗口遮挡与特殊媒体仍是原型验收项。Macro Deck 走其独立主机和客户端；本轮尚未安装它或接业务 API。单窗口接入已经有可用入口。

## 构建

在项目根目录运行下列命令复现双端产物。Android 使用 JDK 17、SDK Platform 34、Build Tools 34.0.0，升级沿用同一开发签名。Mac 由 Command Line Tools 的 Swift/Clang 构建，`VIBE_MAC_SIGN_IDENTITY` 可指定本机签名。构建命令供开发使用，日常启动使用上面的应用入口。

```sh
android/cast/build.sh
mac/cast/build.sh
```

虚拟显示器桥接包含 Annex 的 MIT 声明，随 Mac 应用打包。源码参考版本为 `9bcc53263e0957b9247f564b77ac430e165825ae`。[Annex](https://github.com/ClassroomAdventure/ca-annex/tree/9bcc53263e0957b9247f564b77ac430e165825ae)

## 产物校验

| 产物 | 字节 | SHA-256 |
|---|---:|---|
| Pro 8 APK | 25003 | `7707963b6f24701fb804e59e56322fa4ae2564ac76e43ba602b3a764c1b174cb` |
| Mac ZIP | 136339 | `f34c44068140bc3cec85ab55a083c16155a579d320a7c8c908e4e0fe16121dc1` |

设备已安装的接收 APK 逐字节校验与交付一致。Mac 应用通过本地签名校验，ZIP 解压校验通过。
