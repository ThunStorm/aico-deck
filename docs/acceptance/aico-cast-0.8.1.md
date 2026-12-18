# Aico Cast 0.8.1/16

2026-12-06 · macOS 14+（发布包 arm64），X08A Android 9/API 28。Android 包名为 local.aicodeck.pro8.cast，Mac Bundle ID 为 local.aicodeck.mac.cast。更名后使用原应用数据、USB 入口和签名身份。

## 交互和画质

- 鼠标保留形状及四向滚轮触区，去掉区名和箭头。下半区滑动移动远端指针，中央方块移动浮窗，左键拖拽依然随手。快捷栏悬浮时默认展示 12 秒，打开操作中心、键盘或鼠标时暂停收起计时。移除重复的「缩放和平移」菜单，画面内原生双指继续生效。
- 新配对实时键盘以不可见的本机输入控件接收 IME 候选，保持原视频比例与缩放。Mac 提供 AX 光标位置时，将该位置移到键盘上方；应用不给光标几何时使用最近一步有效点击。关闭键盘恢复视口。旧端兼容的手动文本区仍可使用。
- 顶层声音按钮直接切换接收音频，静音图标带叉；音量滑到 0 时，点按开启恢复上次保存的可听音量。
- 全屏镜像需要把整个桌面缩入同一视频帧。旧标准档将 1920×1080 源压为 1280×720，Pro 8 放大时无法恢复被滤掉的字形细节。扩展屏像素与设备接近，应用的同样字号往往占用更多传输像素。新版在兼容接收端选择「文字优先」时，镜像上限提高到 1920×1080@20。桌面原生分辨率与 USB 场景会影响实际可读性。[Apple 屏幕流配置](https://developer.apple.com/documentation/screencapturekit/scstreamconfiguration)
- 瞬时显示器消失时保留 USB 主机，持续等待可分享桌面，再自动选择有采集权限的桌面。若任何活动显示器都不存在且 Pro 8 已接 USB，允许创建临时桌面作为回退；离开会话与停止程序沿用主机清理。真实物理屏撤下并切至 UU 的顺序，须按实际外设拓扑复验。

## 构建、安装和回退

- Android 使用 android/cast/build.sh，Mac 使用 mac/cast/build.sh。用 VIBE_CAST_BUILD_DIR 将两端分别输出到隔离目录。Android 采用原开发证书，Mac 设置 VIBE_MAC_SIGN_IDENTITY 并严格验签。
- 本机 Mac 路径为 /Applications/Aico Cast.app。逐机核对屏幕与系统音频录制、辅助功能。用户级 LaunchAgent 使用 [AicoCastLaunchAgent.plist](../../mac/cast/AicoCastLaunchAgent.plist)，在 Aqua 登录时自动启动，异常退出时重新拉起。菜单正常退出不会被当成崩溃。
- 本机回退档案保存在 build/release-0.8.1/pre-install，Android 配对回退 APK 从 d57ffa2 只提高构建号到 16，保存在 build/release-0.8.1/rollback。回退前卸载运行中的 LaunchAgent，原签名 Mac 包验签后恢复并重开，Android 用同证书覆盖。

## 实测与审计

- 12 月 6 日在 X08A 924 与 Apple M4 上完成真机验证。下半区滑动时浮窗位置保持，中央把手能移动浮窗。声音快捷键切换语义与图标，测试音频在静音前有活动 AudioTrack，静音后音轨释放，结束恢复入场状态。
- 无可见输入框的搜狗键盘可打开和确认焦点。全宽 1,202 px 的窗体在键盘显示时仍为同宽，点选「你好」后在 Cocoa 取回文本。按 BACK 后的最终视频边界与键盘前一致，均为 [39,0][1241,800]。
- X08A 的 OMX.MTK.VIDEO.DECODER.AVC 真机解码分别是标准镜像 1280×720、文字优先 1920×1080。受控窗口关闭后恢复到主显示器并继续实际呈现，镜像边界 [0,56][1280,776]。
- Mac 新路径保留原签名要求。LaunchAgent 在 Aqua 中拉起实装 App，受控终止后换 PID 并恢复 USB reverse。审计发现残留映射会妨碍崩溃重启。现仅在设备与目标均匹配自身历史记录、目标是回环端口且已拒绝连接时回收，其他映射仍保留。高分辨率按新增能力协商，旧端只接收原尺寸；无头桌面仅在成功确认没有活动显示器时创建。
- 已有 field_auto.sh 回归涵盖视口、IME 几何、VC2 兼容、事务去重与 30 次合成重进。Swift 构建保留既有捕获诊断。未完成的现场条件是拔实体主屏后切入 UU，以及四真实触点与 Emoji 补验。Release 标记为预发布，方便独立获取签名包并跟进待验场景。

| 交付包 | SHA-256 |
| --- | --- |
| Android 0.8.1/16 | 8b166537d15bc70f0d69484953ebe3d7fe316abb8998b35c3e7ed0f984c0a68b |
| Mac 0.8.1/16 arm64 | 50e7a98f902f876be1d8c396136998f3dbbb05c752552af0c28009058b9908c9 |
| Android 0.8.0/16 回退 | aea93a40a0d7442afbd9f2fa3188919a8dbe7837196b7853b3d6cd3b2c22d1a6 |

原始实测记录存放在本地 build/release-0.8.1。初次迁移后复验录屏、辅助功能、USB 与音频；日常更新重用固定目录与原签名要求。

## Aico Cast 0.8.2/17 · 下半区跟手补正

2026-12-06，X08A 924 与固定入口 /Applications/Aico Cast.app 同签名升级。下半区滑过系统触摸阈值后，复用左键的本地浮窗位置更新，并依旧发相对指针 MOVE。左键按下、抬起和中央把手的分工保留。受控 Cocoa 窗口记录到同一次拖动中浮窗与指针均偏移 (−84, −42)，Mac 只收到移动事件；中央把手动作中指针保持原位。签名 APK 实际回拉一致，Mac 严格验签后由现有 Aqua LaunchAgent 拉起。field_auto 全量通过，含 30 次合成重进。

| 产物 | SHA-256 |
| --- | --- |
| Android 0.8.2/17 | a16c5c3c4027a294fb18176cb22b97287d4f7f8492ab41aace55296911bc91dd |
| Mac 0.8.2/17 arm64 | f1599a14d18b70b4d63899ea9e489ebf7c6e41c43591f58204236cc82b5c50d2 |
| Android 0.8.1/17 回退 | caa78ff035b26ab1cca7409b48fafe3fb0f1b89010d0d36f2ded800a25784bab |

本地日志及签名包在 build/release-0.8.2。回退 Android 用 0.8.1/17（仅提升旧源码构建号，DEX 与 0.8.1 发布 APK 逐字节相同），Mac 用原 0.8.1 ZIP。实体主屏拔下再切换至 UU 仍需现场复验，沿用预发布标记。

## Aico Cast Mac 0.8.3/18 · 单实例与自动连接重试

2026-12-08 · Mac arm64、X08A 固件 924。Mac 在菜单栏和 USB 初始化前取得每用户的排他锁，第二个实例正常退出，退出或崩溃时由系统关闭锁。登录期间或手动开始自动连接时，首轮 ADB 枚举单次上限为 8 秒，失败按 1、2、4 秒间隔重试，最多四次。菜单停止、锁屏和退出会取消后续重试。ADB 成功返回空列表后进入现有的 USB 等待流程。

- 签名发布包注入 ADB 非零退出、超时、恢复、连续失败和取消，均符合预期。并发启动使用不同的 `TMPDIR` 仍只保留一个实例。field_auto 全量通过，含 30 次合成重进。
- 本机已从「登录时打开」移除同一路径的显式登录项，保留原 Aqua LaunchAgent。Mac 同签名原位更新至 `~/Applications/Aico Cast.app`，重新加载 LaunchAgent 时 ADB 5037 无监听，首次自动枚举成功，距进程启动约 4 秒。菜单回读录屏与辅助功能均已授权。X08A 实际 USB 会话建立且 SurfaceFlinger 呈现时间戳持续前进。再次直接启动同一二进制，第二进程退出码为 0，原 PID 与 USB 会话持续。测试覆盖重载 LaunchAgent 与 ADB 冷启动，整机重启待复验。
- Mac 构建使用 `VIBE_MAC_SIGN_IDENTITY`、`VIBE_CAST_BUILD_DIR` 和 `mac/cast/build.sh`。样例 LaunchAgent 的可执行路径按本机安装位置填写。Android 使用原 0.8.2/17 签名 APK，设备回拉与发布件逐字节一致。
- 本机回退件在 `build/release-0.8.3/pre-install`。卸载运行中的 LaunchAgent 后，取回同签名 Mac 0.8.2/17 并在原路径恢复，再重新加载原 LaunchAgent。

| 发布产物 | SHA-256 |
| --- | --- |
| Mac 0.8.3/18 arm64 | c862ffe12b14a9dc925e72cbe6f7af122ecf801e1eb903165e5cbd8fe0a5a677 |
| Android 0.8.2/17 | a16c5c3c4027a294fb18176cb22b97287d4f7f8492ab41aace55296911bc91dd |

## Aico Cast Mac 0.8.4/19 · 整机重启自动连接

2026-12-18 · Mac arm64、X08A Android 9 固件 924。签名候选沿用 local.aicodeck.mac.cast 和原指定签名要求，在 ~/Applications/Aico Cast.app 通过整机重启验收。重启时刻为 Fri Dec 18 22:24:44 2026，用户 LaunchAgent 自动拉起应用。22:25:06 开始等待密钥卷，22:25:27 首次枚举识别到 1 台已授权 Pro 8。读到已建立的会话后才调用 ADB 采样，设备 USB reverse 存在，SurfaceFlinger 呈现时间戳实际推进。同机离线回归覆盖密钥未就绪、未授权提示、定向重试和 30 次合成重进。

自动连接等待 ADB 密钥可读。ADB 枚举会单独显示 USB 调试待授权。对以前识别到的 Pro 8 最多主动定向重连三次，之后继续检查设备是否完成授权。冷态枚举使用 8 秒命令超时。Android 兼容包为原 0.8.2/17（local.aicodeck.pro8.cast），设备回拉与发布 APK 一致。

Mac 构建入口为 mac/cast/build.sh，同签名构建设置 VIBE_MAC_SIGN_IDENTITY。本机 0.8.3/18 回退包和原 LaunchAgent 归档于 build/release-0.8.4/pre-install。执行回退时先卸载运行中的 LaunchAgent，在原路径恢复旧包后重新加载。

| 发布产物 | SHA-256 |
| --- | --- |
| Mac 0.8.4/19 arm64 | fc68d919e2799d94917eca27babf683ba90ef31fe9f5a369c94bc45d6fe6bc41 |
| Android 0.8.2/17 | a16c5c3c4027a294fb18176cb22b97287d4f7f8492ab41aace55296911bc91dd |
