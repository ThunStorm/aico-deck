# Aico Deck Cast · 下一阶段文档包入口

2026-12-01，基于远端 `ThunStorm/aico-deck` `dev/deck` @ [`3e6612c8e613033fc386cbc2dd25a8fdd8256234`](https://github.com/ThunStorm/aico-deck/tree/3e6612c8e613033fc386cbc2dd25a8fdd8256234) 及用户确认的 Vibe Cast 第一轮范围。项目改名后采用 Aico Deck Cast 名称，原 Vibe 名称仅用于历史需求/证据。此包是规划文档，不修改源码、不自动提交、不表示真机已验收。

## 使用

从项目根目录解压（`unzip -n` 不覆盖已有文件），先阅读[执行指南及提示词](pro8-cast-next-agent-guide.md)，按其中 Phase 0 提示词开始。本包所有路径为新增路径，不包含现有 `AGENTS.md`、`README.md`、`docs/CURRENT_HANDOFF.md` 或原计划。若之后已有同名文件或 HEAD 前进，先审查差异，不覆盖用户修改。建议提交本包后创建独立 Phase 0 Worktree。完成阶段后追加交接并新建真实验收结果文件。

| 文档 | 职责 |
|---|---|
| [正式需求](pro8-cast-next-requirements.md) | R01–R08 全量需求与明确排除项 |
| [分阶段实施](pro8-cast-next-implementation.md) | Phase 0–7、依赖、门禁、版本顺延 |
| [交互规范](../design/pro8-cast-next-interaction.md) | 视口、虚拟键鼠、操作中心、控制台 |
| [协议设计](../design/pro8-cast-next-protocol.md) | 现有事实与拟新增协议、生命周期、权限 |
| [性能预算](../design/pro8-cast-next-performance.md) | 资源、码率、帧率、测量及预算 |
| [硬件测试](../reference/pro8-cast-next-hardware-test.md) | 新版回归、60 FPS、AOA 及后续实验 |
| [验收矩阵](../acceptance/pro8-cast-next-acceptance.md) | T00–T33 追踪及结果模板 |
| [执行指南](pro8-cast-next-agent-guide.md) | 安全解压、Worktree、阶段提示词及独立审计 |

## 仓库证据与边界

本次读取了最新完整目录树（非截断）、README、AGENTS、当前交接、原投屏计划和验收、Manifest、构建脚本、Mac Info.plist，并审查双端关键实现。以下链接固定在审查提交，便于复核：

- [AGENTS.md](https://github.com/ThunStorm/aico-deck/blob/3e6612c8e613033fc386cbc2dd25a8fdd8256234/AGENTS.md)、[当前交接](https://github.com/ThunStorm/aico-deck/blob/3e6612c8e613033fc386cbc2dd25a8fdd8256234/docs/CURRENT_HANDOFF.md)、[README](https://github.com/ThunStorm/aico-deck/blob/3e6612c8e613033fc386cbc2dd25a8fdd8256234/README.md)
- [历史投屏计划](https://github.com/ThunStorm/aico-deck/blob/3e6612c8e613033fc386cbc2dd25a8fdd8256234/docs/plans/pro8-adb-cast.md)、[历史验收](https://github.com/ThunStorm/aico-deck/blob/3e6612c8e613033fc386cbc2dd25a8fdd8256234/docs/acceptance/pro8-adb-cast.md)
- [Android Cast 目录](https://github.com/ThunStorm/aico-deck/tree/3e6612c8e613033fc386cbc2dd25a8fdd8256234/android/cast)、[Mac Cast 目录](https://github.com/ThunStorm/aico-deck/tree/3e6612c8e613033fc386cbc2dd25a8fdd8256234/mac/cast)、[Launcher 目录](https://github.com/ThunStorm/aico-deck/tree/3e6612c8e613033fc386cbc2dd25a8fdd8256234/android/launcher)

未在该远端提交发现此前建议的 application-development-standard.md，故不将其作为已存在的必读路径；本包用 AGENTS 和自身性能约束完成自包含的 Cast 规划。若本地已另行保存通用规范，Agent 应阅读并检查冲突。不声称本次重新构建或真机安装，所有新增实验和建议阈值明确待测。版本顺延、建议预算、UI/协议设计、独立 Worktree 命名为工程建议，用户明确需求为硬范围。已有历史记录中的旧包名与后来改名记录不矛盾（对应不同时间和身份）。
