# Logo A · 定稿前构造与配色

采用双屏结构。前屏填实，用三角和斜平行四边形表现 AI。以 100×100 画布归一化，前屏中心为 (61, 59.5)。两处镂空共用 y=42 至 y=77，等高 35，顶底水平对齐；组合外框为 (39, 42) 到 (83, 77)，中心与前屏中心重合。两形最近的同一水平扫描线间距为 6，保留轮廓分离。后屏在前屏左侧提前结束，菜单栏小图保留实心前屏和两屏断点。

| 配色 | 底色 / 主形 | 使用感受 |
| --- | --- | --- |
| 雾青 | #15353A / #B5F3E4 · 10.6:1 | 与投屏控件的冷灰青色一致，可作为默认产品色。 |
| 钴蓝 | #1C3060 / #DCE9FF · 10.4:1 | 蓝底对比清楚，在多彩 Launcher 里轮廓识别稳定。 |
| 暖瓷 | #EDE2CB / #33312C · 10.1:1 | 浅底深标，搭配暖灰桌面或浅色主题。 |
| 极光（多彩推荐） | #1E2754 基底 / #F0FFF8 主形 | 青绿、钴蓝和紫叠成静态渐变，保持前屏的浅色剪影。 |
| 霞光 | #342350 基底 / #FFF4EA 主形 | 珊瑚、梅紫和深蓝，适合较暖的桌面环境。 |

五套共享几何。三款单色底提供偏克制的视觉，极光和霞光以静态 sRGB 渐变作为图标底层，镂空显示底层色彩。Mac App 预览使用较大的主体，应用图标构建时输出方形、可分层的资产，再用平台模板核对边界和视觉居中。Android 自适应图标以 108×108 dp 画布与居中的 66×66 dp 安全区复核，预览同时展示圆形和圆角方形遮罩。菜单栏 16／18 pt 与 24 dp 小图使用实心前屏；菜单栏交给系统上色，以亮暗背景验证断点。当前为评审稿，生产各尺寸资源和设备落地在确认后验收。

[Apple App icons](https://developer.apple.com/design/human-interface-guidelines/app-icons/) · [Apple Icons](https://developer.apple.com/design/human-interface-guidelines/icons) · [macOS Menu Bar](https://developer.apple.com/design/human-interface-guidelines/the-menu-bar) · [Android Adaptive Icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)

## 霞光 · 前屏镂空方案

以霞光静态渐变为底，沿用等高与顶底对齐，组合外框中心为 (61, 59.5)。大图展示镂空，小图按 48 dp Android 自适应与 32 pt Mac 尺寸并排核对，菜单栏预览实心模板。以下尺寸基于 100×100 归一化坐标，斜条宽指水平截面。

| 版式 | 三角底边 | 斜条宽 | 两形最小水平间隔 |
| --- | ---: | ---: | ---: |
| 原霞光 | 22 | 16 | 6 |
| A · 均衡 | 28 | 10 | 6 |
| B · 突出三角 | 31 | 8 | 6 |
| C · 极细斜条 | 33 | 6 | 5 |

推荐 B。三角明显放大，斜条减半，32 pt 仍能辨认两块镂空。三版均已核对渲染，等待用户选择后确定生产图标。[原尺寸对照](previews/logo-dusk-variants.png)
