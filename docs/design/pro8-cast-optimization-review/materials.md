# Cast 工具材质与 X08A 验证

2026-12-04 · 第三版。材质作用在 Android Dock 的相连键面、鼠标形状浮窗和交互反馈上，画面继续由既有 SurfaceView 呈现。Mac App、Launcher 图标共享双屏几何，桌面和菜单栏遵循宿主小尺寸约束。打开[交互稿](index.html)的「材质」页，或在投屏页切换材质与深浅文稿。

| 方向 | 做法 | 性能预期 |
| --- | --- | --- |
| **雾面烟灰（推荐）** | 冷灰略偏青，半透明单色、细描边和按压实色，靠轮廓保持可读。Dock 贴黑边时更安静，鼠标盖在内容上仍透出画面。 | 通过局部 ARGB 填色合成。160×176 浮窗外接范围为屏幕约 2.75%，顶部 486×48 Dock 外接约 2.28%。这是几何比例，实际 GPU 成本取决于合成、重绘与重叠。 |
| **实色石墨** | Dock 使用不透明石墨灰，鼠标保持近实色低透明。适合高对比白底与文字密集画面。 | 绘制最简单，适合作为同构对照和高对比选择。 |
| **珐琅亮边** | 静态两色渐变加浅色边线。实体按键感更强，状态切换由更换填色表现。 | 可在布局尺寸变化时创建一次渐变，复用 Drawable/Paint，按事件局部重绘。实际增量待 924 测量。 |
| 实时玻璃模糊 | 对下面的动态投屏进行背景采样和模糊。 | API 28 无 RenderEffect，且 SurfaceView 直接任意 alpha 混合是 API 34 起支持。自行读回、拷贝、离屏采样会引入额外同步和带宽，应用到 X08A 快捷控件收益有限，本轮推荐静态材质。 |

Android 把透明色绘制在位于可见 SurfaceView 上方的普通 View 上。控件随布局事件更新位置，按压更新局部状态。避免对子树反复设置整体 alpha、逐帧提取视频帧、动画阴影和全屏遮罩。Android 官方指出透明区域会增加混合及过绘，叠在 SurfaceView 上的兄弟 View 使用布局后变换也可能合成异常，因此 924 要实测浮窗移动、实显和边缘。资料为 [Android Reduce overdraw](https://developer.android.com/topic/performance/rendering/overdraw)、[SurfaceView](https://developer.android.com/reference/android/view/SurfaceView) 和 [RenderEffect](https://developer.android.com/reference/android/graphics/RenderEffect)。

**测量。** 沿用 O1 口径，在签名候选同一构建、X08A 924、同源同档，与实色石墨对照。每种材料至少三轮，固定亮度、热状态和触点路径。采集仅投屏、Dock 可见、浮窗静止、连续拖拽、IME 展开五种场景的 SurfaceFlinger 实显 FPS、P95 帧间距、>66.7 ms 间隔比例、Android CPU/PSS、按下反馈和触点释放。核验桌面浅、深、高动态背景上的边线、文字与按下态。继续使用原立项 ≥27 FPS、资源和反馈目标。出现回归时优先缩小重绘区域，必要时使用实色石墨。浏览器对比用于选视觉，数值结论以同机对照为准。
