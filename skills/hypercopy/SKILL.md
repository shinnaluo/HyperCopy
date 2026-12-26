---
name: hypercopy
description: HyperCopy（io.github.hypercopy）Android LSPosed 模块的开发上手包：复制直达、规则引擎、短信/QQ 邮箱验证码提取与图片 OCR。需要读这个仓库的代码、改规则、修验证码提取、跑构建发布时使用。
---

# HyperCopy 开发上手

复制内容后直达目标 App 的 Android 模块（LSPosed 监听 + root 特权动作），外加一条验证码提取链路（短信 → QQ 邮箱 → 图片 OCR）。1.3.0 起已移除 Shizuku 方案。

- 仓库：`shinnaluo/HyperCopy`（fork 自 `1812z/HyperCopy`，独立维护）
- 包名：`io.github.hypercopy`；`minSdk 33` / `targetSdk 36` / `compileSdk 37`；Kotlin + Compose（miuix 组件）
- 当前版本：v1.7.15（`versionCode 414`），JVM 单测 1275 条

## 什么时候读哪份

| 要做的事 | 先读 |
| --- | --- |
| 改验证码提取（正则、关键词、误判） | [references/verification.md](references/verification.md) |
| 找某个功能在哪个文件 | [references/code-map.md](references/code-map.md) |
| 出包、发 Release、核验签名 | [references/release.md](references/release.md) |
| 想知道最近改了什么、为什么这么改 | `docs/CHANGELOG.md`（按版本倒序）、`docs/ROADMAP.md`（带验收标准） |

## 三条主链路

1. **复制直达**：剪贴板变化 → `ClipboardTextHandler` → `RuleEngine` 按 `matchRegex` 粗筛 → 分组内按「层号 → 命中次数 → 现有顺序」排序 → 拼模板地址 → 启动目标（`PendingJumpCoordinator`）→ 记活动记录。
   - 钩 `system_server` 的 `ClipboardService`，未命中在系统进程内就丢掉。特权动作（分身枚举 / 解冻 / 超级岛绕限制）走 `su -c`，见 `clipboard/privileged/`。
2. **短信验证码**：`SmsCodeReceiver` → `SmsCodeExtractor.extract` → `SmsCodeDeduplicator.accept` → `SmsCodeDispatcher`（写剪贴板 / 注入填入 / 弹岛或通知）→ 活动记录留码。
3. **邮箱验证码**：通知监听（`MailCodeNotificationListener`，主通道，先过 `MailIntent` 意图词门）→ 取不到才 `MailCodePoller` 走 IMAP 兜底（间隔由 `MailPollPolicy` 按白天/夜间与空查连击现算，只读 `INBOX`）→ 正文无码且带图时 `MailImageOcr`（含放大与对比度拉伸重试）。

## 稳定约定（改代码前先认这些）

- **活动记录是唯一历史**：验证码、规则命中次数、错过的码都从 `EventLogRepository` 读，不另建表。新功能要展示历史，就加字段或加判据函数，别再存一份。
- **判据只用函数，不匹配文案**：`EventEntry.isCodeMiss()` / `isImageMiss()` 是「错过」的唯一口径，首页计数与活动记录筛选共用。
- **文案前缀走常量**：图片码用 `EventLogRepository.IMAGE_MISS_PREFIX`，写和数一起改。
- **主线程禁忌**：`Tasks.await`（ML Kit）绝不能上主线程；`ImapClient` 阻塞调用必须在后台线程。
- **单测环境**：纯 JVM，没有 Android 运行时。纯逻辑用 `java.util.Base64`（`android.util.Base64` 在单测里返回 null）；位图相关只能测抽出来的纯函数。
- **位图归属**：传入的位图不 recycle（可能属于通知对象），自己 `createScaledBitmap` / `copy` 出来的必须回收。
- **精简优先**：能合并成一行摘要的，不再加一行；能一个入口的，不开第二个入口。
- **改道只认 `ACTION_VIEW`，且只换参数**：`buildLinkRedirectIntent` 判「该不该拦」并造 Intent，
  hook 闭包里把它替换进 `args[intentIndex]` 再 `chain.proceed(args)`。换成自己 `startActivityAsUser`
  这条路试过（1.7.2/1.7.3）：system_server 以 uid 1000、无窗口身份起别人的 Activity 会被
  SecurityException 拒掉，兜底广播也救不回来，1.7.4 已撤回。**不要再往「应用开自己网页容器」
  那条路加东西**：它不走 `ACTION_VIEW`、地址塞在 extras 里，系统级判不准也拿不到启动结果契约，
  LinkChoice / AntiWebView 都是 hook 来源应用进程才做成的，本项目不 hook 具体 App。
- **点链接每一条返回前都要留痕**：`HookEntry.buildLinkRedirectIntent` 里任何「不接管」的分支都必须
  调一次 `probeLink(...)`（`LinkProbeVerdict` 的取值），结果经 `ACTION_LINK_PROBE` 广播落到诊断页。
  没留痕的分支在真机上和「hook 没装」长得一模一样，等于把排查成本全推给用户。新增判定理由时，
  同时在 `LinkProbeVerdict` 加常量、在 `DiagnosticsCards.linkVerdictText` 加文案（中英各一条）。
- **触发条件两条路，口径必须一致**：`a && b` 表示「都出现、顺序不限、按字面量」。App 侧
  `compileTriggerMatcher` / `allOfTerms`（`data/rules/RuleEngine.kt`）与 hook 侧
  `HookTriggerIndex.allOfTerms` 是同一套语义，改一边必须改另一边，否则表现是「App 里测试能命中、
  实际复制不跳」。
