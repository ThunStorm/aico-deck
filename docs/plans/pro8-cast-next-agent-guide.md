# Aico Deck Cast · Codex 执行与接续指南

## 1. 放置及优先顺序

ZIP 从项目根目录解压，所有文件均为 `docs/` 下新增 Markdown，不包含根 AGENTS、README、现有交接、源码或构建产物，不直接覆盖。解压前 `git status --short` 并用 `unzip -l` 检查；推荐 `unzip -n /实际路径/AICO_DECK_CAST_NEXT_DOCS.zip -d .`，若同名文件已存在先比较内容，不能静默跳过当作已更新。检查 `git diff --stat` 和 `git status --short`（新增文件为 untracked），阅读文件后由用户决定提交。

阅读顺序：根 `AGENTS.md` → `docs/CURRENT_HANDOFF.md` → [需求](pro8-cast-next-requirements.md) → [实施](pro8-cast-next-implementation.md) → [协议](../design/pro8-cast-next-protocol.md) → [交互](../design/pro8-cast-next-interaction.md) → [性能](../design/pro8-cast-next-performance.md) → [硬件](../reference/pro8-cast-next-hardware-test.md) → [验收](../acceptance/pro8-cast-next-acceptance.md)。原计划和验收保留历史；最新版真实代码优先于本包静态源码路径；需求范围优先于历史功能建议。先审查最新 HEAD，若已有部分实现仅补缺口。

建议由 Agent 在用户同意后向现有 `AGENTS.md` 增加以下一句（不是本包自动修改）：

> 开发 Aico Deck Cast 后续功能前阅读 `docs/plans/pro8-cast-next-requirements.md`、`docs/plans/pro8-cast-next-implementation.md` 及对应设计、性能、验收文档；按阶段和门禁执行，遵守 USB-only、前台投屏、虚拟输入及轻量化约束。实际进展追加至 `docs/CURRENT_HANDOFF.md`。

## 2. 工作树与分支策略

在现有本地仓库先运行 `git status --short`、`git branch --show-current`、`git worktree list`、`git fetch origin`、`git log -1 --oneline origin/dev/deck`。不得直接 reset/clean/stash 用户改动，不切换被其他会话使用的工作树，不覆盖远端。先在当前工作树审查并由用户批准提交本套文档到集成分支或独立 docs 分支，再让后续 Worktree 基于**包含本套文档的已确认 commit** 创建（否则新 Worktree 不会包含未跟踪文件）。例如，用户已批准并完成文档提交、确认 `BASE_COMMIT` 后：

```sh
# 项目根目录运行；BASE_COMMIT 必须是经核对的含规范提交
: "${BASE_COMMIT:?先指定含本套文档的已确认提交}"
git worktree list
git worktree add -b codex/cast-phase-0 ../aico-deck-cast-p0 "$BASE_COMMIT"
```

后续 Phase N 从已审计并集成的上阶段提交创建 `codex/cast-phase-N` 与独立路径。分支/路径冲突先检查，禁止强制覆盖或重用已有会话工作树。若用户的本机有未提交变更，先保留并报告，不能自动提交无关文件。签名文件在 Worktree 外安全保存，通过原脚本环境变量引用，不复制到 Git。合并前先审计 diff、协议变更、构建、验收及依赖；使用用户批准的 merge/cherry-pick，不自动 push、force push 或删除工作树。共用协议/输入/会话禁止并行写同一模块。允许另一会话独立做文档审计/测试计划，不修改实施分支。

## 3. 首次执行提示词（建议直接复制）

```text
你是 Aico Deck Cast 的本地开发 Agent。先读取 AGENTS.md、docs/CURRENT_HANDOFF.md、docs/plans/pro8-cast-next-requirements.md、docs/plans/pro8-cast-next-implementation.md、docs/plans/pro8-cast-next-agent-guide.md，以及 docs/design/pro8-cast-next-{protocol,interaction,performance}.md、docs/reference/pro8-cast-next-hardware-test.md、docs/acceptance/pro8-cast-next-acceptance.md（花括号表示三份独立文件）。
当前只执行 Phase 0，不提前开发后续业务。检查 git status、HEAD、origin/dev/deck 和 git worktree list；确认文档所在提交、用户未提交修改及目标分支。使用独立 Worktree/分支 codex/cast-phase-0，不能在其他会话的工作树切分支；如文档未提交先报告并给出最小的 docs-only 提交方案，不擅自提交无关文件。禁止 reset --hard、clean、force push。
以当前实际代码为准：远端调研基线 3e6612c8e613033fc386cbc2dd25a8fdd8256234，Aico Deck Cast 0.3.0、local.aicodeck.pro8.cast 与 local.aicodeck.mac.cast；旧 Vibe 0.2.0 真机记录只是历史。核对双端真实构建脚本、现有 QA 入口、签名及版本，确认新版回归、USB 设备、硬解、刷新率与内存基线。复用现有构建和测试实现，必要时只新增隔离的 QA 参数/测量代码，不提前发布 60 FPS。先进行 20/30 FPS 对照，再按硬件手册测试 60 FPS，失败/部分通过/未测如实记录。AOA 仅做无破坏能力探测。
如当前 Mac 或 Pro 8 无可用真机、签名或权限，完成能做的离线审计、构建与测试准备，列出需用户亲自执行的最小命令和步骤；不得伪造真机结果。不得清数据、卸载旧 Vibe、刷机、自动授权、改默认桌面、自动关闭 USB 调试或执行重启关机。设备多台必须明确选择 USB serial。签名不得提交 Git。
所有后续功能限定 USB-only（ADB 主路径、AOA 待实验），无公网/Wi-Fi、无业务文件传输、无 Pro 8 外设透传、无投屏小窗或后台媒体；虚拟键鼠完善。原生 Java/Swift，避免新依赖、过度抽象、重复代码、无必要后台服务。每阶段记录 APK/Mac ZIP 体积及性能增量。
交付：Phase 0 新版回归报告、硬件能力/60 FPS 结论、基线性能（环境/数值/样本/测法/证据）、阻塞及回退；创建实际 docs/acceptance/pro8-cast-next-phase-0-results.md，追加 docs/CURRENT_HANDOFF.md 保留历史。列变更文件、构建命令、测试通过/失败/未测、是否达到下一阶段门禁。只做本阶段，结束后汇报；不自动进入 Phase 1 或推送远端。
```

