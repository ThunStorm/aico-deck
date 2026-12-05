# Aico Deck

面向小米触屏音箱 Pro 8（X08A）的桌面、音乐及 Mac 有线交互屏项目。音乐功能已具备真机使用基础，桌面和投屏仍在原型阶段，后续继续优化体验和功能。LX04 的适配和验收另行开展。

- [项目约定](AGENTS.md)与[当前交接](docs/CURRENT_HANDOFF.md)记录设备条件、版本和验收状态。
- [Aico Cast 构建、安装与 0.8.1 验收](docs/acceptance/aico-cast-0.8.1.md)
- [投屏方案](docs/plans/pro8-adb-cast.md)与[投屏使用和验收](docs/acceptance/pro8-adb-cast.md)记录 Mac 与 Pro 8 的连接、触控、音频和待测项。
- [Launcher 与音乐开发计划](docs/plans/pro8-lightweight-launcher.md)记录构建、功能和历史性能测量。
- [第三方来源](android/launcher/THIRD_PARTY.md)列出 HomeView 和 ZXing 等依赖。Mac 投屏的 Annex 许可在 `mac/cast/Bridge/Annex-LICENSE.txt`。

桌面和音乐属于 Aico Deck，Mac 和 Pro 8 的有线投屏应用名为 Aico Cast。投屏名称更新后沿用原包名及数据。Mac 最低 macOS 14，Pro 8 最低 Android 9。用户数据、固件镜像、第三方安装包、开发签名和构建输出在本地保管。

在项目根目录构建：

```sh
android/launcher/build.sh launcher
android/launcher/build.sh music
android/cast/build.sh
mac/cast/build.sh
```

Android 构建需要 JDK 17、Android SDK Platform 34 和 Build Tools 34.0.0。Mac 构建需要 Xcode Command Line Tools。开发签名不会随仓库分发，覆盖已有安装时须使用原密钥。具体产物和设备验证条件见当前交接。
