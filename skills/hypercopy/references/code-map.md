# 代码地图

只列「改功能会碰到」的文件，`app/src/main/java/io/github/hypercopy/` 下。

## 入口与框架

| 文件 | 作用 |
| --- | --- |
| `App.kt` | Application，初始化渠道、调度、监听 |
| `Config.kt` | 所有常量：渠道 ID、超时、邮件窗口、OCR 上限、状态码 |
| `MiuiDevice.kt` | 是否支持小米超级岛（焦点通知） |
| `HyperLog.kt` | 环形日志 + 崩溃捕获（诊断日志里导出） |
| `ui/framework/MainActivity.kt` | 唯一 Activity + Compose 导航 |
| `ui/framework/AppScreen.kt` | 导航骨架、二级页脚手架 |

## 剪贴板与跳转

| 文件 | 作用 |
| --- | --- |
| `clipboard/monitor/ClipboardMonitorController.kt` | 按模式启动 LSPosed / Shizuku 监听 |
| `clipboard/monitor/ShizukuClipboardMonitor.kt` | 前台服务 + logcat 子进程 + 透明 Activity 读剪贴板 |
| `clipboard/monitor/ClipboardFocusRequester.kt` | 一次 shell 拿前台包名 + 拉起 Activity |
| `clipboard/handling/ClipboardTextHandler.kt` | 主处理链：粗筛 → 规则 → 去重 → 跳转 |
| `clipboard/jump/PendingJumpCoordinator.kt` | 岛 / 通知 / 多候选 / 分阶段收缩（最大的一个文件） |
| `clipboard/jump/MiuiSuperIslandNotification.kt` | 超级岛参数拼装 |
| `clipboard/privileged/*` | Root / Shizuku / Intent 启动策略 |

## 规则

| 文件 | 作用 |
| --- | --- |
| `data/rules/RuleConfig.kt` | 规则数据模型、JSON 读写、模板变量 |
| `data/rules/RuleEngine.kt` | 匹配 + 模板渲染 + 分组排序；`resolveRuleCandidates` 的 `isGenericBrowser` 负责把浏览器兜底踢出候选 |
| `data/rules/RuleGroup.kt` | 分组键推导、层号计算、跨层合并 |
| `data/rules/RuleRepository.kt` | 规则增删改查、导入导出、排序缓存 |
| `data/rules/CloudRulesRepository.kt` | 云规则拉取、已装判断（包名 + 名字主干） |
| `data/rules/RuleDiagnostics.kt` | 诊断：逐条规则的判定结果、规则库静态体检（只报正则/捕获组/目标未装；**带静态 `Regex`，别放主链路函数**） |
| `data/rules/RuleUsageOrder.kt` | 同层按命中次数排序（主链路，零静态状态） |
| `data/rules/TrackingParams.kt` | 洗掉 utm/spm 之类跟踪参数（主链路，零静态状态） |
| `data/rules/RuleChainCheck.kt` | 复制链路自检：排序 + 洗链接 + 正则编译，诊断页展示 |
| `data/rules/TriggerIndexSync.kt` | 触发正则索引同步进 system_server（带指纹） |

## 验证码

| 文件 | 作用 |
| --- | --- |
| `sms/SmsCodeExtractor.kt` | 提取核心：关键词 → 分级候选 → 紧邻规则 → 长 token 兜底 |
| `sms/SmsCodeDispatcher.kt` | 派发链：写剪贴板 / 注入 / 通知 / 记活动记录；`recordImageMiss`、`recordStaleMail` |
| `sms/SmsCodeDeduplicator.kt` | 同码去重（短信 + 邮件跨通道 60 秒）、未识别限流 |
| `sms/SmsCodeNotifier.kt` | 普通通知（带「填入」按钮） |
| `sms/SmsCodeIslandNotification.kt` | 超级岛形态（右侧按钮复制） |
| `mail/ImapClient.kt` | 最小 IMAP：`SEARCH` / `FETCH`、日期与 `From` 解码、HTML 去标签 |
| `mail/MailCodePoller.kt` | 轮询调度、游标、新鲜度、过期记账、空查连击、OCR 拼接 |
| `mail/MailPollPolicy.kt` | 轮询间隔与亮屏冷却的纯函数（白天/夜间、退避、连击） |
| `mail/MailIntent.kt` | 通知意图词门：这条通知值不值得 OCR / 即时收信 |
| `mail/MailCodeNotificationListener.kt` | 通知通道（含大图 OCR） |
| `mail/MailImageOcr.kt` | ML Kit 识别 + 放大/对比度重试 |
| `mail/MailRecency.kt` | 新鲜度判断（纯函数，可单测） |

## 数据与设置

| 文件 | 作用 |
| --- | --- |
| `data/events/EventLogRepository.kt` | 活动记录（3 天 / 100 条 / 验证码 30 条），`isCodeMiss`、`summarizeMisses` |
| `data/history/JumpHistoryRepository.kt` | 跳转明细（成功/失败/原因） |
| `data/settings/SettingsRepository.kt` | 所有开关与状态持久化 |
| `data/settings/FullBackup.kt` | 整机备份 / 恢复 |
| `data/rules/RuleTransfer.kt` | 规则包导入（增量合并）、导出（全量） |

## 界面

| 文件 | 作用 |
| --- | --- |
| `ui/pages/home/HomePage.kt` | 首页：状态卡、权限提醒、最近验证码、错过计数 |
| `ui/pages/history/JumpHistoryPage.kt` | 活动记录：全部 / 未识别筛选、跳转明细 |
| `ui/pages/rules/RulesPage.kt` | 规则列表与分组（最大） |
| `ui/pages/rules/RuleEditorPage.kt` | 规则编辑 |
| `ui/pages/rules/CloudRulesPage.kt` | 云规则 |
| `ui/pages/mailcode/MailCodePage.kt` | 邮箱验证码详情（进度、授权码、通知权限） |
| `ui/pages/settings/SettingsPage.kt` | 设置 + 导出中心 |
| `ui/pages/diagnostics/*` | 诊断与测试、规则测试段 |
| `ui/components/*` | 共用行、卡片、chip、图标、弹窗 |

## 单测（`app/src/test/java/...`）

`SmsCodeExtractorTest`（提取形态）、`SmsCodeDeduplicatorTest`、`ImapClientTest`、`MailRecencyTest`、
`MailImageContrastTest`（对比度纯函数）、`MailStaleAgeTest`（时长文案）、
`CodeMissSummaryTest`（错过判据）、`EventRetentionTest`、`RuleEngineTest`、`RuleDiagnosticsTest`。