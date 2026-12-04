# Cast 优化 · O0 基线与 O1 评审记录

2026-12-04 · O0 已核验。O1 交互稿、协议方案和验收口径就绪，等待用户确认交互与 Logo。现场人工验收统一排在实现和增量自动化之后。

## O0 · 版本、工作树与配对

| 核验项 | 结果 |
| --- | --- |
| 远端 | 实查 origin refs/heads/dev/deck 为 2c68bf841e3994a74459ae46f6f43c0896a541bf，与本地 dev/deck 和 origin/dev/deck 一致。 |
| 主工作树 | 开工时唯一修改为 docs/plans/pro8-cast-optimization.md。完整 198 行计划 SHA-256 3de294ef4aa472bd9e5e8c9984aa84bfa9def8d6487c72cdcc8c864d94ec8391，复制到从 2c68bf8 建立的 ../aico-deck-cast-optimization，分支 codex/cast-optimization。主树原件保留。 |
| X08A | 经授权物理 USB，924 user / API 28，ARMv7，1280×800 / 160 dpi，WebView 72.0.3626.121、986128 kB MemTotal、ROTATION_0、搜狗电视输入法 7.4.220402/474。Android 包 local.aicodeck.pro8.cast 在装 0.7.0/13，APK 回读与配对包相同，观察时前台为 Control Deck。 |
| Mac | Apple M4，本次系统回读只有一块 1920×1080 活动主屏，Phase 7 的 Mi Monitor 实体拓扑留作历史。当前进程从主树 Build/Aico Deck Cast.app 固定入口运行，local.aicodeck.mac.cast 0.7.0/13。Mac App 及 0.7.1 App 严格验签通过，Team GF3CW7827F，0.7.1 满足旧 App 的 designated requirement。 |
| 配对包 | 主树 Build 的 APK 及 ZIP 对应在装/运行 0.7.0/13，ZIP 内可执行文件与当前 App 一致。Build/release-0.7.1 中两端均为 0.7.1/14，与 Phase 7 定版哈希一致，作为后续同机对照。Android 两代证书指纹相同。 |
| 既有入口 | 运行 mac/cast/tests/field_auto.sh，Java 8、视口与终端测试、Swift/C 检查及 session.py 合成回归退出码 0。30 次合成重进 HELLO 到首帧 0.014–0.101 s，STOP 至 socket 关闭显示精度下均约 0 s。Swift 保留已有诊断。field_check.py doctor 回读现场版本。 |

| 配对产物 | B | SHA-256 |
| --- | ---: | --- |
| 0.7.0/13 APK | 70,059 | e72e0b3a266a947191520a10f778395049e59f250e8da3f94574119989ba485a |
| 0.7.0/13 Mac ZIP | 260,848 | f5aa3d2d0aec00ce17f4ffea7e33f4a06f76edbd18365cdbd6038c11b92d9ac8 |
| 0.7.1/14 APK | 70,059 | aa6a17941b9ce56d001f5066a6c24d157ada0825d1e95ee3f5c042a9d1b094aa |
| 0.7.1/14 Mac ZIP | 251,947 | 0dd307398cbc9cbf28d8bb0cf7de85db83fd219f28d7a48aa22e828b3c893272 |

Android 签名 SHA-256 为 9d419eaa0b5ef1b151a9b18318c1a902e10314c9c193cd24ddfc2a0e503a2af0。后续仅在用户授权更新时以原证书和 Mac 签名身份签名候选，分别核对 Bundle ID、Team、指定签名要求和版本号。O4 归档 0.7.1/14 作为源码配对回退，0.7.0/13 作为开工现场配对回退。Mac 正常退出后在固定路径原位验签恢复并复核录屏、系统音频和 AX。Android 924 user 使用同证书、versionCode 至少等于候选的仅提升构建号回退件，保留数据，安装后回拉核验及重新建立配对会话。此次没有切换双端。

