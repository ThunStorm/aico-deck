# Pro 8 Cast 实机界面截图

本目录的 PNG 均由真实 X08A 设备通过 ADB screencap 获取。采集时安装版本为 Aico Deck Cast 0.7.0/13，分辨率 1280×800。Mac 来源使用中性的“Aico Deck 截图测试”窗口。

## 核心界面与操作

- 01 Cast 投屏主界面，02 操作中心抽屉
- 03 Control Deck，04 Agent 状态
- 22 键盘/剪贴板选项，23 虚拟电脑键盘，24 本机 IME，25 收起 IME 后画面。25 记录的是已报告黑块的 0.7.0/13 旧版本表现，修复后版本见项目 Phase 7 验收记录
- 30 鼠标模式，31 视口模式，32 画质，33 声音，34 Mac 操作，35 投屏诊断，36 工具设置
- 37/38 仅观看切换过程截图，界面状态以图中实际标签为准
- 39 Control Deck 网格，40 添加按钮类型

## 中间过程截图

26–29 和 41 也保留在目录内。它们来自早期状态切换，部分画面落在应用切换过渡或其他 App 页面，不能作为对应 Cast 设置页的有效证据。保留原文件，避免丢失拍摄过程记录。

Android 会对 USB 终端窗口应用 FLAG_SECURE，因此该终端页面无法通过系统 screencap 记录。Mac 侧授权提示和个人内容也不纳入本组截图。

## 追加单张实机截图

先在 Pro 8 上手动切换到想记录的 Aico Deck 页面，然后用已授权 USB serial 保存当前屏幕。脚本只调用 screencap，不会切换 App 或触碰控件。

~~~sh
python3 docs/design/pro8-cast-screenshots-2026-12-04/capture-ui.py \
  --serial 'adb devices -l 中的 USB 序列号' \
  --name 'live-new-state.png'
~~~
