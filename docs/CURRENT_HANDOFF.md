# 当前交接 · Pro 8 Launcher 与独立音乐

## 2026-12-18 · Aico Cast Mac 0.8.4/19

Mac 会先等现有 ADB 密钥可读。已识别的 Pro 8 进入 USB 待授权时，菜单提示确认授权并定向重试，轮询会继续等待授权，ADB 冷启动单次枚举最多 8 秒。已在本机整机重启（Fri Dec 18 22:24:44 2026）后验证 LaunchAgent 自动启动、X08A 924 USB 自动连接以及 SurfaceFlinger 持续呈现。Mac 已在日常路径 ~/Applications/Aico Cast.app 通过验收。Android 兼容包为原签名 0.8.2/17。[验收与回退](acceptance/aico-cast-0.8.1.md#aico-cast-mac-08419--整机重启自动连接)

## 2026-12-18 · 整机重启后 Cast 连接排查

本机 Mac 0.8.3/18 由 LaunchAgent 单实例启动。21:55:33 ADB 37.0.1 已枚举 USB 上的 X08A，但读取 `~/.android/adbkey` 被拒，设备一直是 `unauthorized`。同一 AppPorts Android 数据卷先挂在 `/Volumes`，21:55:50 才重挂到 `~/.android`。ADB 命令返回成功时仍可能没有已授权设备，Mac 将这类设备过滤后显示「等待 Pro 8 通过 USB 接入」，Pro 8 手动重连也无法建立尚未就绪的 ADB reverse。

仅重启 ADB 会被正在轮询的旧进程用 2 秒命令超时再次打断，日志出现 `Broken pipe`。挂载稳定后重新加载原 LaunchAgent，ADB 首轮冷启动成功，X08A 固件 924、Android 0.8.2/17 恢复自动连接，USB reverse 存在且 SurfaceFlinger 呈现时间戳持续增长。此次恢复属于现场处理，登录时依赖挂载就绪的问题待修。

## 2026-12-08 · Aico Cast Mac 0.8.3/18

本机日常入口为 `~/Applications/Aico Cast.app`，用户级 Aqua LaunchAgent 保留，已移除指向同一包的「登录时打开」项。Mac 0.8.3/18 在启动前加每用户单实例锁，自动连接的 ADB 首查每次最多 8 秒，失败后按 1、2、4 秒间隔重试。已原位更新，ADB 服务从冷态由 LaunchAgent 拉起后自动连接 X08A 924，SurfaceFlinger 回读持续呈现。Android 在装 0.8.2/17 与发布 APK 逐字节一致。[验收、发布包与回退](acceptance/aico-cast-0.8.1.md#aico-cast-mac-08318--单实例与自动连接重试)

2026-12-04 · [Cast 后续优化计划](plans/pro8-cast-optimization.md)开始收集条目。首项是从 Pro 8 的现有来源列表选择应用窗口时，自动将该窗口移入扩展屏，待其他优化项汇总后统一实施。优化验收沿用已有证据，人工只确认改动中必须现场观察的行为。

2026-11-30。本轮按用户要求将余下的真机验收交给用户。软件已构建，双包此前在 X08A 固件 924 上安装并回拉比对成功。项目后续覆盖 X08A、LX04 及其他应用；本次交付针对 X08A。接续入口为[工程约定](../AGENTS.md)、[手动验收表](acceptance/pro8-manual.md)、[开发计划与历史实测](plans/pro8-lightweight-launcher.md)和[视觉规范](design/pro8-launcher-visual-interaction.md)。

## 2026-12-04 · Cast 优化 O0/O1 评审

核验本地与实际远端 dev/deck 均为 2c68bf8。在独立 codex/cast-optimization 工作树使用主工作树完整计划副本。X08A 924 当前 APK、固定 Mac 入口均为原签名 0.7.0/13，配对回读一致；0.7.1/14 定版归档严格校验，仍供后续同机对照。基线离线检查和 30 次合成重进通过。已交付 [1280×800 交互稿](design/pro8-cast-optimization-review/index.html)、[设计说明](design/pro8-cast-optimization-review/README.md)、[协议与兼容矩阵](design/pro8-cast-optimization-review/protocol.md)及 [O0/O1 证据与预算](acceptance/pro8-cast-optimization-o0-o1.md)。控制台前台 924 系统触区已读回，Cast 沉浸态边缘、真实四触点、搜狗回调和新交互性能留作真机验证，四指默认关闭。等待用户确认设计与 Logo 后进入 O2，人工验收统一在最后，合并、推送、部署分别等明确授权。

## 2026-12-04 · Cast 优化 O1 第二版

复看工作树本地原片 uu-recording.mp4。第二版改用半透明鼠标形状，左键点按／连点／按住滑动，松手释放；右键、可点按的滚轮、相对指针区和浮窗把手各自分流。Dock 新增三枚可编辑键位。Logo A 增大主体，大尺寸实心前屏镂空两个 AI 几何，小尺寸使用单色实心前屏。评审包含雾面烟灰、实色石墨和珐琅亮边，推荐雾面烟灰。浏览器已通过比例与安全区、鼠标触点、快捷键持久化和 Logo 大小尺寸检查。原片独立保留本地。当前等待第二版确认，生产实现按 O2 门禁，合并、推送和部署继续分别等授权。[第二版交互及预览](design/pro8-cast-optimization-review/README.md) · [原片与鼠标状态机](design/pro8-cast-optimization-review/mouse-reference.md) · [材质与真机口径](design/pro8-cast-optimization-review/materials.md)

## 2026-12-04 · Cast 优化 O1 第三版

原型按补充操作要求更新：左键拖拽时浮窗与触点同步移动，并驱动远端拖拽；滚轮按住可在两轴滚动；中央较低按键和下半区仅移动浮窗。连体 Dock 取消底面遮罩，统一图标与文字，保留三枚可编辑键位。「更多」为画面、声音、输入与显示、连接与快捷键四组，声音在操作中心直接开关和调音量。Logo A 把扩大的镂空居中，保留两屏断点，提供雾青、钴蓝、暖瓷。隔离浏览器通过交互和静态检查，已导出七张原尺寸预览。等待第三版确认后进入生产实现，人工验收和签名候选按原计划。[第三版](design/pro8-cast-optimization-review/README.md) · [Logo 规范](design/pro8-cast-optimization-review/logo.md)

## 2026-12-04 · Cast 优化开发前补充

独立保存沉浸态顶部快捷栏「自动／固定上方／仅侧边」，继续守系统区和 FIT。三枚可编辑键的空位从 Dock 布局移除，增加 Mac 操作、Control Deck 及已登记应用 ID。原型在三种策略和零到三枚自定义键下走过几何和动作回归。原片保留本地，等待明确设计确认后进入生产实现。[开发前补充稿](design/pro8-cast-optimization-review/README.md)

## 2026-12-04 · Cast 优化 UI 校对

Logo A 两处镂空同高、顶底水平对齐，收紧间距并以组合外框居中。操作中心与二级菜单统一 48 dp 控件、8 dp 间距、16 dp 面板内边距。标题、可滚动正文和底部操作分区，避免侧边 Dock 或 IME 状态下重叠。浏览器复核 12 个菜单 × 4 种布局，已导出正常和键盘展开预览。等待明确确认后进入生产实现。[UI 校对稿](design/pro8-cast-optimization-review/README.md)

## 2026-12-04 · Cast 优化操作与图标

Mac 操作改为桌面／窗口／电源紧凑分组，按键宽度对应 2／2／3 列。关闭和返回采用轻量图文，仍保留 48 dp 触区。操作中心的仅观看在原位开关并更新状态。Logo 增加极光和霞光静态多彩背景，两者复用相同图形。原型回归 44 组菜单布局和控制路径，等待设计明确确认。[操作与图标评审稿](design/pro8-cast-optimization-review/README.md)

## 2026-12-04 · Cast 霞光 Logo 镂空选款

使用已选霞光底色，三档同步放大三角、收细斜条，斜条两边使用三角右斜边的斜率，保持全高间隙一致、两块镂空等高居中。已核验 32 pt 双形可分辨。菜单栏模板单独放大轮廓，前屏留小三角，16／18 pt 像素和亮暗背景均已核对。用户已选定霞光 C；菜单栏三角由 24×24 增至 30×30，并按外接框对齐前屏矩形中心，后续以这套图形制作生产图标。[选款对照](design/pro8-cast-optimization-review/previews/logo-dusk-variants.png)

## 2026-12-04 · Cast 优化进入生产实现

用户明确确认开发。远端基线仍为 2c68bf8，批准稿为 42e3b5f，实施在 codex/cast-optimization 独立工作树。定稿采用霞光 C、单色菜单栏居中三角、自适应 Dock 和末版鼠标、快捷键与操作中心。布局与交互以[最终评审稿](design/pro8-cast-optimization-review/README.md)为准；VC2 以[焦点输入契约](design/pro8-cast-optimization-review/protocol.md)为准。部署、合并和推送分别等授权，人工验收统一放在最后。

## 2026-12-05 · Cast 优化签名候选

0.8.0/15 生产源码 52015a8 已在独立分支实现并构建。旧定版基线 2c68bf8。Mac 扩展窗事务和归位、FIT、Dock 与浮窗、焦点事务、霞光 C 和菜单栏尺寸均已进入候选。签名与指定要求已验证，隔离 field_auto 通过，新 VC2 矩阵及 30 次合成重进已跑。配对回退 0.7.1/15 APK 与原 Mac 0.7.1/14 已归档。X08A 924 和 Mac 固定入口仍是 0.7.0/13。待授权安装双端后做同场景性能与最终人工验收，四指仍关闭。合并和推送继续分别等授权。[变更、证据与成对回退](acceptance/pro8-cast-optimization-results.md)

## 2026-12-05 · Cast 优化 924 第一轮对照

按授权先安装 0.7.1/14 再安装 0.8.0/15，回拉逐字节一致，固定 Mac 路径严格验签。当前固定 Build 和 X08A 已换为 0.8.0/15。同机标准合成源实显中位 30.02→30.02 FPS，Android PSS 26.82→30.22 MiB；真实动态窗 28.58→28.82 FPS，PSS 27.52→31.36 MiB。鼠标双轴滚动、跟手拖拽和释放、仅观看恢复、英文与搜狗选词和取消均有实际回读。自动移窗在当前单活动显示器拓扑回退，探针观察到创建扩展时原主显示器掉线，需搭配实体屏复验。现场断过 ADB，重新插拔已恢复。四指保持关闭，真实触点和其余人工项仍依最终手测；回退件待需时使用。仓库分支的合并与推送待授权。[实测、证据与回退](acceptance/pro8-cast-optimization-results.md)

## 2026-12-05 · Cast 16:9 与悬浮 Dock 修复

把沉浸态隐藏的状态栏与实际安全区分开计算。X08A 924 回读 16:9 的画面为 [0,56][1280,776]，上方 Dock 居中、底部保留 24 px。悬浮栏已确认收起入口和展开键都能拖动，拖动不触发键。仅更新 0.8.0/15 Android APK，Mac 仍用配套固定入口。修正版 APK 哈希为 854b11e27e588052654e26a14419d0501f7213a69e006b260d68c3d43fb7c556。待人工验证场景见[用户清单](acceptance/pro8-cast-optimization-user-checklist.md)。

## 2026-12-06 · Aico Cast 0.8.2

鼠标下半区拖动同步移动浮窗与远端指针，保持指针移动事件。中央把手仍只移浮窗，左键沿用按住拖拽。X08A 924 和 Cocoa 已回读同一次下半区滑动的两端位移均为 −84、−42，中央把手复验只改变浮窗。全量离线回归通过。0.8.2/17 已覆盖 X08A，Mac 固定入口同签名更新、由原 LaunchAgent 重开，0.8.1 同签名配对回退件已制备。[签名与增量证据](acceptance/aico-cast-0.8.1.md#aico-cast-08217--下半区跟手补正)

## 2026-12-06 · Aico Cast 0.8.1

投屏应用更名为 Aico Cast，包名与签名沿用。实际安装路径迁至 /Applications/Aico Cast.app，用户级 LaunchAgent 登录启动并异常重启，已验证新 PID 与 USB 映射恢复。X08A 924 回拉在装 0.8.1/16，验证鼠标新区、快捷声音与真实音轨、无输入框的搜狗选词和关闭复位、受控自目标回镜像、文字优先 1920×1080 硬解。待下次实体主屏拔下并接入 UU 的真实拓扑复验。项目本地使用新入口，旧配对与 Android 0.8.0/16 回退仍有归档。[构建、授权、审计与验收](acceptance/aico-cast-0.8.1.md)

## Cast Phase 总览 · 2026-12-03

| Phase | 工作内容 | 当前进度 |
|---|---|---|
| 0 | 新版回归、设备与性能基线 | 完成 |
| 1 | 会话治理、重连、输入释放、诊断与协议冻结 | 完成并集成 |
| 2 | 操作中心、画面视口、来源/画质/音频控制 | 完成并集成 |
| 3 | 虚拟触控、鼠标、键盘、输入法与剪贴板 | 完成并集成；现场验收余项转最终清单 |
| 4 | 来源、画质、音频、窗口操作与稳定性 | 完成并集成；实体扩展屏等现场余项待验 |
| 5 | Control Deck、快捷控制与 Launcher 入口 | 实现及真机测试完成；已集成，人工验收余项转 Phase 7 |
| 6 | Agent 状态、工作空间与受控终端 | 候选 0.7.0/13 已实现并测试；待用户验收及集成 |
| 7 | AOA/帧率实验与跨阶段最终验收 | 待执行；承接前序现场余项及 Phase 5/6 人工验收 |

Phase 5/6 证据、限制和当前门禁分别见[Phase 5 结果](acceptance/pro8-cast-next-phase-5-results.md)、[Phase 6 结果](acceptance/pro8-cast-next-phase-6-results.md)及[最终验收清单](acceptance/pro8-cast-next-acceptance.md#最终验收清单)。

## 2026-12-03 · Phase 5 Control Deck 候选 0.6.0/12

已核验 Phase 4 双端源码、签名、X08A 回拉及已批准的门禁决定，从实际集成 `237b434` 建立 `codex/cast-phase-5` 与 `aico-deck-cast-p5`。双端实现 `9f356ef`，最终 Mac 发行至 `7a78ed4`。Launcher 通过已有应用列表和固定项打开原生 Control Deck。真机确认 USB 纯控制、按应用记录来源/画质/输入、可编辑快捷键、Mac 应用启动/定位与音量、全屏投屏和返回释放。设备在装同签名 APK 回拉一致，Mac 运行入口仍为主工作树 `Build/Aico Deck Cast.app`。APK 65,963 B，Mac ZIP 228,101 B。同机三轮标准档两版实显中位数均为 30.00 FPS，Android PSS 从 27.41 降至 26.16 MiB。[Phase 5 实施与验收](acceptance/pro8-cast-next-phase-5-results.md)

最终签名包完成标准档 1,800.71 秒连续实显，31 次取样同一 USB 会话。常驻探针 30 轮均显式重进出帧，Mac 连接最慢 0.399 秒关闭，设备视频层最慢 1.839 秒释放。Launcher 的临时固定和排序已还原。Phase 5 留在独立分支待用户验收，Phase 6 以 T22、T23、T31、T32 与本阶段 T30 证据经用户验收、批准集成本地 `dev/deck` 为启动条件。实体副屏、实体拔插、同拍、触控及共存等前序现场项按[最终验收清单](acceptance/pro8-cast-next-acceptance.md#最终验收清单)接续。

## 2026-12-03 · Phase 4 集成与最终验收

复核 Phase 3 的源码集成、签名、回拉与用户验收决定后，沿用已从 `183ddba` 建立的干净工作树 `aico-deck-cast-p4` 与分支 `codex/cast-phase-4`。0.5.0/11 双端候选见 `863a84e`，固定 Mac 入口已按原签名更新，X08A 在装回拉一致。阶段范围为来源、画质、音频及前台 Mac 操作。真机已确认搜索、四档切换、静态画面响应、窗口最大化／最小化／恢复及窗口失效后的镜像恢复。当前 Mac 拓扑启用扩展时只剩短时虚拟主屏，候选拒绝继续并恢复镜像。用户确认本轮没有实体显示器条件，独立扩展屏待复验。最终包同机三轮标准档实显 30.08 FPS，接收端 PSS 增量 0.39 MiB。30 轮退出与显式重进均出帧，最长视频层释放 2.748 秒。Mac 本机静音时 Pro 8 音轨保持活动，退出恢复本机出声并释放音轨。真实动态窗口标准档连续实显 7,200.73 秒，121 次取样和同一 USB 会话均通过，实显中位数 29.11 FPS。

用户批准将 Phase 4 集成本地 `dev/deck` 并取消 Phase 5 启动门禁。Phase 5 从本次实际集成提交独立启动。实体副屏、物理 USB、真实触控、同拍、Launcher 共存及其他现场余项统一转入 [最终验收清单](acceptance/pro8-cast-next-acceptance.md#最终验收清单)。[Phase 4 实施与验收](acceptance/pro8-cast-next-phase-4-results.md)保留签名产物、测试结果和回退信息。

## 2026-12-03 · Phase 3 验收与 Phase 4 接续

用户确认双端 0.4.2/10 个人验收通过，批准集成本地 `dev/deck`。画面 P95 上限改为 160 ms，52 组实拍为 158.07 ms，通过。触控以真实操作体验验收，取消数值门禁；音画偏移专项移到 Phase 7 的 T19。旧样本和历史判定保留在下方及对应报告。Phase 4 从该实际集成提交建立 `codex/cast-phase-4` 和 `aico-deck-cast-p4`。[Phase 3 验收决议](acceptance/pro8-cast-next-phase-3-results.md#phase-3-验收决议与集成) · [Phase 4 实施准备](plans/pro8-cast-next-phase-4-preflight.md)

## 2026-12-02 · Phase 3 X08A 授权接续

X08A 924 重获 ADB 权限后，0.4.1 双端已完成真机各三轮实显对照，标准档实显中位数维持 30.00 FPS，接收 PSS 增加 0.33 MiB。924 搜狗电视输入法首次进入的焦点时序问题已修复为接收端 0.4.2/10，Mac 固定入口现也运行同签名 0.4.2/10，并修复窗口中心覆盖时提前释放拖拽。X08A 安装回拉匹配，设备上从菜单一次唤出搜狗键盘、实际点选「你好」并回读真实 Cocoa 文本。最终双端同机三轮实显中位数 30.00 FPS，Android PSS 27.57 MiB。30 轮显式重进通过，最长释放视频层 2.042 秒，有声锁屏后三条媒体资源均在 1.409 秒内释放。用户五次实体拔插的旧计时误读重连前帧，后续使用新 UsbStart 后实显校验，双端 0.4.2 五轮实体 USB 首帧 0.588–1.641 秒，T03 通过。T04 已核验焦点丢失抬手、实际撤权断开媒体及恢复，撤权瞬间仍持键分项待测。T07 已用界面层实际呈现时间戳完成 30 次采样，P95 61.59 ms。T08 单屏实体手指四角及黑边通过，用户现场缺第二块 Mac 显示器，独立双屏负坐标仍待条件。T30 MiShare 原片已分析：画面 52 组 P95 158.07 ms，超过 150 ms；触控片无法可靠标定接触帧，声光片有双起音，两个量化分项均待补证。用户将 Phase 3 连续运行门槛调整为 10 分钟，最终双端真实动态窗口连续实显 600.73 秒已通过，11 次呈现时间戳均推进，FPS 中位数 29.34。Finder 直接触控手测已由用户确认。用户已确认浏览器直接触控和触控板均可点击与双指滚动；已确认同屏并排时即使 Codex 在前台，露出的网页仍可滚动，Codex 无误操作。虚拟中键打开新标签及锁定左键选字、释放已由用户确认。用户补测拖窗与缩放分流、键盘与 Emoji、双向剪贴板及仅观看通过，提出键盘展开后按光标位置调整画面的体验改进。现场用例和下一阶段门禁继续见 [Phase 3 验收记录](acceptance/pro8-cast-next-phase-3-results.md#adb-恢复后的-x08a-924-验收)。

## 2026-12-02 · Aico Deck Cast Phase 3 候选 0.4.1/9

核对本地 `dev/deck` 的实际集成提交 `7f8e339`、Phase 2 两端源码、固定 `Build` 有签名产物及 X08A 回读后，从该提交建立 `codex/cast-phase-3` 和 `aico-deck-cast-p3`。候选完成三种鼠标模式、锁定拖拽、虚拟键盘、IME、剪贴板和 VC2 可选能力。Mac 正式签名候选在固定入口通过 Cocoa 键鼠回执及含中文、Emoji、组合字符、换行和长文本的精确回读，待真机验收期间固定入口已恢复 0.4.0。Android APK 49,579 B，Mac ZIP 181,771 B。[实施、回归、性能与产物](acceptance/pro8-cast-next-phase-3-results.md)

X08A 在两轮 Phase 2 基线采样后丢失 ADB，恢复识别后的诊断实例报未授权。候选 APK 尚未安装。待恢复 USB 调试授权后补齐三种模式与真实应用、IME 防遮挡、双向剪贴板、前序现场项、同机三轮和长稳验收。Phase 4 以这些验收完成及 Phase 3 经批准集成为前置。

## 2026-12-02 · Aico Deck Cast Phase 2 集成 0.4.0/8

用户批准将当前交付集成本地 `dev/deck`，已从 `70eb65d` 快进至 Phase 2 验收提交 `c4afe21`，包含双端源码 `d94d819`、`e628312`。固定 `Build` 内的 Android APK 与 Mac ZIP 已逐字节比对通过，保留原签名产物及阶段证据。

T03 实体拔插、T04 拖拽撤权、T07 操作中心实显响应、T08 实体屏触控及跨屏坐标、T30 同拍量化及两小时长稳转入 [Phase 3 验收接续](acceptance/pro8-cast-next-acceptance.md#phase-3-验收接续)，均不作为 Phase 3 启动门禁。后续从含本节和验收调整的实际集成提交创建独立 Worktree。以下段落保留集成前状态。

## 2026-12-02 · Aico Deck Cast Phase 2 候选 0.4.0/8（集成前）

以本地 `dev/deck` 的集成提交 `70eb65d` 为基线，沿用 `codex/cast-phase-2` 与独立 Worktree。双端候选为 `d94d819` 加 `e628312`。X08A 924 同签名更新并回拉一致，Mac 原签名和固定 `Build/Aico Deck Cast.app` 已复用。原生操作中心、视口、仅观看、显示器／窗口／扩展屏、20/30 FPS 档、声音开关与诊断均已实现。Phase 2 代码保留在独立分支。

X08A 真机回执覆盖工具防透传、设置保留、视口与黑边、仅观看与恢复、切档、扩展屏、诊断、静音和有声锁屏。标准合成源同机三轮实显中位数 30.00 FPS，Android 活动 PSS 29.05 MiB，较 0.3.4 增加 1.32 MiB。最终签名候选 30 轮退出和显式重进通过，连续投屏 30 分钟的 31 次实显采样为 29.69–30.08 FPS。APK 为 37,291 B（+8,192 B），Mac ZIP 为 167,871 B（+4,392 B）。验收与回退详见 [Phase 2 实施结果](acceptance/pro8-cast-next-phase-2-results.md)。

当时计划在关闭 T03 实体拔插、T04 拖拽撤权、T08 实体多屏负坐标及 T30 同拍量化后启动 Phase 3。当前安排以上方集成记录为准。

## 2026-12-02 · Aico Deck Cast Phase 1 集成

用户批准集成当前 0.3.4/7。本地 `dev/deck` 从 `414c06d` 快进至 `5a2f761`，包含 `3558069` 双端源码，冻结 VC2 v1 / `0x000f`。主工作树已有交接和历史验收记录已保留。Phase 2 基于包含本节和冻结记录的集成提交创建独立 Worktree。X08A 亮屏锁屏的视频停止与显式重进三轮通过，T02 有声锁屏、T04 撤权复验、T30 量化与长稳纳入 [Phase 2 手测接续](acceptance/pro8-cast-next-acceptance.md#phase-2-手测接续)。

## 2026-12-02 · Aico Deck Cast Phase 1 候选

获批后 Phase 0 已集成到本地 `dev/deck` 的 `414c06d`，Phase 1 在独立分支 `codex/cast-phase-1` 和 `aico-deck-cast-p1` 开发。候选提交 `3effdef` 的双端 0.3.3/6 实现新版协商、前台停止、有限重连、过期输入丢弃和有界本地诊断。X08A 924 已同签名升级并回拉一致，Mac 在原固定路径运行候选。合成源三轮两版均为 30.00 FPS，真机 30 轮重进无持续资源增长；退出综合回读有 11 轮超过 3 秒，待拆分计时。

macOS 已确认旧录屏授权的签名要求与 0.3.3 不匹配，真实桌面、窗口、系统音频和相关输入释放仍待 Mac 手动授权；USB 五轮物理拔插及逐轮首帧时间待验。候选暂不集成，Phase 2 等待核心回归、T02–T06/T30/T31 和双端协议冻结通过。构建签名、包体、回退副本和详细验收见 [Phase 1 实施与验收](acceptance/pro8-cast-next-phase-1-results.md)。

### 2026-12-02 · 0.3.3 授权后实机接续

`window-fix` 固定路径已复验真实整屏、窗口五种手势、遮挡、黑边、关窗回整屏及系统音频。USB 五轮物理拔插全部通过，ADB 在线至首帧观察为 0.673–1.556 秒。常驻探针并行采样的五轮有声退出均在 3 秒内释放，最慢 Mac 对端关闭 0.397 秒、音频释放 0.879 秒、视频层消失 1.428 秒。动态撤销辅助功能时媒体对端断开并保留 USB，用户已恢复辅助功能；真机拖拽期间断线收到抬手。实际诊断导出和双端传输异常回归有据。留在 Phase 1 候选，复验余项与启动条件见 [授权后验收](acceptance/pro8-cast-next-phase-1-results.md#2026-12-02--授权后真实整屏与有声退出复验)。

### 2026-12-02 · 统一 Build 位置与开发签名

主工作树 [Build](../../aico-deck/Build/) 集中存放 0.3.3/6 的 Mac App、Mac ZIP 和 X08A APK。Mac 以 Phase 1 同一份源码 `3effdef` 使用本机验证过的 Apple Development 身份重建，保持 Bundle ID `local.aicodeck.mac.cast` 与 Team `GF3CW7827F`。严格验签、ZIP 完整性及与前期签名验证包双向匹配通过。Mac ZIP 163,068 B，SHA-256 `1d07ecbf3811a9f0b3e81783e2d68f3dae70aba36281956c1703bea092038dac`。APK 29,099 B，与 X08A 回拉原件逐字节一致，SHA-256 `1dd69af4b1d01d7aaadf25853451525f998da5b91d7825d650eb44d4f44d472b`。

后续用 `VIBE_MAC_SIGN_IDENTITY` 和 `VIBE_CAST_BUILD_DIR` 先隔离构建，严格验签并核对新包符合 `Build` 已授权应用的指定签名要求，再退出应用、原位替换并重开。由旧 ad hoc 版迁移到开发签名时已完成该固定路径的一次授权。原版 0.3.3/6 → 同签名验证版 0.3.3/6.1 → 原版 0.3.3/6 的三次实机验证均出真实画面、播放 Mac 系统音频并收到 Cocoa 触控回执。两包内容和 CDHash 不同，覆盖及恢复过程无需重新授权，最后运行 `Build` 中的 0.3.3/6。六份冗余安装副本已移入废纸篓，带验收证据的原始 ZIP、独立签名试验结果及成对回退包仍由对应阶段保管。

### 2026-12-02 · T02、T30 手测及 T04 拖拽中撤权

用户手测 T02 约 3 秒暂停，亮屏时自动恢复，同一连接保持停止的条件未通过。T30 用户报告通过，待原片与量化数值。另报 Pro 8 控制时 Mac 其他显示端的鼠标偶发消失，待复现定位。T04 现场拖拽中撤销辅助功能，约 0.60 秒停止媒体，但 Cocoa 未收到抬手，输入释放仍失败。用户已恢复授权，`Build` 原版 0.3.3/6 的画面、音频和触控通过回归。Phase 2 保持等待。原始证据和判定见 [授权后实测](acceptance/pro8-cast-next-phase-1-results.md#2026-12-02--t04-拖拽中撤销辅助功能)。

### 2026-12-02 · 0.3.4/7 会话收尾候选

`3558069` 已以原证书部署到主工作树 `Build`，协议帧保持。X08A 三轮熄屏亮屏和系统设置返回均要求手动重连；独立 Surface 销毁和无 `DUMP` 进程启动拒绝均已实测。Mac 输入改用独立 Quartz 事件源；真机拖拽撤权约 0.39 秒关闭媒体，Quartz 左键回读为松开，Cocoa 目标仍未收到 `UP`。授权已恢复，0.3.4/7 实测画面、音频、触控正常。多显示器鼠标现象仍待双显示器环境。回退副本、哈希与实测细节见 [0.3.4 验收](acceptance/pro8-cast-next-phase-1-results.md#2026-12-02--0347-会话收尾候选)。

用户确认 T04、T30 一并移至 Phase 2 验收，取消这两项的启动门禁。T04 保留 0.3.4 拖拽撤权后无目标抬手的结论，T30 保留用户手测通过、量化待补的状态。Phase 2 仍待 T02 独立锁屏复验、其余准入核验、双端协议冻结和 Phase 1 集成。采样与当前门禁见 [下一阶段验收与 T30 采样](acceptance/pro8-cast-next-phase-1-results.md#2026-12-02--下一阶段验收与-t30-采样)。

## 2026-12-02 · Aico Deck Cast Phase 2 准入审计

Phase 1 的 0.3.4/7 对应源码 `3558069`，验收与计划最新提交 `5a2f761` 仍仅在独立分支。本地 `dev/deck` 为 `414c06d`，GitHub 为 `3e6612c`。已核对在装双端与隔离重建源码一致，重跑 VC2 传输与 30 轮合成重进通过。X08A 924 亮屏 Mico 锁屏三轮的 Mac 媒体断开均在 0.35 秒内，Pro 8 视频层在 1.14 秒内消失，保持停止并可显式重进。锁屏前试音未取得活动 AudioTrack，锁屏的有声音频释放仍待复验。设备已恢复原熄屏与 USB 映射。

Phase 2 暂缓，等待 T02 收口、VC2 双端契约冻结及用户批准集成 Phase 1。T04、T30 按既定决定在 Phase 2 验收。候选分支和路径空闲，创建时以核对过的集成提交为准。包体、取证和后续需求矩阵见 [Phase 2 准入审计](acceptance/pro8-cast-next-phase-2-results.md)。

## 2026-12-02 · Aico Deck Cast Phase 1 准入复核

Phase 0 的 0.3.1 已在 X08A 924 关闭窗口触控和保持 USB 时手动重进两项核心阻塞，0.3.2 又完成窗口填充、尺寸变化触控及关窗回整屏专项复验。本轮核对设备在装 0.3.2/5 及真实产物，隔离重建双端并验证签名。APK 25,003 B，Mac ZIP 145,238 B，Mac App 磁盘占用 436 KiB。完整真机证据按版本保留，仍缺物理拔插首帧计时、同拍延迟和音画偏移的原始量化数据。

Phase 0 分支为 `414c06d`，最新双端源码为 `02162f9`，本地 `dev/deck` 仍为 `28557d0`，远端为 `3e6612c`。待获准集成本地 `dev/deck` 后，从实际集成提交创建 Phase 1 分支和 Worktree。当前会话保留，Phase 1 未改源码。需求与用例、最新 VC2 格式差异和 Phase 2 启动条件见 [Phase 1 准入审计](acceptance/pro8-cast-next-phase-1-results.md)。

## 2026-12-01 · Aico Deck Cast Phase 1 准入审计

Phase 1 暂缓。Phase 0 最新提交 `34c72f5` 已纳入用户手测，但仍仅在 `codex/cast-phase-0`。本地 `dev/deck` 为规范提交 `28557d0`，GitHub `dev/deck` 回查为 `3e6612c`。真手指整屏操作和五轮拔插有通过回报，指定窗口触控及保持 USB 时退出后手动重进均失败。拔插首帧、同拍延迟、声光偏移待量化，Launcher 共存证据不完整。已核对 X08A 924 在装 APK、复算 H0/H1 三轮数据并重建 Phase 0 双端，签名通过；正式 APK 25,003 B，Mac ZIP 136,425 B。Phase 0 关闭核心缺陷、完成回归并经批准集成后，从核对过的集成提交创建 `codex/cast-phase-1` 和 `aico-deck-cast-p1`。本轮只更新验收与交接。证据、VC2 现状、T02–T06/T30/T31 验收准备和 Phase 2 启动条件见 [Phase 1 准入审计](acceptance/pro8-cast-next-phase-1-results.md)。

## 2026-11-30 历史产物

| 开发签名 APK | 标识 | 字节 | SHA-256 |
|---|---|---:|---|
| [Launcher 0.1.9](../android/launcher/build/vibe-console-pro8.apk) | `local.vibeconsole.pro8`，versionCode 10 | 374263 | `06b61976b76ee10c9d9d20881b5e0caea800ac0a2c8e74d6f867fc2a5e631589` |
| [独立音乐 0.1.1](../android/launcher/build/vibe-music-pro8.apk) | `local.vibeconsole.pro8.music`，versionCode 2 | 345374 | `2f0fab9a8183dd321a4a2058b8040c98921453a5d15b67fe3cfecdb41c36d868` |

合计 719637 字节，约 0.69 MiB。开发主机使用 JDK 17、Android SDK Platform 34、Build Tools 34.0.0，输出目标 minSdk/targetSdk 28。项目根目录运行：

```sh
android/launcher/build.sh launcher
android/launcher/build.sh music
```

脚本支持 `JAVA_HOME`、`ANDROID_SDK_ROOT` 和 `VIBE_SIGNING_KEY`。本地默认开发签名在 build 目录；已有安装需用相同签名升级，保留这份密钥。源码复用在 [MusicPane](../android/launcher/src/local/aicodeck/pro8/MusicPane.java)，独立入口在 [MusicActivity](../android/launcher/src/local/aicodeck/pro8/MusicActivity.java)。用户已取消共享会话要求，两个包各自登录，各自保存队列和进度。

## 工作包状态

| 包 | 已有证据 | 仍需处理 |
|---|---|---|
| M0 固件与系统入口 | 924 已核对 Mico、设置、文件、安装器、输入设备及全屏回退。系统设置 APK 与两份本地镜像提取结果一致。 | 换机或换固件重新探测。LX04 目前只有设备调研和文件测速。 |
| M1 桌面 | 真机通过首页、两处固定应用、文件页浅色/首页深色、触屏拖动持久保存、方向键从栏进内容、天气离线缓存、米家返回、来源拒绝、安装取消、坏包拒绝、同签名升级保留快捷位、卸载移除快捷位。 | 指定的纯 arm64 样本拒绝、长列表/长标签和重启后体验可按手测表补验。第三方缓存进程的释放量仍受系统调度影响。 |
| M2 默认桌面与背键 | 临时启用候选桌面时，注入 Android HOME 可在 Vibe 与 Mico 双向切换。 | 924 的 PMIC 为 internal，内核扫描码 116 映射为 POWER，现有非 root 覆盖路径被拒绝。外接 HOME 键为候选，物理单击、双击、唤醒和拔线重启仍需相应环境。 |
| M3 音乐 | 嵌入版已验证真实登录与播放、封面切歌、歌词、米家/设置返回、短时焦点恢复及长期焦点让出。独立版在 Launcher 进程停止时单独启动并生成网易云二维码。 | 用户已报告音乐扫码登录通过，并卸载独立包。独立版真实播放、独立通知/返回与断网恢复可按需回归。924 关屏时 Mico 会请求长期焦点，真实熄屏续播在此前测试中失败。 |
| M4 综合验收 | 两包 APK 与设备安装版本曾逐字节一致。三次空闲退出分别在 20.4、20.3、20.4 秒释放音乐页；回首页 PSS 为 92.2、92.7、93.0 MiB。 | 已登录双包长时使用及缓存增长、原版同账号同曲对照、独立音乐实播交由用户。短时三轮结果只能说明该实验期间的表现。 |

首页「清理后台」曾在约 2.1 秒内释放本应用的空闲音乐页，播放中同一音频流保持活跃。对其他应用发出清理请求与系统实际回收分别观察。StorageStats 样本中 Launcher 代码 1,130,496 字节、数据 21,086,208 字节（含缓存 20,877,312）；独立音乐代码 1,032,192 字节、数据 229,376 字节（含缓存 81,920，未登录样本）。实际占用随账号及播放历史变化，缓存已计入数据。

## 接手顺序

优先取回手测表中的独立音乐结果、关屏时间点和异常步骤，再按复现问题修改。保留 HomeView 播放页的布局及滑动交互，歌单选择页沿用同机评估后选定的轻量样式。M2 与熄屏的后续试验应记录具体固件，不同默认桌面都可能遇到同一 Mico 焦点策略。572/595 仅做过离线镜像检查。LX04 开工时从 API 27、布局和旧 WebView 兼容性开始。安装包归档和第三方来源分别见[固件提取资料](../app/X08a固件包/提取结果)和[依赖声明](../android/launcher/THIRD_PARTY.md)。

## 2026-11-30 · 交付定位与音乐复核

用户反馈网易云扫码登录通过，已自行卸载独立 Vibe 音乐。924 真机回读显示 Launcher `local.vibeconsole.pro8` 在装且为前台，独立包 `local.vibeconsole.pro8.music` 已不在安装列表。Launcher 的「音乐」由同一包内的 MainActivity 直接创建 MusicPane，客户端、资源和播放服务由 Launcher APK 自带，日常使用可直接卸载独立音乐。两包的登录、队列和进度各自保存；需要独立入口时，0.1.1 原 APK 仍可单独安装。扫码记录来自用户，独立包卸载后的完整歌曲播放和 924 熄屏续播保留各自的验收条目。

音乐可作为相对成熟功能交付。桌面、投屏及其他探索中的功能按原型交付，后续根据实测再调 UI/UX 与扩展功能。投屏目标是让 Pro 8 成为 Mac 的屏幕和交互端。Mac 负责运行应用、采集与编码，Pro 8 显示画面、播放声音、回传手势，并可切换全屏或指定应用窗口。交互以安装好的 Mac 应用和 Pro 8 APK 为入口，Mac 应用启动后自动识别已有 USB 调试授权的 Pro 8，不需要录入投屏配对码。设计与后续验收见 [ADB 有线投屏开发方案](plans/pro8-adb-cast.md)。

## 2026-11-30 · Vibe 投屏 0.2.0

交付 [Mac 菜单栏应用 ZIP](../mac/cast/build/vibe-cast-mac.zip) 与 [Pro 8 接收 APK](../android/cast/build/vibe-cast-pro8.apk)。接收包 `local.vibeconsole.pro8.cast`，versionCode 2，已安装到 X08A 924 并回读 SHA-256 一致。日常启动 Mac 应用即可；首次授权后由 USB ADB 自动拉起 Pro 8，无投屏配对码。Pro 8 可操作 Mac 桌面并双向切换整屏与指定窗口，Mac 音频可在 Pro 8 播放。

已验证免码启动、整屏、窗口来回切换、关窗回退及设备 AudioTrack 启动。触控五种手势、黑边和 ADB 重连有同机验证。独立扩展输出、音画偏移、物理拔插及长时稳定的证据和待验项见 [投屏使用与验收](acceptance/pro8-adb-cast.md)。本次按原型交付，后续继续打磨交互、音画和接入 Mac 软件的方式。

## 2026-12-01 · 项目整理

项目名调整为 Aico Deck，本地 Git 分支为 `dev/deck`，远端为 `https://github.com/ThunStorm/aico-deck.git`。既有 Vibe 产品名、Android 包名和签名保持原状以支持覆盖升级。固件、第三方安装包、本机开发签名及构建输出保留在本地，不进入仓库。历史产物链接适用于已有本机产物，干净检出按构建入口生成；升级设备时必须使用原签名。

## 2026-12-01 · Aico Deck 重命名构建

项目目录现为 `aico-deck`。本次改名后的包使用新身份，历史 Vibe 安装、账号、排序和测试证据仍对应旧包。新版本尚未安装或进行真机验收。两套应用的数据各自保存，旧版的验收结果不可直接套用于新版。

| 新产物 | 应用标识与版本 |
|---|---|
| [Aico Deck 桌面](../android/launcher/build/aico-deck-pro8.apk) | `local.aicodeck.pro8`，0.2.0，versionCode 11 |
| [Aico 音乐](../android/launcher/build/aico-music-pro8.apk) | `local.aicodeck.pro8.music`，0.2.0，versionCode 3 |
| [Aico Deck 投屏 0.3.0 回拉 APK](../android/cast/build/phase-evidence-archive/phase-0/installed.apk) | `local.aicodeck.pro8.cast`，0.3.0，versionCode 3 |
| [Mac 投屏应用](../mac/cast/build/aico-cast-mac.zip) | `local.aicodeck.mac.cast`，0.3.0 |

四个构建入口已在改名后的目录运行成功，三个 APK 的包名和版本已回读，Mac 应用签名与 ZIP 已校验。Mac 端需要重新获得录屏和辅助功能授权。新版接收端与新版 Mac 端配套。独立音乐仍为可选交付，桌面和投屏仍处于原型阶段。

## 2026-12-01 · Aico Deck Cast Phase 0

文档包已在本地 `dev/deck` 提交（`28557d0`），Phase 0 使用独立 Worktree `aico-deck-cast-p0` 和分支 `codex/cast-phase-0`。本轮重建 Aico Deck Cast 0.3.0/3 双端，新增接收包在 X08A 924 user 并行安装并回读一致。Mac 菜单栏主机由用户授予录屏和辅助功能权限。USB 免码启动、整屏、窗口切换、关窗提示、整屏注入手势、AudioTrack 播放与退出释放均有新版证据。当前 Mac 会话显示器上的窗口触控未收到回执，需在实体屏和无遮挡场景复查。

现版 20/30 FPS 的 SurfaceFlinger 中位数为 20.00/30.00 FPS，接收进程中位 PSS 27.27/28.56 MiB。系统内屏模式为 47.12 Hz，60 FPS 两档重复断流，全分辨率档有解码队列积压证据，本机不建议推进正式 60 FPS。AOA EP0 `GET_PROTOCOL` 回包版本 2，USB ADB 保持在线。免 ADB 投屏仍为后续实验。

Phase 1 门禁未满足。窗口触控、真实手指、物理拔插、光学延迟、音画偏移及 Launcher 共存须补验证。旧 Vibe APK 保留，Mac 主机已退出。完整证据、构建产物和现场操作见 [Phase 0 实测结果](acceptance/pro8-cast-next-phase-0-results.md)。

### 2026-12-01 · Cast Phase 0 用户手测回报

实体屏场景再次复现「窗口有画面、触控完全不可用」。窗口等比适配留边是 0.3.0 的当前行为，填充模式对应 R01.05。用户确认整屏真手势与黑边通过、USB 五轮物理拔插通过，画面和触控延迟测试通过、声音同步，逐轮时间和延迟／偏移数值未回传。USB 保持连接时，退出到桌面再手动进 Cast 无法恢复，需要在 Mac 停止并重新开始自动连接。

Launcher 原本正在播放的音乐会因短时 Mac 出声暂停，Mac 停声后能自动续播。用户确认 Mac 连续出声约 30 秒后停止时，Launcher 原音乐不自动续播。待对比 Cast 归还音频焦点与 Launcher 播放页回收的日志。用户要求可单独选择 Mac 或 Pro 8 出声，并报告使用无线麦时 Pro 8 扬声器有回声。继续核查窗口输入命中、主动重进以及音频焦点／监听路径。Phase 1 门禁仍未满足，详见[用户手测复核](acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--用户手测复核)。

### 2026-12-01 · Cast 0.3.1 阻塞修复

0.3.1/4 双端已构建，X08A 924 接收端沿原签名升级并回拉一致。主动退出后保持停止，重新打开通过同一 USB 映射恢复；四轮常规重进和一次进程冷起均出帧。Mac 窗口触控已修正 Dock 显示层误挡的候选判定；本机真实窗口的无遮挡、覆盖、移开覆盖和关闭四个命中场景已验证，Pro 8 到指定窗口的完整输入链路待最终 Mac 应用的辅助功能和录屏授权生效。Phase 1 仍待该项回归。

36 秒 Mac 出声的复测在停声前记录了 Launcher 音乐页空闲回收，停声后 Cast 归还焦点。用户同意保留现有机制，不列入开发目标。窗口填充、出声端选择和无线麦回声继续随既定阶段验证。证据、产物和构建见 [0.3.1 阻塞修复与复测](acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--031-阻塞修复与复测)。

### 2026-12-01 · Cast 0.3.1 授权后真机复测通过

对 `4575bb2` 构建的同一套 0.3.1/4 复测。指定窗口的单击、双击、右键、拖拽、双指滚动均收到 Cocoa 回执；覆盖拦截、移开恢复和关窗切回通过。USB 保持连接下，4 轮常规重进和 1 轮冷起恢复可触控画面。活跃试音时退出，回读确认双端媒体资源释放，手动重开恢复整屏。以上为真机输入注入及状态回读。Phase 0 核心门禁通过，可启动 Phase 1，尚未进入。后续项目与数值缺口见[授权后真机复测](acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--031-授权后真机复测)。

### 2026-12-01 · Cast 0.3.2 窗口专项修复

双端 0.3.2/5 已构建，接收端在 X08A 924 同签名升级并回拉一致。「无线麦」实际窗口的填充显示区为 1280×800，可点「适应」查看完整窗口。关闭指定窗口后，现有 USB 会话自动恢复整屏。测试窗先后采用 360×620、780×400、320×700，9 个注入触点与 Mac 回执最大坐标误差约 1 个逻辑点。补验了只关窗口且应用保持运行、再回 Pro 8 手动重进。0.3.2 窗口触控需双端配套，未启动下一阶段。[实测及产物](acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--032-窗口铺满关窗回退及尺寸同步)

### 2026-12-02 · Mac 更新授权与无线麦回声核查

后续 Mac 更新沿用一个固定运行路径，构建 ZIP 和 QA 样本可单独归档。本机 0.3.2 目前从 `mac/cast/build/window-fix/Aico Deck Cast.app` 运行。0.3.1/0.3.2 均为 ad hoc 签名，实测新版不满足旧版的代码签名要求。查得本机钥匙串无有效代码签名身份；隔离自签试验也未取得有效身份。配置有效的 Apple Development 或 Developer ID Application 签名后，可沿用 `VIBE_MAC_SIGN_IDENTITY`，将日常运行路径一次迁移至 `~/Applications/Aico Deck Cast.app`，在该路径首次授予权限。后续确认新包满足旧包的签名要求，再原位更新，并以连续两版的录屏、系统音频和触控实测确认授权继承。[Apple 签名要求](https://developer.apple.com/documentation/technotes/tn3127-inside-code-signing-requirements)

Pro 8 扬声器播出无线麦回声已记在 [Phase 0 实测 T19](acceptance/pro8-cast-next-phase-0-results.md#2026-12-01--用户手测复核)，归入 Phase 4 的输出策略和音画方向。[正式验收矩阵 T19](acceptance/pro8-cast-next-acceptance.md) 目前包含音量、输出策略、音画偏移和焦点回归，回声尚无独立的通过条件。问题来源仍待区分，包括 Mac 监听混入系统音频和扬声器返入无线麦；当前接收 APK 无麦克风采集权限。

### 2026-12-03 · Phase 5 本地集成与 Phase 6 准入

已从 237b434 快进到 e149c9c，与 Phase 5 分支树完全一致，固定入口 APK/ZIP 哈希与阶段交付一致。用户批准启动 Phase 6，Phase 5 人工体验验收转入 Phase 7 最终清单。Phase 6 从含此决议的集成提交创建独立工作树。

### 2026-12-03 · Cast Phase 6 0.7.0/13

从本地集成提交 `78f650a` 建立 `codex/cast-phase-6` 与 `aico-deck-cast-p6`。双端候选沿原签名部署到固定 Mac 入口和 X08A 924。Control Deck 增加显式授权的 LocalAiMux 状态与 USB PTY。Mac 支持按 bundle ID 和窗口角色保存、恢复窗口布局。签名候选为 `b0a4074`，三轮标准档实显 30.00 FPS，30 轮退出重进验证视频层释放，连续实显 1,800.68 秒。T26 已通过真实 USB 与隔离 QA 主机回归，正式 App 的本机「允许本次」仍待现场确认。现有 LocalAiMux 接口提供聚合活动数，当前 Codex 桌面 App Server 通过 stdio 运行，默认代理 socket 缺失，T24 逐任务验收仍待真实来源。实现和实测记录见 [Phase 6 实施与验收](acceptance/pro8-cast-next-phase-6-results.md)。

### 2026-12-03 · Phase 6 本地集成与 Phase 7 接续

用户批准将 Phase 6 集成本地 `dev/deck`，并取消 Phase 7 启动门禁。集成使用经过验证的 `b0a4074` 双端代码及后续验收文档。T24 逐任务状态、T26 正式 App 的 Mac 本机授权移至[最终验收清单](acceptance/pro8-cast-next-acceptance.md#phase-6-转入最终验收的待办)。后续从本地集成提交建立 Phase 7 独立 Worktree。


### 2026-12-03 · Cast Phase 7 实验及最终验收

已审计 Phase 6 本地集成 `7d8a85f`、最终产品代码 `b0a4074`、固定签名包与 X08A 回拉，从实际集成提交建立 `codex/cast-phase-7` 和独立工作树 `aico-deck-cast-p7`。以原 0.7.0/13 双端做正式链路回归，实验在隔离产物运行。X08A 60 FPS 两档均断流，保留 20/30 FPS。AOA 读到协议 2，继续使用 USB ADB。独立音箱取得 USB PCM 到 AudioTrack 及退出释放的隔离验证，多指验证了现有输入取消和释放。麦克风、Mac 睡眠与 LX04 按各自现场条件验收。新增 T19 单音源声光取证页。用户确认两小时长稳通过，本轮实测保留 2,880.68 秒与 49 个同一 USB 会话的呈现样本。最终三轮有效标准档实显 30.00 FPS，另有合成源冷启后四次断开样本；X08A 有声休眠按系统事件计时最慢 0.479 秒释放，唤醒后保持停止。逐项实测、冷启与静态交互偏差、包体见 [Phase 7 结果](acceptance/pro8-cast-next-phase-7-results.md)。当前能力、自动化入口和现场步骤见 [自测手册](acceptance/pro8-cast-next-field-check.md) 与 [记录模板](acceptance/pro8-cast-next-field-record.md)。发布继续以原 P0 验收与用户批准为准。

### 2026-12-03 · Cast Phase 7 现场联测

X08A 924 上五轮实体 USB 拔插最慢 1.799 秒。原生触控基础、出声与实际音量、正式终端含物理断线清理有现场证据。Launcher 的短时音频焦点自动恢复，35 秒后未自动续播。T30 由用户确认通过并免当前版同拍量化。持键撤权剩余分项保留，已确认撤权停止媒体且左键松开。现场发现搜狗下箭头收起后黑块和控制台返回退出投屏，两项的 Android 修复分别是 `765557a`、`d26c89f`，同签名候选用户均确认通过。正式双端继续沿用原 0.7.0/13。两端的重启取消流程均已验证。仅观看和实体有声锁屏已验。Mac 实际睡眠约 10 秒后，确认须在本机解锁并点「开始自动连接」，之后恢复画面。实体 Mi Monitor 上已验证独立扩展、左右排列、移窗、触控及拔线回镜像；一次输入失效在切换仅观看后恢复，右侧复验未重现。隔离音箱与麦克风已现场取样，临时包已清理。最终源代码版本定版为 Cast 0.7.1/14，含两个现场修复；0.7.1/14 配套包已定版，源版本提交为 159ff5f，合入 dev/deck 的提交为 24a55fe。包哈希和清理记录见 Phase 7 验收记录。详见 [现场联测与定版](acceptance/pro8-cast-next-phase-7-results.md#定版-07114--2026-12-03)。
