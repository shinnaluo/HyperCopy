# HyperCopy 文档

按「你想干什么」来找，不按文件字母序。

## 我想先弄懂它怎么跑

1. [规则架构](rules-architecture.md) — 从剪贴板到目标 App 的完整链路：谁先谁后、退让链怎么走、哪一步会记事件。改行为之前必读。
2. [规则写法](rules-writing-guide.md) — 字段、正则、模板变量、示例。写规则只看这一页就够。

## 我想确认能不能装在我的手机上

- [兼容性](compatibility.md) — 运行条件、已验证机型（**目前还是空的，欢迎回报**）、已知的系统差异（剪贴板浮层、敏感标记、超级岛、强制浏览器、分身）。
- 界面截图：[这里](screenshots.md)说明要哪几张、怎么截、放哪里。

## 我想改代码

- [贡献指南](contributing.md) — 环境、三道关、会被测试直接拦住的改动清单、**四条硬约束**。
- [翻译](translations.md) — 中文是源语言、820 个键必须对齐、为什么暂不接 Weblate。
- [`AGENTS.md`](../AGENTS.md) — 目录速查、命令、红线、常见坑（给 AI 和新贡献者的入口页）。

## 我想知道改了什么、还要改什么

- [变更记录](CHANGELOG.md) — 逐版说明，只写用户能感觉到的变化。
- [路线图](ROADMAP.md) — 已做/待做，带方案与验收口径；末尾是竞品对照得出的待办与**明确不做**清单。

## 发布

出包走 GitHub Actions 的 `android-build.yml`（手动 dispatch）。版本号在 `app/build.gradle.kts`，同时在 [变更记录](CHANGELOG.md) 顶部加一段。

LSPosed 模块库条目（`Xposed-Modules-Repo/io.github.hypercopy`）**已放弃维护**：那个仓库属于 `Xposed-Modules-Repo` 组织，本仓库的 token 没有写权限，条目停在 2026-08-05。以本仓库的 Release 为准。
