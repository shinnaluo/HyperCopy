# AGENTS.md

给接手这个仓库的 AI / 贡献者看的入口页。五分钟读完，能少踩一半坑。

## 一句话

HyperCopy 是一个 Android 模块（`io.github.hypercopy`）：**复制一段内容 → 按规则跳到对应的 App**，附带验证码提取、短信拦截、邮箱取码。核心 hook 在 `system_server` 的 `ClipboardService`。

## 先读什么

1. `README.md` — 功能面与使用口径。
2. `docs/rules-architecture.md` — 从剪贴板到跳转的完整链路，改行为前必读。
3. `docs/contributing.md` — 硬约束与验收方式（**四条硬约束都在这里**）。
4. `skills/hypercopy/SKILL.md` — 代码地图与发布流程。

## 目录速查

| 路径 | 内容 |
|---|---|
| `hook/HookEntry.java` | 唯一的 Xposed 入口，跑在 `system_server`，挂剪贴板与短信 |
| `clipboard/handling/` | 收到的文本怎么判：短链解析、落地页提取、中转解包、系统链接兜底 |
| `clipboard/jump/` | 跳转计划、确认、通知/岛、跳转后清空 |
| `data/rules/` | 规则模型、引擎、排序、云规则、导入导出 |
| `sms/` `mail/` | 验证码两条来源链路 |
| `ui/` | Compose 界面，按页面分包 |
| `docs/` | 设计文档、规则指南、变更记录 |

## 命令

```bash
gradle :app:compileReleaseKotlin :app:testDebugUnitTest   # 编译 + 单测（约 3 分钟）
```

成功只有一行 SDK XML 版本警告；出现 `e:` 即失败；单测必须 `failures=0 errors=0`，并报出实际条数（当前 1031）。

## 四条红线

1. 不改验证码判定口径（`SmsCodeExtractor`）。
2. 不动跳转优先级（规则/系统链接先后、`queryIntentActivities` 顺序、规则排序）。
3. 不加敏感权限、不引入联网上报。
4. 不写死包名抢系统行为（例如强指浏览器）。

## 常见坑

- `UnusedImportTest` / `DeadCodeGuardTest` / `StringsParityTest` 会直接拦下「删了函数留 import」「写了没人调用的代码」「中英键不一致」。
- 写「读源码断言」的测试时，被测函数要用语句体；表达式体会让花括号配平截断。
- 改完 hook 需要重启手机；只改规则/文案不需要。
- 出包走 `android-build.yml`（workflow_dispatch），版本号在 `app/build.gradle.kts`，同时在 `docs/CHANGELOG.md` 顶部加段落；发版后同步 LSPosed 模块仓库条目。