- **「按应用排除」只管点链接**：数据在 `SettingsRepository.read/persistLinkInterceptExclusions`，
  判定在 `link/LinkInterceptExclusions.kt`（纯函数，跑在 system_server），随拦截名单用同一条广播
  推给 hook。复制那条链路不看它。

## 构建与发布（摘要）

```bash
# 本地：JDK 17 + Android SDK，release 走 minify + shrinkResources
gradle assembleRelease
```

发布走 GitHub Actions（`.github/workflows/android-build.yml`，只能手动 dispatch）：`testDebugUnitTest` → 编译 Release → 上传 `hypercopy-release-apk` 产物。详细步骤、签名核验、版本串检查见 [references/release.md](references/release.md)。

## 已知坑

- Kotlin 块注释**可嵌套**：注释里出现 `/*` 会吞掉后面的代码。
- 单测函数重名会报 `Conflicting overloads`——加用例前先搜同名。
- dispatch 的请求体必须是**无 BOM** 的 `{"ref":"main"}`，带 BOM 会 400。
- 资产上传（`uploads.github.com`）在弱网下经常 `UND_ERR_SOCKET` / `Connection was aborted`，改用 `curl --http1.1 -H "Expect:"` 通常第二次就过。
- 中文**不要经 PowerShell 环境变量传给 node**（会变乱码），写成 UTF-8 文件再传路径。
- 版本串核验：解 `AndroidManifest.xml` 后按 **UTF-16** 搜 `v1.9x`。

## 当前状态

- 验证码这条线的可见性已经完整：首页「错过 N 条（图 M）」、3 天活动记录、「全部 / 未识别」筛选、过期跳过记账。
- 功耗线（v1.97）：定时轮询按白天 15 分钟 / 夜间 1 小时 + 空查连击退避到 1 小时；亮屏补查 2–15 分钟；邮件通知先过意图词门再决定 OCR 和即时收信；OCR 按邮箱 App 60 秒冷却。改这些数值只动 `MailPollPolicy` / `MailIntent`，别把常量散回调用点。
- 冲突线（v1.100）：规则优先于系统链接（`SystemLinkHandler.prefersSystemLink`，只有规则落到通用浏览器才让系统接手）；邮件同码 15 分钟只派发一次（`SmsCodeDeduplicator.MAIL_REPEAT_WINDOW_MILLIS`）；清空剪贴板前比对触发文本（`Config.EXTRA_CLIPBOARD_EXPECTED_TEXT`，比对在 hook 侧做）；跳转岛占焦点位时验证码岛排队（`FocusIslandSlot`，最多 13 秒后降级普通通知）。改这几处前先读 CHANGELOG 里写的代价。
- 可观测性（v1.101）：`ClipboardEventProbe`（独立 prefs `hypercopy_clip_probe`）在 `ClipboardTextReceiver.goAsync()` 之前记下「时间 / 来源包 / 字数」，诊断页「剪贴板链路」卡读它。**排查「复制后没反应」先看这张卡**：时间不变 = 文本没进 App（hook、粗筛、自家回流判断），时间变了却没岛没记录 = 处理侧。`ClipboardTextHandler` 里不要再出现静默 return，一律先 `record(...)`。
- 「导出日志」在级别低于调试时会先切调试并提示复现（`SettingsPage`），因为级别 0 导出的只有文件头，别把空文件当证据。
- 静态初始化（v1.102）：复制主链路会走到的 `orderRulesByUsage`（`RuleUsageOrder.kt`）和 `stripTrackingParams`（`TrackingParams.kt`）已经单独成文件、零静态状态，**不要再往这两个文件里加顶层 `val`/`Regex`**。带静态 `Regex` 的文件（如 `RuleDiagnostics.kt`）一旦初始化抛异常，所有引用它的方法都会变成 `NoClassDefFoundError: <类名>`，现场表现就是「复制后既不弹岛也不留记录，只在活动记录里剩一条处理异常」。同理，主链路上的附加动作（排序、洗参数）一律 fail-open。
- 异常摘要统一用 `ErrorSummary`：日志缓冲和活动记录里写 `ErrorSummary.brief(t)`（cause 链 + 前 3 层栈帧），别再只写 `throwable.message`——`NoClassDefFoundError` 这种消息里只有类名。
- 诊断页「剪贴板链路」卡里的「规则链路」是 `RuleChainCheck.run()`：真的跑一遍排序/洗链接/正则编译，异常时把整条链贴出来。
- 诊断与测试只有一个入口：「测试」卡一次判四档（链接规则 / 文本规则 / 系统链接 / 验证码），不要再加独立测试入口或弹窗。
- 候选取舍（v1.103）：`resolveRuleCandidates(..., isGenericBrowser = ...)` 里，通用浏览器单独一桶，**只要有专属规则命中就不进候选**。判定「谁是通用浏览器」只认 `SystemLinkHandler.isGenericWebPackage`（查能处理 `example.com` 的包），不要另写一份包名白名单。`isGenericBrowser` 默认 `{ false }`，诊断/测试这类只看原顺序的调用方不传。
- 静态体检（v1.103）：`auditRules` 只报「正则编译失败 / 捕获组不存在 / 目标应用没装」。**不要加回「被前面规则抢先」**——分层退让本来就会让同一条链接正则在多层重复，加回去一次刷出几十条假问题。
- 还没做的（见 `docs/ROADMAP.md` 第 5 节）：网易 / Gmail / Outlook 的 IMAP 接入、QQ 广告邮件目录扫描（做成开关、默认关）。
- 想提升提取率，最有效的是拿真实漏取的邮件原文补规则，而不是继续猜形态。