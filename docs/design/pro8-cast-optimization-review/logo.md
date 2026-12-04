# Logo A · 第三版构造与配色

选定双屏结构。前屏填实，三角与平行四边形组合成 AI 镂空。大尺寸按正方形归一化设计，前屏中心约在 (61, 59.5)，两块镂空的面积重心约在 (62, 59)，镂空合计占前屏约 23%。后屏向左上露出，底线在前屏左侧提前结束。它与前屏有固定间隙，缩到菜单栏仍保留分离。

| 配色 | 底色 / 主形 | 使用感受 |
| --- | --- | --- |
| 雾青（推荐） | #15353A / #B5F3E4 · 10.6:1 | 与投屏控件的冷灰青色一致，可作为默认产品色。 |
| 钴蓝 | #1C3060 / #DCE9FF · 10.4:1 | 蓝底对比清楚，在多彩 Launcher 里轮廓识别稳定。 |
| 暖瓷 | #EDE2CB / #33312C · 10.1:1 | 浅底深标，搭配暖灰桌面或浅色主题。 |

三套仅调整 sRGB 配色，几何保持一致。Mac App 预览使用较大的主体，应用图标构建时输出方形、可分层的资产，再用平台模板核对边界和视觉居中。Android 自适应图标以 108×108 dp 画布与居中的 66×66 dp 安全区复核，预览同时展示圆形和圆角方形遮罩。菜单栏 16／18 pt 与 24 dp 小图使用实心前屏；菜单栏交给系统上色，以亮暗背景验证断点。第三版当前是评审稿，生产各尺寸资源和设备落地在确认后验收。

[Apple App icons](https://developer.apple.com/design/human-interface-guidelines/app-icons/) · [Apple Icons](https://developer.apple.com/design/human-interface-guidelines/icons) · [macOS Menu Bar](https://developer.apple.com/design/human-interface-guidelines/the-menu-bar) · [Android Adaptive Icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)