## 4. 后续各 Phase 通用提示词（替换 N）

```text
只执行 Aico Deck Cast Phase N（N=1..7）。读取 AGENTS.md、CURRENT_HANDOFF、pro8-cast-next-requirements/implementation 及相关 design/reference/acceptance 文档，读取前序实际验收报告和已集成 commit。检查 git status、worktree、分支及远端，确认前置门禁与真实差异；使用从经审计前序提交创建的独立 codex/cast-phase-N Worktree，不修改其他会话目录，不自动合并或推送。若核心前置未通过，先报告阻塞并只完成安全独立的准备工作，不宣称完成。根据本阶段需求 ID 与验收 Txx 定位现有实现，优先增量修改，先写最小计划和影响范围，执行代码与测试。不得擅自扩展范围、引入重型依赖、重写协议/框架或更改包身份；双端协议变更必须一起提交，明确能力协商与不兼容处理。性能与包大小按阶段门禁执行，按同机三轮及预算报告。Phase 1 → Phase 2 采用实施计划列出的准入，T02 有声锁屏、T04 和 T30 的余项按验收矩阵手测接续。P2 失败不进入正式包。禁止 Wi-Fi/公网/外设透传/业务文件传输/后台视频和小窗。只读或明确授权测试；危险操作需用户确认。完成后创建本阶段实际结果文档，追加 CURRENT_HANDOFF，报告需求、用例、变更、构建/产物签名版本/哈希/体积、性能、已通过/失败/未测/阻塞、回退与下一阶段门禁。不跳阶段、不自动提交无关文件、不 force push。
```

## 5. 各阶段附加指令

| 阶段 | 在通用提示词末尾附加 |
|---|---|
| 1 | 先审计 VC2 帧格式与现有 stop/重连、DUMP、reverse 所有权；冻结最小协议扩展；测试过期输入、release-all、主动退出抑制、队列上限、只读。不要提前实现 Control Deck/终端。 |
| 2 | 按实施计划核对 Phase 2 准入，T02 有声锁屏在本阶段复验，剩余现场项目按已确认计划接续到 Phase 3 验收。原生操作中心、视口模型与逆坐标、仅观看、来源、现有画质档、声音开关；禁止 WebView/overlay；真机检查黑边和控件透传。 |
| 3 | 从 Phase 2 已集成提交建立 Worktree，Phase 2 待验项按 [Phase 3 验收接续](../acceptance/pro8-cast-next-acceptance.md#phase-3-验收接续)补齐。统一手势与虚拟键鼠；真实中文/Emoji、组合键、剪贴板防回环、输入法遮挡；不做物理外设。 |
| 4 | 从 [Phase 4 实施准备](pro8-cast-next-phase-4-preflight.md) 接续。标准档及文本/自动档、真实扩展屏、Mac 窗口与音画焦点；60 FPS 未经门禁不上线；重启关机实操须用户确认。 |
| 5 | 无视频 USB 控制会话、类型化动作、Launcher 应用直达、配置及 Control Deck；先评估独立入口而非大框架，不实现任意 shell。以 Phase 4 实际集成提交为基线，Phase 4 余项进入 [最终验收清单](../acceptance/pro8-cast-next-acceptance.md#最终验收清单)。 |
| 6 | Agent 真实授权接口、独立 PTY 终端、可选工作空间、数据面板互斥切换；无虚构状态与无授权日志读取。 |
| 7 | AOA/60 FPS/麦克风/音箱/睡眠/多指/LX04 按各自门禁实验，失败撤回正式入口和依赖；综合回归。 |

## 6. 独立审计 Agent 提示词

```text
你是独立代码审计 Agent，不在实施 Worktree 修改文件。读取同一需求、阶段计划、性能预算及实际结果，确认 base 与 head，审查 git diff BASE...HEAD、协议双端一致性、会话停止、输入释放、权限、资源队列、包体积、原有功能回归。按需求 ID/用例编号逐项给出通过/缺陷/未测/证据不足，标注文件和行号、复现及最小修复建议。特别检查是否引入用户明确取消的 Wi-Fi/公网/外设透传/文件传输/小窗后台串流、是否把旧 Vibe 实测冒充新版、是否把 60 FPS 实验作为发布功能、是否改变签名或用户数据。不能只看编译成功；没有真机报告就标未测。只审计，不擅自合并、推送或修改实施分支。给出明确的合并门禁与阻塞清单。
```
