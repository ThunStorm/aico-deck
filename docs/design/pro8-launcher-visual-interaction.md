# Pro 8 桌面视觉与交互规范

2026-11-30 · Launcher 0.1.9 / 独立音乐 0.1.1 · 适用 X08A，Android 9，1280 × 800 横屏。基于[开发计划](../plans/pro8-lightweight-launcher.md)，以本版首页和窄栏进入并存原型，真机反馈用于后续校准。

![Pro 8 真机首页及 145 dp Tab 栏](references/pro8-home-145dp.png)

上图为 v0.1.1 真机画面。[早期首页概念图](references/pro8-home-tab-concept.png)用于内容布局参考。

![Pro 8 真机 HomeView 风格播放页](references/pro8-music-homeview-015.png)

v0.1.5 恢复 HomeView 的居中封面、曲名和底部播放控制。可横滑封面切歌，点按封面切换歌词，控制条随空闲自动隐藏，点按空白重新显示。资料库采用实测占用较低的 Vibe 样式。[早期音乐概念图](references/pro8-music-tab-concept.png)

## 布局与导航

| 区域 | 规范草案 |
|---|---|
| 左侧 Tab 栏 | 以 Mico 真机导航栏为比例基准，X08A 在 160 dpi 下使用 **145 dp（约 145 px）** 栏宽。上方保留小号时钟，单列 Tab 的图标置上、文字居中在下，每行 112 dp，图标 32 dp，标签 18 sp。整行可点，图标在已有名称时无需重复朗读。用 Vibe 的深石墨配色、线形图标和冰蓝选中态。 |
| Tab 初始顺序 | 首页、音乐、米家、文件、设置、应用。左栏末尾提供「添加」，也可从「应用」将其他已安装应用加入左栏。应用标签较长时单行省略，辅助功能和编辑页保留全名。 |
| 排序与移除 | 保留一个清晰的「编辑 Tab」入口，长按 Tab 也可进入。所有 Tab 均可上下调整顺序，编辑态支持触屏拖动、键盘上移下移。首页、音乐、米家、文件、设置和应用六个基础入口可移动，新增项可移除。「添加」固定在侧栏底部，列表单独滚动。顺序保存后重启仍生效。超过一屏时仅左栏纵向滚动，并把选中的 Tab 滚入可见区。 |
| 右侧内容 | 点击 Tab 直接进入该页的真实操作界面。首页显示常用应用、天气和内存清理。音乐显示实际网易云音乐页面，文件显示目录和文件，应用显示可启动应用网格。首次启动和重启默认显示「首页」，从外部应用返回时恢复上一次的页面、滚动位置和焦点。 |
| 状态与返回 | 触摸点选后显示右侧页面。方向键上下移动 Tab 焦点，右键进入右侧可操作内容，确认键打开当前项；页面返回恢复焦点。左栏用图标和文字的冰蓝色标记当前页，用描边标记键盘焦点。普通返回先处理当前页的导航，实体背键继续沿用 HV 的切桌面、熄屏及唤醒规则。 |

## 首页

右侧顶部是一排并列的天气卡和内存卡，下方是一排四个常用应用位。卡片使用相同圆角和间距。空位显示「添加应用」，从已安装且可启动的应用中选择。首页常用应用和左栏自定义 Tab 分别排序，同一个应用可以加入两处。轻触打开，长按移动、替换或移除。若应用卸载，将对应首页位置恢复为空位。

| 小组件 | 显示与交互 |
|---|---|
| 天气 | 显示所选城市、当前温度和天气图标。点击可选城市或刷新。进入首页先显示已有数据，过期后按需刷新；断网时标记上次更新时间，未选城市或无缓存时显示相应提示。 |
| 内存 | 用系统可用内存和总内存绘制带明确含义的占用条，首页进入或手动操作时更新。 |
| 清理后台 | 点「清理后台」立即尝试释放本应用空闲音乐页，同时对可见的合格缓存进程发起系统清理请求，保护前台、系统服务和正在播放的音乐。完成后显示重新采样的可用内存并反馈实际结果，无法执行时显示原因。 |