## O0 · 参考与历史证据

[截图原图](../design/pro8-cast-screenshots-2026-12-04/README.md)和[项目概念图](../design/pro8-cast-ui-concept/pro8-cast-control-overlay-concept.png)均已复用。原 Chat「制定优化计划」附件 Screenrecorder-2026-12-04-14-56-17-340.mp4 实查为 1280×720、59.953878 s，SHA-256 742f08d5b1c353dbc3a35d7056a8f6e52d42a80687c87c763508866bbc93feb6。重抽帧，0–32 s 可见相对鼠标浮窗位置与按钮变化，约 36 s 起可见本机 IME／候选。录屏本体留在原会话。旧版入口、黑块和过渡画面边界见截图索引。

| 证据 | 可复用范围 | 本轮新增或触发 |
| --- | --- | --- |
| [Phase 0](pro8-cast-next-phase-0-results.md) / [Phase 1](pro8-cast-next-phase-1-results.md) / [Phase 2](pro8-cast-next-phase-2-results.md) | 现有 USB、版本、锁屏、解码与来源四档，0.4.0/8 旧控件防透传与资源释放 | 新 Dock 防透传、窗口事务和输入队列退出。媒体或 USB 实现、稳定性受影响才重复相应专项。 |
| [Phase 3](pro8-cast-next-phase-3-results.md) | 0.4.2/10 搜狗中文、Emoji、剪贴板、直接触摸；T07 实显 P95 61.59 ms，旧双端 P95 158.07 ms／52 组 | 回调级去重、焦点绑定、文字结果与兼容、新浮窗锁定及释放。旧手动文本通过不能覆盖新增实时语义。 |
| [Phase 4](pro8-cast-next-phase-4-results.md) | 0.5.0/11 画质、音量、窗口尺寸／失效；真实窗口长稳 7200.73 s | 同屏自动移窗与归位、固定比例和实显映射。媒体路径变更或异常时追加长稳、音画和同拍。 |
| [Phase 5](pro8-cast-next-phase-5-results.md) / [Phase 6](pro8-cast-next-phase-6-results.md) | Control Deck、Launcher、Agent 聚合状态、受控 PTY | 核对新增入口、权限状态、回退与 0.7.1 返回栈。逐任务状态按原条件。 |
| [Phase 7](pro8-cast-next-phase-7-results.md) | X08A 924 + 实体 Mi Monitor 两侧，普通手势、锁屏、五轮物理 USB（最慢 1.799 s），0.7.0/13 长稳 2880.68 s、49 样本及用户历史决定 | 四指真实 pointer、底部最小化、实体双侧自动移窗与操作、IME 避让。左挂偶发失效、冷启停滞、持键撤权、单次释放 3.046 s 均保留原状态。 |
| [Phase 7 定版](pro8-cast-next-phase-7-results.md#定版-07114--2026-12-03) / [最终清单](pro8-cast-next-acceptance.md#最终验收清单) | 现场同签名 QA 的搜狗下箭头恢复与 Control Deck 返回栈，已验修复纳入 0.7.1/14 | 需要候选回归相同场景。当前版同拍免测及用户长稳决定保留原来版本和条件。60 FPS、AOA 沿用原边界。 |

## O1 · 924 输入能力与安全区

当前读的是 Control Deck 前台、键盘隐藏、横屏。Input Dispatcher 可见系统窗口左为 x=[0,30)、右为 x=[1250,1280)，全高各 30 px/dp，底部为 x=[360,920)、y=[777,800)，厚 23 px/dp。StatusBar 当前 y=[0,40)，高 40 px/dp。不可见的旧 IME 窗口最后记录触区 y=[396,800)，仅作观测参考。fts_ts 报 ABS_MT_SLOT 0–4，取值分辨率为物理 1280×800。能力回读未包含真实四指事件，也未测到应用进程 MotionEvent、Cast 沉浸态系统竞争或搜狗本机提交回调。

评审版保守地预留全宽底部 23 px、左右各 30 px、可见顶部 40 px。若沉浸态及真实手势测量发现更大的系统区，取更大值。16:9 默认使用居中上侧悬浮，只有实际可用顶部通过几何门槛，才能启用最小下移。底边无 Dock 手势或触控排除。四指保持关闭，由一级模式按钮提供同路功能。现场在真实触点下左右各 10 次，收集 pointer ID/并发数、起点和终点位置、CANCEL、系统响应及切换结果；确保二／三／五指和边缘无误切。顶部、左右、底部 y=760/768/776/777/784/799 及底部中央／两侧，分别在 IME 开关和 Cast 前台重复取点；记录触区、系统最小化及返回。边界按实测结果判定，条件不成立保守回退。IME 用搜狗英文、选中文、Emoji、取消、下箭头、BACK 和软硬键盘。只记录 callback 名、长度、组成状态和时间，用户文字留本地。

[1280×800 原型](../design/pro8-cast-optimization-review/index.html) · [设计与各比例](../design/pro8-cast-optimization-review/README.md) · [VC2 兼容矩阵和事务契约](../design/pro8-cast-optimization-review/protocol.md)。

原型实测用本机隔离 Edge 渲染。验证 8 个比例 × 2 种顶部状态共 16 组几何，单击展开、鼠标锁定与释放、候选与样例回读、超时暂停、模式等待、来源搜索、控制台和图标均通过。交付的 4 个静态预览按 1280×800 导出。浏览器模拟证据只覆盖交互稿。

## O1 · 性能口径

Phase 7 0.7.0/13 同机合成动态源三轮三窗实显中位 30.00 FPS（29.84–30.15），Android PSS 26.42 MiB（24.91–27.12）、CPU 15.10%（6.40–30.00），Mac RSS 56.33 MiB（56.19–56.41）、CPU 12.50%（11.60–13.40）。旧操作中心 P95 61.59 ms 和独立 USB 回显 P95 54.85 ms 仅供尺度参考。当前现场前台为 Control Deck，O1 的 924 预跑仅回读设备与输入/窗口状态。实时输入及新交互缺少同条件时延，下面新数值作为暂定预算，候选第一轮 924 预跑记录是否调整及原因。

| 场景 | 判定和测量 |
| --- | --- |
| 空闲、纯画面、手势／浮窗、IME | 签名 0.7.1/14 与签名候选同 Mac/X08A 固件和 USB、同亮度/热状态、合成动态窗与标准档。每版 ≥3 轮，每轮稳定后取 3 个 10 s 窗，报告中位数、范围、失败窗与离群。SurfaceFlinger 实际呈现平均 ≥27 FPS。记录间隔 P95 及 >66.7 ms 份额，暂停或局部遮挡分场景。PSS 增量空闲 ≤10 MiB、活动 ≤20 MiB。Android RSS/PSS/CPU、Mac RSS/CPU、可读温度及 CPU 超范围需说明。 |
| 显隐与连贯性 | 操作中心、鼠标浮窗、FIT 和收起至界面首次可操作 P95 ≤100 ms 暂定。IME 点击至键盘可操作暖启 P95 ≤400 ms，冷起单列。至少 30 次、分冷热线，UI 单调时间记事件及首个可见或可交互时点；手势保持媒体代与 Surface 事件一致，平移和浮窗各采 10 s。 |
| 实时输入 | 在同源绑定焦点后模拟至少 30 笔英文、中文、Emoji 混合错序和正常样本。确认回调至 Pro 8 收到 ACK 暂定 P95 ≤200 ms，回调至测试应用实际文本改变 P95 ≤300 ms。后者需跨机时钟校准并记录误差，按稳定文本 ID 配对。按语言、长度、冷/热、故障分组，报告 P50/P95/范围/n、峰值队列、重复、超期、UNKNOWN。未知结果单列，严禁重放。 |
| 体积、连续运行与生命周期 | 签名 Android APK ≤256 KiB 目标，>512 KiB 专项审查，记录 Mac ZIP、App 解压、双方哈希及净增。若媒体链路受影响或观测回归，以 ≥30 分钟连续、≥30 轮重进验证，必要时补 2 小时。释放目标 ≤3 s，物理 USB 至新帧 ≤5 s，按原条件触发。 |
| 端到端／音画 | 实际影响采集、编码、排队或呈现时才测 ≥30 组同拍，画面 P95 ≤160 ms。触控依实际体验。音画仅在受影响时按独立音源记录符号与分布，绝对偏移 P95 ≤100 ms 沿用待确认建议。 |

P95 按最近秩，保留单样本并注明取样时钟与误差。复用 field_auto.sh、session.py、field_window.swift、field_check.py 的采样和视口回归。O2 先跑异常注入和窗口坐标，O3 再跑配对矩阵、Cocoa 回读及 IME，O4 先自动化质量和性能、再合并两条手测。两条路径为「实体主屏遮挡 → 自动移窗 → 主屏操作 → Pro 8 点选、缩放与归位」和「一击浮窗 → 各键／滚轮／拖拽释放 → 一击键盘 → 搜狗／Emoji／编辑 → 夺焦、只读和恢复」。交互稿仅用于放行设计。生产实现以用户明确确认开始，合并、推送、部署各自另行授权。

## 2026-12-04 · O1 第二版原型验收

以 25ad886 的评审稿为起点。用户补充的本地原片重新按动作区间复看，两份录屏的来源和哈希见[原片核对](../design/pro8-cast-optimization-review/mouse-reference.md)。已在同一个 1280×800 画布实现半透明轮廓，三枚可编辑键位、A 版大尺寸双几何镂空和小尺寸实心，以及三种材质预览。

隔离 Edge 验证 16 组来源／顶部留量组合，包含可触范围、九键完整、1:1 和竖屏停靠、16:9 合格时最小下移。浏览器输入事件通过左击、双击、越界拖拽与释放、右击、滚轮／中键、移浮窗／归位、第二触点取消和断线释放。编辑动作、短名、保存与恢复默认有效。回归 IME 候选隔离及超时暂停，检查大图镂空像素与小图实心。导出六张 1280×800 预览。现场受控源、AX、真实搜狗、四指和 924 材质开销仍按 O2–O4 计划取证。获用户明确确认第二版后才进入生产实现。[第二版设计与静态预览](../design/pro8-cast-optimization-review/README.md) · [材质性能口径](../design/pro8-cast-optimization-review/materials.md)。

## 2026-12-04 · O1 第三版原型验收

从 468fdba 第二版修订，按用户澄清区分三种指针动作。浏览器验证 16 组比例及安全区，左键单／双击、按下后浮窗跟手与远端选区、抬手释放、右击、双轴滚轮、中央键和下半部仅移动浮窗、多触点取消及断线释放。操作中心的画质、音量和静音在本页直接生效。保持三枚可编辑键位，检查 Dock 无底面和间隙且默认文字、图标同色。Logo 核对三种配色、镂空及小图实心。导出七组 1280×800 静态预览。Mac 注入语义和 X08A 真机合成待生产候选取证。[第三版设计](../design/pro8-cast-optimization-review/README.md)。

## 2026-12-04 · 开发前补充原型验收

隔离浏览器复跑 16 组基线和 72 组变体（沉浸态开关 × 3 种设置 × 0–3 个自定义键 × 3 个比例）。确认空键消失、Dock 动态合拢、固定键完整、普通态独立、顶部和侧边安全，验收 Mac 操作、Control Deck 和示例应用切换。示例应用沿用首帧等待与旧输入释放。登记扩展与真机授权在生产候选复验。