天气应异步加载。首页常驻时使用轻量布局和小型图标，打开首页不会提前加载网易云音乐页面。[Android 内存读取与后台进程 API](https://developer.android.com/reference/android/app/ActivityManager)

## 颜色、透明度与反馈

| 项目 | 起稿参数 |
|---|---|
| 桌面与深色栏 | 桌面背景 `#10141B`，左栏底色 `#161D28`，正文 `#F4F6FA`，次要文字 `#A9B5C5`，焦点 `#8BCBFF`。 |
| 浅色栏 | 底色 `#F2F5FA`，正文 `#172132`，次要文字 `#46556B`，焦点 `#245EA8`。已选 Tab 在两种主题中都用独立强调色标记。 |
| 随页面切换 | 由当前内容页提供深浅偏好。音乐按播放器主题，文件和应用网格按自身主题。通过真机验证的外部应用可配置深浅偏好。 |
| 运行态透明度 | 桌面态栏底色 100% 不透明。应用在右侧运行时，栏底色从 **约 82% 不透明度** 开始试，图标、文字和焦点保持清晰。背景使用当前页面提供的底色或装饰背景，避免将交互控件放到左栏下面。根据真机对比度调整透明度，无需实时截图或模糊。 |

所有可操作目标至少 48 × 48 dp。交互反馈覆盖默认、按压、已选、键盘焦点和不可用状态。启动失败在当前界面给出原因和可继续的操作。[Android 触控尺寸](https://developer.android.com/guide/topics/ui/accessibility/views/apps-views) · [Android 电视焦点状态](https://developer.android.com/design/ui/tv/guides/styles/focus-system)

## 右侧应用运行边界

| 内容 | 实现与验收 |
|---|---|
| 音乐 | 复用 HomeView v0.1.5 的网易云音乐页面（`frame/hv/music/`）、播放与登录逻辑及所需 Java 支撑。点「音乐」直接在右侧渲染真实页面，左栏常驻。独立音乐 APK 直接打开全屏播放器，两个包各自维护登录、队列和进度。验收扫码、选歌、播放、切歌、歌词、切 Tab 后继续播放，以及返回时恢复当前曲目和实时进度。音乐页离开前台且空闲约 20 秒后释放 WebView，适用于切换 Tab 或打开外部应用。保留选中的 Tab，回到音乐页按需重建播放器，恢复曲目、队列与进度。播放、等待播放、扫码时暂缓释放。 |
| 文件与 APK | 在右侧提供可操作的文件页，浏览经系统授权的目录并打开文件。首次取目录权限、系统安装确认及其他系统授权界面按系统实际行为过渡，返回后恢复原目录。 |
| 米家、原生设置、第三方应用 | 优先实测右侧运行。普通 Launcher 在 Android 9 上缺少通用的公开跨应用嵌入 API。真机通过 ADB 请求自由窗口时，系统设置、系统文件管理和 HV 仍以全屏打开，米家深链也转入全屏的小米原生 Launcher。详情见下方。后续只有通过启动、触控、子页面、返回和退出验证的外部应用才标记支持右侧运行。 |
| 外部应用全屏回退 | 用户已接受。外部应用未通过右侧运行验证时采用全屏启动。安卓返回退出该应用或按 HV 背键后，恢复 Launcher 先前的页面、滚动位置和焦点。Mico 的原生 HOME 会接管系统返回，因此米家额外提供「返回桌面」悬浮按钮，用户可在系统授权页启用；通知栏也有同一返回动作。回到 Vibe 时移除返回入口。 |

Android 9 AOSP 的 `ActivityView` 属于隐藏接口，创建需要系统输入转发相关权限。较新的公开跨应用嵌入从 Android 13 起可用，还需目标应用授权。窗口能力和应用能否启动需分别实测。[Android 9 AOSP ActivityView](https://android.googlesource.com/platform/frameworks/base/+/android-9.0.0_r3/core/java/android/app/ActivityView.java) · [ActivityOptions](https://developer.android.com/reference/android/app/ActivityOptions#setLaunchDisplayId(int)) · [Android 跨应用嵌入](https://developer.android.com/develop/ui/views/layout/activity-embedding#cross-application)

完整手测步骤及当前固件限制见[在家验收单](../acceptance/pro8-manual.md)。

## 2026-11-29 真机预检（历史记录）

设备固件为 Android 9 / API 28、构建 924，安装 HV v0.1.5（179）。设备功能列表未报告辅助显示 Activity 或自由窗口支持。以下测试从 ADB 请求自由窗口（windowing mode 5），并读回前台 Activity 和窗口状态。

| 测试对象 | 观察结果 |
|---|---|
| 原生安卓设置 | `com.android.settings/.Settings` 启动成功，窗口为全屏 1280 × 800。 |
| 系统文件 | `PickActivity` 和通过 HV 同款 BROWSE 请求启动的 `FilesActivity` 均成功打开，窗口为全屏。 |
| 内置米家 | HV 使用的 `mico://launcher/miot` 可解析到小米 Launcher 的 `SchemaActivity`，再次单独请求后，前台为全屏的 `AppCategoryListActivity`。深链能唤起小米应用，仍需从原型确认能否一步抵达米家设备列表。 |
| 已安装 HomeView | 直接启动 HV 主 Activity 时进入全屏。网易云右侧页面以复用源码实现，仍需制作原型验证。 |

核对了 HV v0.1.5 的[音乐页面](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/frame/hv/music/index.html)、[网易云播放脚本](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/frame/hv/music/netease-playback.js)和[网易云客户端](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/android-launcher/src/dev/pro8/homeview/direct/NetEaseClient.java)。原页面有 HTML 音频播放与宿主依赖，当前实现由两个应用复用页面源码，分别提供嵌入与全屏入口。[HV 米家与文件启动代码](https://github.com/wegooo-cell/x08A-HomeView-Pro8/blob/v0.1.5/android-launcher/src/dev/pro8/homeview/direct/HomeActivity.java)

## 确认与真机验收

1. 确认参考图的栏宽、图标与文字比例，以及左栏基础 Tab 可排序、可追加应用的规则。
2. 验证已接受的全屏回退，包括米家和设置返回后的页面恢复。音乐和内置文件页的右侧运行仍需真机通过。
3. 真机检验深浅切换、运行态透明度、长标签、Tab 超出屏幕、重启后排序、键盘焦点、播放不中断、文件授权与 APK 返回。另外验证常用应用新增、排序与卸载回收，天气无缓存和断网状态，以及清理前后的实际读数与音乐不中断。对可嵌入的外部应用记录窗口、输入、子页面和恢复结果。
4. 按本版规范实现首个并存原型，依据真机结果校准尺寸和交互。
