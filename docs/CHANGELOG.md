## 1.373 — 规则页从「只有跳转规则」变成三类规则并排

模块干三种事：把剪贴板里的链接跳到对的 App、从短信里认出验证码、把不要的短信拦掉。
但「规则」这一页只装了第一种，验证码规则库和短信拦截规则各自挂在设置里，
用户看不出这三件事是同一层的东西。

现在规则页顶部多了一条分档：**跳转 / 验证码 / 拦截**，三类的查看和修改都在这里。

- **跳转**：原来那一整页，一个字没改（分类胶囊、云规则、排序、批量、导入全部照旧）。
- **验证码**：验证码规则库整体搬进来。能开关、能看每条规则的形态与长度区间，
  和原来那个独立页面是同一份数据、同一套读写——不是复制了一份。
- **拦截**：黑名单 / 白名单 / 关键词规则整体搬进来，增删改都在原地。

配套的收口：验证码规则和拦截规则原来各自把「读盘 + 改内存 + 落盘失败回滚」写在
自己的 Activity 里，现在抽成 `SmsCodeRulesSection` / `SmsBlockSection` 两个带状态的
组件，独立页面和规则页分区共用一份逻辑，以后改落盘策略只改一处。

切到验证码 / 拦截分区时顶栏会自己空下来：新建规则、排序、批量、导入、云规则这些
动作只作用于跳转规则，留在那里点了会改到看不见的规则。

设置里那两个入口保留，从首页提醒点进去还是直达。

## 1.372 — 整包备份补成真正的「全量」：拦截配置、记录、跳转历史都进来了

以前「导出整包备份」只导了 `prefs`、规则、分组、删过的云规则名册、短信关键词包账本。
剩下三份数据各自躺在 `filesDir` 的独立文件里，一份都没带上：

- `hypercopy_sms_block.json`：拦截总开关、黑名单、白名单、关键词规则；
- `hypercopy_events.json`：记录页的全部历史（验证码 / 短信 / 通知 / 通话 / 拦截）与统计；
- `jump_history.json`：跳转历史。

也就是说以前换机恢复之后，拦截是空的（总开关都关着），记录页和统计也是空的，
用户会以为「记录丢了」。备份格式升到 **format 5**，新增 `block` / `events` / `history` 三段。

导入时沿用老规矩「段缺失就不动本地」：format 4 及更早的备份没有这三段，
导入后本地这三份原样保留，不会被清空。格式号小于 5 的备份仍然照常识别。

恢复这三段时不按保留期再滤一遍——备份是那一刻的快照，跨时区换机、系统时间还没校准
时会把刚备份下来的记录全判成过期，只按条数上限裁。导入前的预检弹窗也会多一行
「另含拦截配置 N 条、记录 M 条、跳转历史 K 条」，避免用户不知道这次导入动了什么。

## 1.371 — 拦短信通知、提取后删短信：两个开关以前等于没开，现在真的生效

两个功能都是「装上了、开关也开了，但什么都不发生」。查下来是两处各自独立的硬伤。

**提取后删除短信**——删不掉的根因是定位条件写错了：

- 原来用 `address = ? AND date = ?` 去匹配，`date` 传的是 `SmsMessage.getTimestampMillis()`。
  但短信库里的 `date` 是**这条短信入库的时间**，`getTimestampMillis()` 是 PDU 里的短信中心时间
  （对应 `date_sent`），两者常差几秒，等值匹配一条都命中不了——所以这个功能从头到尾删的都是 0 行。
- 现在改成：先在 SQL 上按时间圈（±1 天），号码归一后比（只比数字，容忍一侧多带 `86`），
  正文对得上的优先（±10 分钟窗口），正文对不上就只认「2.5 分钟内最近的一行」，
  最后按 `_id` 精确删**一行**，不再用 `WHERE` 批量删。
- 短信应用常常晚于我们一步才把短信写进库，所以删不到会隔 300ms 再试，最多 6 次。

**拦掉短信应用通知**——两个原因叠在一起：

- 原来只靠 `onNotificationPosted` 回调。可实际时序是「短信到 → 短信应用立刻弹通知（百来毫秒）
  → 我们的进程可能还在启动 → 提取出码」，通知几乎总是先到，回调那一刻还没有码可比，
  而这条通知不会再来第二次回调。现在提取出码以后**主动扫一遍当前挂着的通知**，
  谁带着这个码就撤谁；两个方向都覆盖，谁先谁后都能撤掉。
- 会话式通知（MessagingStyle）的正文在 `EXTRA_MESSAGES` 里，`EXTRA_TEXT` 是空的。
  原来只读 `EXTRA_TEXT`，这类短信应用的通知一律被判成「没有文字」放过。
  新增 `SmsNotificationText` 统一提取（含 `EXTRA_MESSAGES`、`EXTRA_SUMMARY_TEXT`）。
- 系统答不出默认短信应用时（`getDefaultSmsPackage` 返回 null），原来直接放弃；
  现在回落到已知短信应用包名表兜底。

**拦截规则命中「不处理」时，也撤掉那条通知**：

- 以前只记一条拦截记录，短信应用的通知照样躺在通知栏里——用户看到的效果是「拦了个寂寞」。
  现在规则判成 `Skip` 时，按正文开头一段匹配，把对应那条通知撤掉。
  仍然受「拦掉短信应用通知」总开关管辖，关着就一条都不碰。

前提照旧：需要授予**通知使用权**（`MailCodeNotificationListener` 服务），没给的话界面上这一项无效。

单测 948 → 950（拦通知守卫新增 2 条：系统答不出默认短信应用时按已知包名兜底、
显式默认短信应用优先于已知包名表）。

## 1.370 — 规则漏洞收口：验证码规则库补四道闸、规则启停可恢复、拦截不再被验证码开关牵着

对全模块规则做了一轮审计，把「规则库比老提取器宽松」这件事查实了：规则库先跑、命中就返回，
而它只有「关键词 + 形状 + 长度 + 日期排除」四件事，老提取器那六道防线一条都没带过去。
12 条真实形态的短信并排跑，规则库错了 7 条：

| 样本 | 改前规则库 | 老提取器 |
|---|---|---|
| `【铁路12306】…验证码为 726451`（码在 60 字窗口外） | `12306` | 726451 |
| `【携程】验证码已发送至 138****8888` | `8888` | 无 |
| `【携程】上一次的验证码 309417 已过期，新的为 771234` | `309417` | 771234 |
| `【携程】航班号 1234 已值机` | `1234` | 无 |
| `【中国移动】可用积分 604218 兑换好礼` | `604218` | 无 |
| `【淘宝】订单 582014 已发货` | `582014` | 无 |
| `【浙江政务服务】社保缴费记录 726451` | `726451` | 无 |

- 新增 `data/rules/SmsCodeGuards.kt`，把四道闸抽成一份共用判据（老提取器改为委托它，行为不变）：
  打码手机号尾号、紧跟在候选后面的「已过期 / 已失效」、候选前面 10 个字内的非码标签
  （订单 / 单号 / 积分 / 余额 / 金额 / 航班 / 车次 / 记录 / 卡号 / 电话 …）、
  9 位以上落在订单电话语境的候选。`SmsCodeRuleEngine` 每个候选都过这四道闸。
- 规则库「窗口取不到码 → 全篇再扫一遍」这条兜底原来不跳过关键词本身，号段会被当码；
  现在两遍都用同一份关键词区间（`keywordRanges`），修掉 `12306` / `10086` 自吞。
- 规则启停：`SmsCodeRuleRepository.rules()` 不再 `filterNot` 掉停用的内置规则——以前关掉一条
  它就从列表里消失，界面上再也点不回来，只能清数据；现在停用只是 `enabled = false`，
  由引擎按 `enabled` 过滤。顺带修掉自定义规则开关是摆设（`enabled` 既不落盘也不参与过滤），
  删掉无人调用的 `isEnabled()`，合并逻辑抽成纯函数 `mergeRuleStates()` 便于单测。
- 拦截与验证码解耦：`SmsIntake` 原来开头就 `if (!readSmsCodeEnabled()) return false`，
  只想拦垃圾短信、不想动验证码做不到；`SmsCodeReceiver` 的入口门槛同样只看验证码开关。
  现在两个总开关各自生效（新增 `SmsIntake.wanted()` 给广播入口用），拦截记录、短信记录照常留。
- `trimTriggerWildcards` 不再把 `.*?xxx` 裁成 `?xxx`（那样正则编译失败，规则静默永不命中）；
  惰性量词原样保留，尾部 `.*` 仍照旧裁掉。
- `SmsBlockMatcher.normalizeSender` 的 `+86` 归一放宽：`+8610690000` 这类带国码的短号
  以前归不成 `10690000`，规则写 `10690000` 匹配不上。

单测 938 → 948（新增 10 条：窗口外号段、打码尾号、已过期旧码、四类非码标签、正例不回归、
惰性量词、+86 短号、规则启停合并）。

## 1.369 — 邮件判定分三档：主题判意图、发件人不再放水、弱信号限流

上一版把「要不要立刻收信」前移到通知主题上，但判据只有一个大杂烩词表，`TITLE + TEXT + 摘要`
拼成一串一起比。实际用下来有明显漏洞：**通知标题位是发件人**，发件人叫「XX 验证中心」时，
它发的每封营销邮件都带着「验证」二字，等于全放行；反过来「登录领券」这类营销标题又会被「登录」
「账户」放过去。

- 三档判定 `MailIntent.hintOf(subject, sender)`：
  - **Strong**：主题或发件人出现强词（验证码 / verification code / passcode / OTP …）→ 试通知图片
    （认得到就派发）+ 立刻强查收信；
  - **Weak**：主题只写「登录 / 安全提醒 / sign-in / security」这类间接说法 → 只强查收信，不跑 OCR；
  - **None**：其余一律不催，交给定时轮询（最坏晚一轮）。
- 主题与发件人分开取：新增 `notificationSubject()` 只读 `BIG_TEXT / TEXT / TEXT_LINES`，
  `TITLE` 位单独当发件人。弱词只认主题——发件人叫「验证中心」不再放水；强词两个字段都认。
- 负向词否决（只否决弱词）：促销 / 优惠 / 领券 / 大促 / 退订 / 账单 / 发票 / 物流 / invoice /
  coupon / sale / unsubscribe 等命中就不催，压掉「登录领券」「账户安全月」这一类。
  强词不受否决——漏一个真码的代价比多拨一次 IMAP 大得多。
- 弱信号小时配额：同一小时最多 6 次弱信号强查，超了只记日志、等定时轮询；强信号不限次数。
  配额记在服务实例上，系统回收后归零，只用于防连续轰炸。
- 词表补：`验证密码 / 驗證密碼`、`single-use code / confirmation code / access code` 进强词，
  `解锁 / 解鎖` 进弱词。
- 单测 931 → 938。

## 1.368 — 夜间不再单独一档，版本号去掉 v 前缀

邮件这条线现在按主题判「这封值不值得立刻收」，夜间那条单独规则就只剩副作用了：夜里空查本来就会
退避到 1 小时，而真在凌晨收到一封码之后，接下来的几轮还得干等一整小时。这一版把它撤掉。

- `MailPollPolicy` 去掉 `isNight` / `NIGHT_START_HOUR` / `NIGHT_END_HOUR` / `NIGHT_INTERVAL_MINUTES`，
  统一成 `BASE_INTERVAL_MINUTES = 15` + 空查退避（30 → 60 封顶）。抓到邮件仍立刻回到 15 分钟，
  夜里也一样，白天夜里一个口径。
- 新增 `MailPollPolicy.intervalMinutes(streak)`：判「邮件是不是这一轮才到的」用的窗口，现在和闹钟
  间隔同一处算出来，不再由调用方自己做除法。
- 调用点同步：`MailCodePoller.schedule`、`pollNow` 里的间隔记账、邮箱页「下次检查」都不再传小时。
- 中英文页脚文案同步：去掉「夜里按小时」的说法，写明白天夜里一个节奏。
- 版本号：`versionName` 从 `v1.367` 改成 `1.368`，不再带 `v` 前缀（商店与系统读到的是纯版本号；
  `VersionCompare` 本来就 `removePrefix("v")`，升级比较不受影响）。
- 单测仍 931：删掉夜间窗口那条，换成「夜间同节奏」与「分钟口径与闹钟同源」两条。

## v1.367 — 后台两处收着用：WebView 池空闲回收、邮件通知先看主题

这一版只动「白费的电」，没动功能逻辑：邮件定时轮询的节奏（白天 15 分钟起、空查翻倍到 60 分钟、
夜间按小时）、亮屏补查冷却、退避策略全部保持 v1.97 以来原样。

- WebView 池：解短链用的那个实例以前只清页面、不销毁，等于长期留着一个 Chromium 渲染进程
  （100–200MB）。现在池子空闲 3 分钟就 `destroy()`；期间有新解析进来会撤掉计时器（`acquire` 里
  先 `removeCallbacks`，避免解析到一半被拆）。下次用到重新初始化，多约 100ms。
- 邮件通知：以前只要白名单邮箱弹了「没有数字」的通知，就无条件催一轮「查一次 + 连查 5 次」，
  促销、发货、账单通知一样触发。现在先过一道宽词表 `MailIntent.shouldPoll`（验证 / 校验 / 登录 /
  安全提醒 / 账户 / code / verif / sign-in / security / password / otp …），像发码才催，其余直接
  跳过、交给 15 分钟的定时轮询兜底。
- 强词弱词分工不变：`hasCodeIntent`（窄词表）仍然只管 OCR，弱词命中只决定「要不要收一次信」，
  不让营销邮件去跑 ML Kit。
- 单测 927 → 931：新增 `shouldPoll` 的正反例；接线测试改成守住「像发码才催 + 跳过分支落在
  requestPoll 之前」。

## v1.366 — 规则补一轮，顺手补上项目说明

**跳转逻辑一行没动**：云端规则库（`link` 70 条 / `text` 4 条 / `sms` 3 包）本次一条未改，
三级优先链、首条命中即停、候选排序全部照旧。改的只有内置验证码规则、分组推断和一处取码边界。

- 验证码内置规则：通用中文关键词补「验证密码」（工行、中国移动就是这么写的）；银行组补
  微众 / 网商 / 浙商 / 渤海 / 恒丰 / 村镇 / 汇丰 / 渣打 / 花旗 / 东亚 / 中银香港 / 招商永隆；
  运营商组补「宽带」。
- 新增六组专项规则：证券基金保险、出行与航旅、企业办公、游戏、教育、海外服务。
  只新增优先级数值，既有规则的数字一个没改——匹配顺序保持原样。
- 提取器关键词补「验证密码 / 驗證密碼」；早年只认「验证码 / 校验码」这一路写法时，
  银行那种「短信验证密码：123456」的句式是靠邻近窗口撞上的。
- 分组推断补：网盘 OneDrive / Google Drive / Dropbox / MEGA；音视频 喜马拉雅 / QQ 音乐 /
  酷狗 / 番茄小说 / 咪咕视频；购物 唯品会 / 得物 / 盒马 / 叮咚买菜；社交 微信 / QQ / 豆瓣；
  工具 UC 浏览器 / 百度 / 百度地图；出行 铁路 12306 / 携程 / 飞猪 / 去哪儿。
  其中两条顺序是硬约束：QQ 音乐必须排在社交 QQ 之前，UC 浏览器必须排在通用浏览器之前。
- 引擎修一处：关键词本身就是号段时（12306 / 10086 / 95588），窗口从关键词起算会把号段
  当成验证码。现在窗口里每一处关键词的位置都跳过，而不是只跳过最早那一处。
- 项目说明：新增 `LICENSE`（GPL-3.0）；README 中英文「来源与致谢」补上能力移植来源
  （信驿 Relay，GPL-3.0）与规则预设出处，「许可证」一节写明整体按 GPL-3.0 发布。
- 单测 912 → 927。

## v1.365 — 通知记录：应用推了什么，记录页能翻

前四版把短信那条线做齐了（记录 → 规则库 → 拦截判定 → 删短信/拦通知 → 拦截设置页），
可「记录」这块在信驿里还有一类：**通知**。这一版补上采集侧，短信之外也能看到应用都推了什么。

- `notice/NoticeGate`：纯判定——总开关、跳过自己、跳过常驻通知（`FLAG_ONGOING_EVENT`）、
  跳过汇总通知（`FLAG_GROUP_SUMMARY`）、没正文的不记。
- `notice/NoticeRecorder`：复用邮箱验证码那条 `NotificationListenerService` 通道，独立于邮箱开关
  （邮箱关着也照样记通知）；正文按 大文本 → 文本 → 多行文本 的顺序取；应用名进 `source`、
  通知标题进 `detail`、正文摘要进 `body`；同一条通知 60 秒内只记一次（key = 包名+标题+正文）。
- `EventKind.Notice`：名额单开一组 300 条 / 3 天，不跟验证码、短信抢配额；统计卡多一行「今日通知」。
- 记录页筛选多一档「应用通知」；这类行标题位放应用名，下面依次是通知标题和正文摘要
  （短信行沿用原样：标题位放来源、下面一行正文，不会重复显示两遍）。
- 设置 → 短信与验证码 里加「记录应用通知」开关，默认**关**，中英文案齐。
- `NoticeGateTest` 10 条；单测 902 → 912。

## v1.364 — 拦截规则设置页：黑名单、白名单、开关都能点了

v1.362 把判定做完了，但规则只能写 JSON——用户看不见、也改不了。这一版把入口补上，
判定逻辑一行没动。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 拦截规则没有任何界面，`hypercopy_sms_block.json` 只能手改 | 一个开关默认关、规则永远为空的功能等于没做；用户连「加一条号段」都无路可走 | 新增 `SmsBlockActivity` + `SmsBlockPage`：总开关、黑名单列表（逐条开关/删除）、白名单列表（逐条删除），设置页「短信验证码」卡片下多一个入口 |
| 号码规则最容易踩的两个坑（`+86`/空格写法不统一、重复添加）散在界面里判 | 这类判断写在 Composable 里只能靠手点验证，改一次错一次 | 抽出 `SmsBlockDraft`：归一（复用 `normalizeSender`）、四类校验（空 / 非数字 / 号段太短 / 坏正则）、按「类型 + 归一后内容」去重，全部纯函数 |
| 号段写两位（比如 `10`）能存进去 | 两位前缀会把整段号码连坐，用户看到的是「一堆验证码突然收不到了」，且很难联想到是这条规则 | 号码/号段至少三位；正则一律先试编译，坏正则当场拒掉，不等到收短信才失效 |
| 写盘失败时界面已经切过去了 | 用户以为规则生效，重新进页面发现还是老样子，比直接报错更难查 | 先改内存再落盘，失败回滚并 toast「保存失败，请重试」 |
| 白名单语义没在界面上说清 | 「加了白名单还是被拦」几乎一定是它和黑名单同时命中，用户不知道谁优先 | 总开关下面一行常驻说明：白名单优先，命中白名单就一律放行 |

单测 888 → 902（新增 `SmsBlockDraftTest` 14 条）。

## v1.363 — 拦截执行（第二批）：提取后删短信 + 拦掉短信应用自己的通知

用户点名的两件事：码拿出来以后，那条短信该消失；短信应用不该再单独弹一条和我们重复的通知。
两件都必须在有权限的地方做，所以这一版第一次把「删短信」的请求从 App 递到 system_server。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 验证码已经在剪贴板 / 输入框里了，短信还留在收件箱 | 用户要的是「码拿走、短信别留」，尤其是一条条验证码堆在会话列表里的时候 | 新增 `SmsDeleter` + hook 侧 `registerDeleteSmsReceiver`：提取成功后由 system_server 按「号码 + 入库时间戳」删掉那一条；普通应用没有 `WRITE_SMS`，只能借系统身份 |
| 每次来验证码，通知栏出现两条：我们的带「填入」、短信应用那条没有 | 两条说的是同一件事，用户还得自己分辨点哪个，点错就跳进短信应用 | 新增 `SmsCodeEcho` 记住刚认出的码（20 秒内有效），通知监听里遇到默认短信应用的通知、且正文带这个码时撤掉它；`SmsNotificationGuard` 把三个条件收成一处纯函数 |
| 删短信、拦通知都是不可逆 / 容易误伤的开关 | 删错了找不回；拦通知拦错了会让人以为短信没到 | 两个开关都默认关，只在验证码开关打开时才在设置里露出来；拦通知只认「默认短信应用 + 正文含刚认出的码」 |
| 通知正文的取法在两处各写了一遍 | 邮箱侧改了字段，短信抑制那边就漏认，同一件事出现两套口径 | 抽出 `notificationText()`，两边共用 |

原来 v1.362 的拦截规则判定已经在路上了，规则设置页仍留在下一批。

## v1.362 — 拦截地基（第一批）：黑名单判定 + 白名单兜底 + 拦截记录

把「短信拦截」的判定层先落地：规则怎么比、谁优先、命中后记什么。这一版还没有设置页，
也还没有真的动短信本身（删除短信 / 拦系统通知），那两件都要在 system_server 里做，一起放到下一批。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 短信进门后只有「提取验证码」一条路，没有任何地方能判定「这条我不想要」 | 营销短信会被当成普通短信记进记录，还得跟着走一遍提取；用户想去掉它们，只能进系统短信应用单独设 | 新增 `SmsIntake`：短信进门先过拦截判定，命中就记一条拦截、按规则动作决定要不要继续提取 |
| 号码没有归一：广播里是 `+8610690000`、短信库里是 `10690000`、用户手填的又常带空格 | 同一条规则在三个地方表现不一样，用户会以为规则没生效 | `normalizeSender`：只留数字、去掉 `86` 前缀；号码/号段/正则三种都先归一 |
| 白名单和黑名单谁优先没说清 | 一旦把银行短号误拦，用户第一反应是「验证码收不到了」，代价远大于漏拦一条营销短信 | 白名单优先：号码或号段在白名单里就一律放行，哪怕同时命中黑名单 |
| 用户手填的正则是可能写错的 | 一条坏正则如果抛异常，整条拦截链会失效，甚至让收短信这条路径崩掉 | `SmsBlockMatcher.regex` 统一吞异常返回 null；坏规则按「不命中」处理，绝不误拦 |
| 被拦的短信没有痕迹 | 用户排查「某个验证码怎么收不到」时，看到的是「没有这条短信」，而不是「它被某条规则拦了」 | 新增 `EventKind.Block`，记录里写清命中的是哪类规则和哪个模式，记录页加「拦截」分类 |

规则目前存在 `hypercopy_sms_block.json`（整份读写，走 `AtomicWrite`，坏文件退回备份），
总开关默认关闭——没有设置页之前，它不会自己生效。

核过没问题的：验证码提取与通知链没有改动（拦截只决定「要不要往下走」）；
`SmsCodeBridgeReceiver` 与系统广播两条入口的去重仍在同一条闸上做；
记录的分组名额（跳转 100 / 验证码 30 / 短信 200）不受拦截记录影响，拦截与短信共用短信那份额度。

单测 861 → **883**（新增 `SmsBlockMatcherTest` 11 条：总开关、号段、精确号码、+86 归一、
内容正则、白名单优先、只记不拦、停用规则、首条命中、坏正则、空号码）。

下一批：短信拦截设置页（规则增删改 + 白名单）→ system_server 侧执行（提取成功后删除短信、
拦掉短信应用自身通知）。这两项都还没做。
## v1.361 — 验证码规则库：按机构认码，命中规则写进记录

上一批把短信本身记进了记录，这批解决「同一个码，不同机构写法不一样」的问题。
以前只有「一张内置关键词表 + 一个全局正则」，用户想适配自家公司的口径，只能改那个全局正则，
改完别的写法全被带偏。现在改成一条条独立的规则，按优先级依次匹配。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 识别只有一条路：内置关键词 + 可选全局正则，所有机构共用同一套 | 银行是 6 位、企业 SSO 是 6-8 位字母数字、海外服务可能是纯字母；挤在一个正则里只能取交集，等于谁都不准 | 新增 `SmsCodeRule`：机构名 / 关键字 / 码的形状（数字·字母·混合）/ 长度区间 / 可选正则 / 优先级 / 示例。`SmsCodeRuleEngine` 按优先级从高到低逐条试，第一条出码就停 |
| 内置规则和用户规则混在一起，改不了也关不掉 | 通用词表不可能覆盖所有公司；想关掉某类误判（比如把「银行」规则关掉）没有入口 | 内置 8 条只读规则分两档：专项（银行 70 / 支付 65 / 运营商 60 / 电商 60 / 开发者平台 55 / 政务 55）与通用兜底（英文 20 / 中文 10）。用户能逐条开关，关掉的 id 存进 prefs，自定义规则另存 JSON |
| 记录里只有「来源 + 码」，看不出是哪种口径认出来的 | 用户反馈「这条码认错了」时，没有线索可查：是银行规则认的，还是通用规则兜底蒙对的，完全看不出 | `EventEntry` 新增 `ruleName`，命中哪条就写哪条；记录页验证码行第二行显示「规则：银行」 |
| 日期形状会被当成码：`您的验证码是 20261221` | 8 位日期正落在通用规则 4-8 位区间里，认出来就是废码 | 引擎里排除 4 位年份（1900-2099）与 8 位日期（月 1-12、日 1-31） |
| 全角数字（`８３１９０４`）认不出 | 少数国产模板这么写，所有正则都会漏 | 匹配前归一成半角 |

核过没问题的：规则库没命中时，`SmsCodeDispatcher` 仍然走原来的关键词 + 自定义正则那条路，
行为与 v1.360 完全一致；验证码去重、通知的「填入/复制」、超级岛、邮件验证码链路都没动；
关掉的规则只影响匹配，不删记录、不改历史。

单测 861 → **872**（新增 `SmsCodeRuleEngineTest` 11 条：银行/通用/英文/日期排除/全角归一/关规则/
自定义优先级/正则取捕获组/纯数字不吃混合码/长窗口/内置 id 不重复）。

**这两项还没做**（用户已确认加入清单）：提取成功后删除原短信、拦截短信应用自身的通知。

## v1.360 — 记录基座：短信记录进来，记录页分类型、带统计

这一版开始把「信驿 Relay」里对得上的三块往 HyperCopy 里搬（验证码 / 拦截 / 记录），
这是第一块：记录。以前记录里只有「跳转事件」和「验证码」两类，短信本身完全没有痕迹——
认不出码的短信在记录里只剩一句「未识别」，正文一句也看不到。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 记录只有两类：跳转事件 + 验证码。短信本身（不管有没有码）一条都不留 | 用户想问「刚才那条短信到底来没来、说了什么」，只能进系统短信应用翻；认不出码的那种连痕迹都没有，排查只能靠回忆 | 新增 `EventKind.Sms`，每条短信进记录时带上来源（号码尾号）和正文摘要；`SmsInboxRecorder` 统管，先记短信再进验证码处理，顺序反过来就只剩「未识别」 |
| 系统广播与 system_server 转发两条入口都会收到同一条短信 | 不去重就是每条短信记两遍，记录页立刻变成「什么都记了两条」 | 按「发送方 + 正文」在 3 秒内只记一次；两条入口都不能删（hook 没装时只剩广播那条） |
| 保留策略只有一个数字：3 天 / 100 条，验证码上限 30 条 | 短信一天几十条很正常，会和跳转事件抢同一个 100 条名额，把「为什么没跳」的痕迹挤干净 | 名额按组分：跳转事件 100 条 / 3 天、验证码 30 条 / 3 天、短信 200 条 / 7 天；`trimToLimits` 改成逐组裁，超了只删本组最旧的 |
| 记录页只有「全部 / 未识别」两档筛选，没有短信这一档，也没有任何统计 | 短信进来以后不分类就没法只看短信；用户也看不到「今天收了几条码、几条短信」 | 筛选改成 全部 / 验证码 / 短信 / 未识别 四档，每档自带空态文案；页顶加统计卡：今日验证码（含未识别数）、今日短信、近 7 天短信 |
| 只有验证码行把码放在标题位，短信行没有合适的位置放「谁发的」 | 一条短信的可辨识信息是来源和正文，标题位放「收到短信」四个字等于什么都没说 | 短信行标题位放来源（尾号），下面一行是正文摘要；长按/点击复制整条正文而不是 120 字摘要 |

同时把「中性色」加进 `StatusColors`：短信这种纯记事记录既不是成功也不是警告，
以前只能借绿色或橙色，读起来都带判断。

核过没问题的：验证码/邮件派发链一条没动（`SmsCodeDispatcher` 只在两条入口里多调了一次记录）；
验证码去重、`SmsCodeNotifier` 的填入/复制两个动作、超级岛都照旧；跳转事件与记录的读写、
`JsonListStore` 的原子写与坏文件兜底没有改动；作业记录页的「复制这一行」仍是一条路。

单测 854 → **861**（新增 `RecordStatsTest` 7 条：短信 7 天保留、验证码/跳转仍 3 天、
短信名额独立、旧短信先删、统计口径与零点边界）。`EventRetentionTest` 两处断言按「分组名额」
改写：跳转 100 条 + 验证码 10 条不再被压到总数 100。

下一步（未做）：验证码规则库（多规则 + 优先级 + 命中回显）→ 拦截（黑名单 / 关键词白黑名单 /
脱敏）→ 通知与通话记录采集。

## v1.359 — 那条「第三次大岛」其实不是第二次提交 / 彻底去掉「复制直达」

v1.358 那道「同落点只上一座岛」的闸，在真机上看起来还是弹了两次。用户给出的时序把真相说清了：
**大岛（含按钮）→ 小岛 → 大岛（不含按钮）**，而且「点一下第一次的岛就不会再出现」。
那不是两次提交，是收成小岛那条更新被系统又摊开了一次。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 8 秒没人点就收成小岛，而小岛那次重发的参数里仍然带着大岛区域（`bigIslandArea`）和 `islandFirstFloat`。系统每收到一次带大岛区域的更新，就把岛重新摊开一次 | 用户看到「大岛 → 小岛 → 又一个大岛」，这次的大岛没有跳转按钮，既不能点也没意义，像模块坏了；点过一次岛之后 `pending` 已清空、不再重发，所以「点了就不再弹」 | `MiuiIslandParam.build` 加 `withBigIsland`：`applySmall` 传 false，小岛那条更新把 `bigIslandArea` 整段省掉，`islandFirstFloat` / `needCloseAnimation` 跟着关；点小岛展开时走的仍是 `apply`，大岛与按钮照常回来 |
| v1.358 的去重只比 `pending.jump.targetUrl`。落点 Intent 只按包名拉起 App（模板里没拼 URL）时 `intent.data` 是 null，两个 null 按「说不清」处理，闸等于没装 | 夸克这类网盘规则的落点就是「拉起云取/夸克」，地址在剪贴板原文里而不在 Intent 里，一次都没被拦下 | 判重改成「落点指纹」：先取 `targetUrl`，取不到就退回**剪贴板原文里第一个 http(s) 链接**。两次文本不同但链接同一个，指纹一致 |
| 就算指纹能对上，`pending` 一旦过期（多候选 8+5 秒）或被点掉就清空，紧接着送进来的同一条又成了新跳转 | 解析短链、落地页解析那条路是异步行进，慢一点就会跨过岛的时限，于是还是两座岛 | 额外记一份「最近上岛的指纹 + 时刻」，10 秒内同指纹一律不再上岛；窗口比大岛寿命短，用户十几秒后真的再复制同一条仍会正常弹 |
| 地址比较原来只忽略末尾斜杠 | 夸克的分享链接带 `#/list/share` 前端路由，两版文本一个有片段一个没有就会判成两条；scheme/host 大小写同理 | `normalizeTarget`：去 `#` 片段、去末尾斜杠、scheme 与 host 转小写；查询参数保持原样（`?id=1` 与 `?id=2` 是两个页面） |
| 「复制直达」要 hook `com.xiaomi.aicr`（澎湃 AI 引擎）：8 个 `CopyDirect*` 文件约 1400 行、11 个单测、作用域里一个额外包、设置里一个「小米复制直达（气泡）」选项、诊断页一张卡 | 系统气泡第二条链路和超级岛抢同一件事：气泡被改/没被改都看不出来，还多注入一个进程；实际收益只是「换掉系统气泡里的目标 App」，而岛已经把这件事做得更清楚 | 整条删掉：`scope.list` 与 `xposed_array` 只剩 `system`；`JumpNotificationMode.MiuiDirect` / `JumpDelivery.Silent` / `jumpNotificationPostMode` 一并移除；设置选项、诊断卡、`CopyDirectStatus`、`RuleSnapshotSync`（只为 aicr 进程推规则快照而存在）全部删除 |

核过没问题的：剪贴板 hook 本来就挂在 `system_server` 的 `ClipboardService` 上，删掉 aicr 之后
监听链路一条不少；`submit` 的判重仍在「跳转方式」判定之前，直接跳转模式（`None`）不受影响；
「就在目标应用里复制」那道闸、候选按钮、清空剪贴板开关都没动；老用户 prefs 里若还存着
`miui_direct`，`JumpNotificationMode.from` 认不出来会退到「不提醒」，不会弹两套 UI。

删掉的单测 12 个（11 个 `CopyDirect*Test` + `DiagnosticsCopyDirectTextTest`），改的 6 个
（`JumpDeliveryTest`、`AppNotificationChannelsTest`、`IslandBypassVisibilityTest`、
`XposedScopeConsistencyTest`、`DeadCodeGuardTest`、`DiagnosticsVerdictColorTest`）；
`SameTargetIslandTest` 4 → 8 条、`IslandParamHardeningTest` 3 → 4 条，
新增指纹、归一化与小岛形态的用例。单测 907 → **854**。

## v1.358 — 三条「复制完没结果」的收口：同链接不再弹两次岛 / 浏览器兜底 / 记录页换条路

用户实测反馈：v1.356 上复制夸克网盘链接会连着弹两次超级岛。顺着这条把「复制完到底怎么了」
这一路的三个缺口一起收掉。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 夸克这类 App 复制分享时会连写两次剪贴板：先写纯链接，紧接着写一整段「我用夸克网盘分享了…链接：https://…」。两次文本不同，`ClipboardTextHandler` 的文本去重（1.5 秒同文才算重复）挡不住，于是同一条链接连上两次岛 | 用户看到的是「复制一下弹两次」，会以为模块坏了或者复制了两遍；第二次还把第一次的按钮顶掉，正在点的那一刻会跳空 | `PendingJumpCoordinator.submit` 先比落点地址：岛上挂着的这条和新来的这条地址相同（只忽略末尾斜杠）就不再提交。地址说不清（`Intent` 没有 data、URL 为空）时按「不是同一条」处理——宁可多弹一次，也不能把该弹的吞掉 |
| 短链解析失败后，兜底只交给「专属 App」（`SystemLinkHandler.createJump` 明确把通用浏览器排除在外），交不出去就整条链路静默结束 | 短链解开后落到一个普通网页、只有浏览器能打开时，用户看到的是「复制完什么都没发生」，连岛都不出现，记录里只剩一条解析失败 | 解析失败分支补第二道兜底 `fallbackToBrowser`：直接发 `ACTION_VIEW`（不指定包名），交给默认浏览器；连浏览器都解析不到时仍然保持静默，不弹一个必然失败的按钮 |
| 记录行的尾部按钮只有「重试」，而重试只对「启动了但没起来」有意义；目标 App 压根不认这类链接、或者只把 App 拉起来没进页面时，记录行什么都没有 | 这两种情况下用户唯一能做的是回剪贴板再复制一遍——结果还是一样。明明有一条现成的路（浏览器）却没给 | 尾部按钮改由 `historyRowAction` 决定：能重试的给重试（不并列两个按钮），重试没意义的给「浏览器打开」；成功记录与老记录（结果为空）一律不给 |

实现上把「这条落点最终打开哪个地址」收成 `PendingJump.targetUrl` 一个属性（Intent 取 data），
没有在协调器里再摆一个 `when (jump)` 分发——那条「跳转分发只有一处」的守卫测试仍然成立。

核过没问题的：`sameTarget` 只在地址都不为空时判同一条，查询参数不同视为不同页面；
`submit` 里的去重放在「跳转方式」判定之前，气泡模式（`JumpDelivery.Silent`）没有岛，不受影响；
`expire` 与 `confirm` 都会把 `pending` 置空，岛收起后再复制同一条链接仍会正常上岛；
浏览器兜底沿用 `systemLinkClearClipboardAfterJump`，不新增任何设置项；记录页「浏览器打开」对非 http(s)
链接会说一句打不开，不会点了没反应。

单测 900 → **907**（`SameTargetIslandTest` 4 条 + `JumpRetryPolicyTest` 3 条）

## v1.357 — 前后逻辑冲突：「就在目标应用里复制」的闸，换规则之后没人再判

v1.356 给短链解析加了「解开后二次分发」：真地址归另一条规则，就换那条规则重拼意图。
但「同 App 不跳」这道闸只在入口判过一次，判的是入口规则自己的目标包。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 入口那条 `WebViewResolveAndOpen` 规则在 `handle()` 里判过 `shouldIgnoreJump(rule.target.packageName)`，可二次分发换了规则之后，`submitIntentJump` 里那道闸走不到——`startWebViewResolve` 的解析分支是自己拼 `PendingJump.IntentJump` 直接提交的 | 同一个设置两条提交路径两种待遇。具体场景：用户在淘宝里复制一条 `t.cn` 短链，解开后真地址归淘宝规则，目标包 = `com.taobao.taobao` = 复制来源，本该被「同 App 不跳」拦下并记一笔，实际却把淘宝又拉起来一次、还顺手清空剪贴板 | 在换规则、拿到 `targetPackageName` 之后、`submitJump` 之前补判一次 `shouldIgnoreJump`；命中就走 `recordIgnoredSameApp` 记一笔再 `return@launch`，与另外两条提交路径口径一致 |

核过没问题的：入口那道闸保留（它拦的是「规则目标就是当前 App」的更早一步，早拦能省掉一次短链解析的网络请求）；
`activeRule` 已确定之后才判，换规则与不换规则（`effective == null` 退回入口规则）两条都覆盖；
候选按钮 `buildAlternatives` 本来就逐个候选判闸，不受影响；清空剪贴板开关只在真提交时才生效，被拦下不会误清。

单测 899 → **900**（`SameAppSkipRecordTest` 加一条：换规则那段里闸必须在提交之前）

## v1.356 — 功能欠缺：跟一墨工具学到的三件事落地（变换链 / 链接部件 / 落地页解析 + 二次分发）

对着同类 App「一墨工具」（`com.moting.floatwidget`）的规则引擎逐条比过之后，挑了三条跟我们缺口对应、
又完全能落在现有规则体系里（不动优先级分层、不动分组、不新增权限）的做法补上。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 分享链接常常套了两层编码（QQ 群分享的 `busi_data=` 是「URL 编码 + Base64」），模板里只能整条塞给目标 App | 拼出来的地址目标 App 解不开，表现是跳过去停在首页或报错；这类链接恰恰是群里转得最多的 | 占位符加变换后缀：`${r1_url_dec_b64_dec}` 这样在变量名后叠 `_url_dec` / `_url_enc` / `_b64_dec` / `_b64_enc`，从左到右依次作用。任何一步失败退回上一步的值，宁可拼原文也不拼出半个地址；`${r1_3_b64_dec}` 这类坏下标仍照旧体检报错 |
| 深链模板只能整条插链接，写不出「只要域名」「只要路径」 | 不少 App 的 scheme 要的是 `surl=${path}`、`domain=${host}` 这种部件，以前只能靠提取正则硬凑 | 内置 `${url}` `${scheme}` `${host}` `${path}` `${query}`，取值口径与 `${url:input}` 一致（先取跳转后地址，再取剪贴板原文） |
| 短链解析只跟一跳 302，落地页形式的中间页一律解析失败 | `t.cn`、`dwz.cn` 这类返回的是 200 的中间页，真地址埋在 `<meta refresh>` / `window.location` 里；旧逻辑解析「成功」但结果还是原地址，看着像没反应 | 新增 `LandingPageExtractor`（纯函数，认 meta refresh / `location=` / `location.replace|assign`，还原 `&amp;`、`\u0026`、`\/`，只收 http(s)，`<script src>` 明确不收）；`OneRedirectResolver` 改成最多 4 跳、遇环即停，200 且是 HTML 时抓前 64KB 交给它 |
| 短链解开后仍用入口那条规则拼参数 | 「t.cn → 淘宝商品」「dwz → 夸克分享页」这种链路，真地址归另一条规则管，用入口规则抽必然抽不到，于是报「解析失败」 | 新增 `redispatchRule()`：解开后拿真实地址再过一遍 `resolveRuleCandidates`，命中别的规则就换规则重拼意图（模板、目标包、清空剪贴板开关都跟着换）。挑选逻辑完全复用，**优先级分层、分组、同包去重、浏览器兜底口径一个字都没改** |

核过没问题的：既有 `${r1}` / `${raw:r1}` / `${url:r1}` / `${urlenc:r1}` / `${code}` 行为与编码规则不变（变换链只在有后缀时接管，无后缀走原分支）；
`templateIssues()` 同步认后缀与链接部件，编辑器不会把 `p1_1_b64_dec` 误判成拼错；短链解析的线程与超时口径不变（仍在 `AppIoScope`，每跳 2s）；
`<script src>` 刻意不收，避免把 CDN 地址当跳转目标；规则编辑器「占位符说明」补了变换链与链接部件两条，点一下可复制。

单测 877 → **899**（`TemplateTransformTest` 9 条 + `LandingPageExtractorTest` 9 条 + `RuleRedispatchTest` 4 条）

## v1.355 — UI 不统一：「这一行正忙着」有两种画法

云规则页的下载行早就是「尾部一枚 20dp 小转圈、整行不可点」；邮箱验证码页的「立即检查一次」却
只把副标题改成「正在检查…」，箭头照旧亮着、行也还能点，点下去没反应，看着像按钮坏了。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 「一次性动作进行中」在云规则页是转圈 + `onClick = null`，在验证码页是换文案 + 箭头 + 仍可点（点击被外层 `if (!checking)` 吞掉） | 同一个状态两副样子，用户学的规矩不能复用；点了没反应是最容易被判成「功能坏了」的反馈形态，而这页正好是这段一直在修的验证码功能 | 新增 `SettingsRowProgress()` 作为唯一画法（20dp / 2dp 线宽，参数与云规则页原值一致），并写明约定：用它的行必须把 `onClick` 传 null。验证码页那行改成 `onClick = if (checking) null else onCheckNow` + `trailing = { if (checking) SettingsRowProgress() else SettingsArrow() }`；云规则页两处下载行改用它 |

核过没问题的：转圈尺寸与线宽沿用云规则页原值，真机上观感不变；未跑时仍是带箭头的普通可点行，箭头样式与其它设置行一致；
验证码页外层 `if (!checking)` 保留，两道闸不冲突；「正在检查…」副标题保留，转圈与文字不互相顶替（文字说明在做什么）。

单测 875 → **877**（新增 `SettingsRowProgressSourceTest` 2 条：转圈只从一处出且页面内不再自拼；立即检查跑起来时转圈且不可点）

## v1.354 — 前后逻辑冲突：同一笔「待查」两个兑现点，关开关也没人清

v1.353 引入的 `mail_urgent_pending` 只在 `requestPoll` 里清。但真跑一轮的入口有三个：`requestPoll`（亮屏/通知）、
闹钟的 `pollNow`、界面上的「立即检查」。后两个绕开 `requestPoll`，兑完标记还在。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 待查标记在 `requestPoll` 里清，但闹钟与「立即检查」直接调 `pollNow`，这条路上跑完标记仍为 true；下一次普通亮屏补查会被它升级成强查，白打一轮 55 秒连查 | 同一个状态两个兑现点，等于同一笔账可能被记两次。用户点过「立即检查」已经拿到码，出门锁屏再解锁，模块又连查五轮——纯耗电，还会重复写记录 | 兑现点收进 `pollNow`：过了开关、账号两道闸、确定真开跑就清；`requestPoll` 里那份删掉。被闸挡回（`SkippedBusy`/关着/没账号）不算兑现，标记留着 |
| `setMailCodeEnabled(false)` 只撤闹钟，不动待查标记；重新打开后第一下亮屏凭一笔过期待查走强查 | 标记记的是「刚才那封邮件还没查」，功能都关了这笔账就该作废。留着它，用户重新开启后会莫名多一轮连查，看着像「怎么又自己跑起来了」 | 关开关时一并清掉待查，与撤闹钟同一个动作 |

核过没问题的：亮屏强查仍然在冷却判定之前把待查并进 `strong`；30 秒防抖与连查判停条件未变；息屏分支仍只写布尔不跑网络；
换授权码/换地址不清标记是有意的（那两条路会 `resetBackoff` 排新一轮，`pollNow` 开跑即兑现）。

单测 874 → **875**（`MailUrgentDeferralTest` 里「待查只用一次」改钉新兑现点并加一条 `assertFalse`，新增「关掉总开关时待查作废」）

## v1.353 — 功能欠缺：息屏时收到的验证码邮件，那一下信号被直接丢掉

`requestPoll` 第一道闸就是「息屏不查」——省电是对的，但它是 `return`，不是「记下来等下补」。
真实用法里最常见的一幕正好撞在这上面：在电脑上点「发送验证码」，手机在桌上息屏躺着，QQ 邮箱弹通知的那一刻
屏幕是黑的，于是整条链路一声不响；等用户拿起手机，亮屏接收器走的是「顺手查一下」，
还要先过 2–15 分钟的空查冷却——码早过期了。这就是「延迟高到没法用」里最后一块。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `requestPoll(urgent = true)` 遇到 `!isInteractive` 直接 `return`，新邮件通知这条最强信号在息屏时凭空消失；随后的亮屏补查仍按普通冷却排队 | 息屏恰恰是「码刚发到、人还没拿起手机」的那几秒；把它当噪声扔掉，等于让最需要秒回的场景排在最后。而息屏本身不该跑轮询（要连 TLS），两件事必须分开处理 | 息屏时若来的是强信号，只写一个待查标记 `mail_urgent_pending` 就返回，不跑网络；`requestPoll` 在亮屏分支把待查并进强信号（`strong = urgent || pending`），走 30 秒防抖 + 55 秒连查，并真正开跑前把标记清掉（冷却挡回时不清，留着下次亮屏再试） |

核过没问题的：息屏仍然一次网络请求都不发（新增分支只写一个布尔）；闹钟轮询、界面「立即检查」两条路没有跟着变成强查；
标记只在冷却判定通过后清除，被挡回不会白丢；连查的判停条件（息屏 / 关开关 / 清账号 / 已抓到）没有变化。

单测 870 → **874**（新增 `MailUrgentDeferralTest` 4 条：息屏落待查、亮屏并进强查、标记只兑一次且清在冷却之后、键有持久化）

## v1.352 — 邮件验证码：强信号之后只查一次就走，仍会空手

用户 10:45 反馈「刚收到验证码，延迟太高，等收到码已经过期了」。设置页显示通知使用权已授权、QQ 邮箱通知开着、
最近检查时间正常——说明信号是进来了，但那一轮没抓到。v1.350 把「通知催查」从 2–15 分钟冷却里放出来之后，
只剩一个空窗：QQ 邮箱 App 弹通知的时刻是它自己拿到信的瞬间，邮件真正落进 IMAP 常常还差一两秒（大附件、慢网更明显）。
那一次强查冲过去正好扑空，紧接着就是 55 秒防抖 + 一小时退避，用户等到的「下一次」早就不是这条码了。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 强信号（新邮件通知、通知里没认出的码）只触发一次 `pollNow`，空手就结束 | 邮件到达与通知弹出有一两秒到十几秒的抖动；只查一次等于把「抖动」直接变成「这一轮没有码」，而下一轮是一小时后——用户要的是秒级，实际变成分钟级空转 | `requestPoll(urgent = true)` 起一次连查：第一轮查完若没抓到，按 4s / 6s / 10s / 15s / 20s 再补 5 轮（总约 55 秒）；抓到邮件、关总开关、清账号、息屏任一条件成立立刻收手 |

核过没问题：连查只在 `urgent` 路径上跑，亮屏补查和闹钟轮询仍是一次一查，不会把电池盯穿；
连查复用同一个单线程执行器，与闹钟、界面「立即检查」互斥，不会并发打同一个 IMAP 会话；
判停用已有的空查连击（抓到邮件会清零），不需要另设状态；`SmsCodeDispatcher` 的去重没变，连查里重复看到同一封邮件不会重复弹码。

单测 866 → **870**（新增 `MailCodePollerBurstTest` 4 条：第一跳 ≤ 5 秒、总时长 ≤ 90 秒且间隔递增、
只有 urgent 走连查、抓到邮件/关开关/清账号/息屏都会触发判停）

## v1.351 — 布局逻辑复杂：页面内边距的手写四元组收成两个函数

11 个页面各写一遍 `PaddingValues(start = PagePadding, top = …, end = PagePadding, bottom = …)`，
3 处页头各写一遍 `Modifier.padding(start = PagePadding, …)`。左右两边永远是同一个值，
却每次都靠人记得写全——这正是「新加一个页面时容易只写一边」的地方。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 左右内边距 `PagePadding` 在 14 处逐个手写，其中页头那 3 处还各自叠 `SpacingXs`、`SpacingXxs` | 同一个「页面左右固定留白」的规则抄了 14 遍，改一次要动 14 个文件；漏写一边不会报错，只会让那一页的内容顶到屏幕边缘 | `AppDimens` 新增 `pageContentPadding(top, bottom)`（左右固定 `PagePadding`）与 `Modifier.pageHeaderPadding(top)`（左右 `PagePadding` + 底 `SpacingXs`），11 处内容区 + 3 处页头全部改用它；新增 `PagePaddingSourceTest` 3 条钉住「除 `AppDimens` 外不许再出现手写四元组」「至少 10 个文件在用 helper」「helper 本体左右必须来自 `PagePadding`」 |
| 收口时留下了 12 处已经用不到的 import（各页的 `PaddingValues`、`CloudRulesList` 的 `PagePadding`、`RulesPageTopBars` 的 `SpacingXs`） | 编译不报错，但会让「这个文件到底还用不用 PaddingValues」这种问题每次都得重新看一遍 | 一并删掉；`UnusedImportTest` 原本就会抓这类残留，这次是它先红才发现的 |

核过没问题：`RulesPageTopBars` 里那条胶囊行的内边距带条件（排序/批量态用 8.dp、平时用 `topContentPadding`，底部是 `SpacingXxs`），
规则与页面内容区不同，**没有**塞进 helper，保持原样；`Modifier.pageHeaderPadding` 只承担「左右 + 底 SpacingXs」这一种形态。

单测 863 → **866**（新增 `PagePaddingSourceTest` 3 条）

## v1.350 — 邮件验证码：邮件到了却一声不响（通知催查被冷却挡掉 + 退避超过新鲜窗口）

真机反馈：10:31 收到 QQ 邮箱的 Microsoft 登录码邮件，模块什么都没做。日志（`hypercopy-log-20261221-1031.txt`）
对上之后是两处叠在一起：

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| ① `MailCodeNotificationListener` 收到白名单邮箱 App 的通知、但正文里没有数字时，先过 `MailIntent` 意图词表，词不中就直接 `return`，连轮询都不催；就算催了，`requestPoll` 也还要过「亮屏补查」那套 2–15 分钟冷却（空查连击越长越久），而挡掉时**一行日志都不留** | 通知里没有数字只说明「码不在通知里」（QQ 邮箱的通知通常只写发件人和标题），不代表这封不是发码邮件。这一天 10:27:47 刚查完是空的、10:31 邮件才到，通知催查被 4 分钟前的冷却挡回去，日志里又没有任何痕迹——用户看到的就是「邮件收到了，模块没反应」，事后也没法从日志分辨原因 | 正文没有数字时不再按意图词提前返回：白名单邮箱 App 弹了新邮件本身就是最强信号，直接 `requestPoll(urgent = true)`；意图词只留着决定要不要跑 OCR。urgent 走单独的 `URGENT_DEBOUNCE_MILLIS = 30s` 防抖（挡同一条通知连弹几次），不吃 2–15 分钟冷却；被冷却挡掉时补一条 `mail poll skipped, Ns of cooldown left` 日志 |
| ② 过期判据是固定的 `MAIL_FRESH_MINUTES = 30`，而轮询退避上限是 1 小时：邮件正好落在上一轮之后、下一轮才被看到时，年龄必然超过 30 分钟，被当成旧邮件丢掉（日志里 `fetched 1, dispatched=0, stale=1` 就是这个） | 用户等的就是这个码，它却因为「我们查得太慢」被判过期。退避是省电的合理设计，但省电不能以「静默丢码」为代价 | 新增 `MailRecency.windowMinutes(base, interval)`：窗口 = 30 分钟 + 本轮实际间隔，最多翻一倍（1 小时）。`pollNow` 把本轮间隔传进 `handleMessages`，日志里也带上 `window=Nm`，以后一眼能看出这一轮用的是多大窗口 |

核过没问题的：`isFresh` 对「没有 Date 头」「未来邮件」仍然放行；`recordStaleMail` 仍然会为真正过期的邮件留一条记录，没有被这次改动吞掉；
`warmStart`（第一次跑只记账不派发）逻辑未动；亮屏 / 解锁那条补查仍然走原来的退避冷却，没有跟着变成强查。

单测 856 → **863**（`MailRecencyTest` 加 3 条窗口用例，含「10:27 查空、10:31 到的邮件 56 分钟后仍算新鲜」这一例；
`MailPollPolicyTest` 加 1 条强查防抖必须明显短于亮屏冷却；新增 `MailNotificationPollWiringTest` 3 条接线检查；
`MailPollStructureTest` 的调用文本跟着加了一个参数）

下一轮查「布局逻辑复杂」：`HomeCards` 的水印与状态卡约束、`AppDock` 玻璃层与 `DockInset` 的分段、`SecondaryPageScaffold` 的 padding 计算。

## v1.349 — 反应慢：单条短信包的关键词账在主线程上读整份 JSON 再重写

这轮按顺序先查「要求多余权限」，本身没查出新问题（见下），于是接着查「反应慢」，
在云规则下载这条路上找到一处漏网的主线程落盘。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CloudRulesDownloadFlow.downloadSmsPack`（单条短信包：点一个包右边的「下载」）把 `settingsRepository.mergeSmsKeywords` 和 `packStore.save` 直接写在 `onSuccess` 里，跑在 `rememberCoroutineScope` 的主线程上；同文件里普通规则那条路明确写了「合并要读整库 rules.json 再整份写回，不能在主线程做」并包了 `withContext(Dispatchers.IO)`，批量路也是靠外层 IO 包住 `installOne`，撤包 `handleRemovePack` 也包了 | `SmsPackStore.save` 要先 `read()` 解析整份 JSON、再经 `AtomicWrite` 重写文件，`mergeSmsKeywords` 还要读一遍本地词表——两次真磁盘 IO 落在一次点击回调里。包里词多、文件大或存储慢时就是肉眼可见的一次卡顿，StrictMode 也会直接报警。同一条链路上三种写法只有这一处漏了，属实现不一致带来的遗漏而非有意选择 | 把这两步收进 `withContext(Dispatchers.IO)` 再出 toast；新增 `CloudPackWriteOffMainThreadTest` 两条（按花括号切出函数体：`downloadSmsPack` 里的 `mergeSmsKeywords` 与 `packStore.save` 必须在 IO 块之后、`downloadBatch` 的 `installOne` 必须被 IO 包住），防止以后又漂回主线程 |

核过没问题的（「要求多余权限」这一类的结论，省得下轮重查）：
`AndroidManifest.xml` 11 条权限逐条对上调用点——`INTERNET`（云规则、IMAP）、`QUERY_ALL_PACKAGES`（任意包的图标与应用名）、
`POST_NOTIFICATIONS`（`AppNotificationChannels.canDeliver`、跳转提醒、Shizuku 前台服务通知）、`FOREGROUND_SERVICE` +
`FOREGROUND_SERVICE_SPECIAL_USE`（`ClipboardMonitorForegroundService.startForeground` 用的就是 `TYPE_SPECIAL_USE`）、
`RECEIVE_SMS`（`SmsCodeReceiver`）、`RECEIVE_BOOT_COMPLETED`（`BootReceiver`），四条自定义 `signature` 权限
（`CLEAR_CLIPBOARD` / `SYNC_TRIGGERS` / `WRITE_CLIPBOARD` / `INJECT_TEXT`）分别用作广播的收发权限，无只声明不校验的；
合并清单里除这 11 条只有 androidx 的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` 与 Shizuku 的 `API_V23`，都是库自带、
调用点存在的普通权限，`ACCESS_NETWORK_STATE` 仍被 `tools:node="remove"` 拦住没有混进来。
另核：切到 Shizuku 模式前先要 `POST_NOTIFICATIONS` 是必要的（该模式靠前台服务维持监听，通知关掉等于没有状态位），
`ClipboardMonitorController.startForCurrentMode` 会读已落盘的模式，与直接传 mode 等价。

单测 854 → **856**（新增 `CloudPackWriteOffMainThreadTest` 两条源码接线检查）

下一轮查「布局逻辑复杂」：`HomeCards` 的水印与状态卡约束、`AppDock` 玻璃层与 `DockInset` 的分段、`SecondaryPageScaffold` 的 padding 计算，看还有没有靠父约束夹出来的尺寸。

## v1.348 — 代码质量低：云端规则解析不再把空壳当成功

这轮查「代码质量低」。长函数普遍是 `@Composable`，拆开只会把状态拆散，先不动；目光落到
`CloudRulesRepository` 的 `parseRuleContent`：它既自己抄了一遍 `rulesFromJson` 的形状判断，
又把「解析不出东西」和「解析成功」混成同一个返回值。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `parseRuleContent` 对空正文、`[]`、`{}`、`{"error":"..."}`、以及根本不是 JSON 的正文（加速源被运营商或代理插一页 HTML 公告就是这么来的）一律返回一条 `matchRegex` 为空的 `RuleConfig`；`downloadRule` 照常返回、`mergeRule` 照常落库、`versionStore.save` 照常记下 hash | 一条空壳规则进库后不进触发索引、永远匹配不到任何文本，但用户看到的是「已添加」，版本账上还记着这是最新——之后点「下载全部」也不会重下，库里永久多一条不生效的规则、体检里多一条问题。数据坏了，却没有任何地方报过错 | 新增顶层 `internal fun parseCloudRuleContent(text)`：形状判断改用现成的 `rulesFromJson`（删掉抄来的三个分支），解析异常包成 `ParseFailed`，最后校验「匹配正则或触发器至少有一个非空」，空壳直接报 `ParseFailed`。上层 `runCatching` 原本就把 `ParseFailed` 翻成「云端内容解析失败，稍后再试」，既不落库也不记 hash |

核过没问题的：`parseRuleContent` 的 `[` / `{` / `rules` 三分支与 `rulesFromJson` 语义一致，删掉不会丢形状（云端规则文件就是 JSON，短信包走的是另一条 `downloadSmsKeywords`）；
`mergeRule` 的 `indexOfSameRule` 不会因这次改动变化；`CloudRuleError.ParseFailed` 到文案的映射已有测试（`CloudRuleErrorTextTest`）覆盖。

单测 848 → **854**（新增 `CloudRuleParsingTest` 六条：解析结果 null、匹配正则与触发器都空、触发器只有空白，三种都必须报 `ParseFailed`；
有匹配正则、只有触发器的两种放行；再加一条源码接线检查——两条下载路径都必须走 `parseCloudRuleContent`，且 `parseRuleContent` 不许再出现。
JSON 那一层没写成用例：单测里的 `org.json` 是空实现、构造器直接抛，走真 JSON 反而测不到这段判断，这条缘由也写进了代码注释）

## v1.347 — 无用代码：数捕获组的实现留了两份，收成一份

这轮查「无用代码」。先把常规几种死代码挨个扫过一遍，结论是干净的（见下），
唯一真正多余的东西是一段重复实现——写完之后靠新加的守卫才发现它其实有三份。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `runCatching { Regex(pattern).toPattern().matcher("").groupCount() }` 在仓库里有两份：`data/rules/TemplatePlaceholders.kt` 里的私有实现（返回 `Int?`，正则写不通就跳过模板体检，宁可漏报不误报），`ui/pages/rules/RuleEditorHelpers.kt` 里的 `internal` 版本（返回 `Int`，写不通当 0，因为编辑器那边「正则编译不过」已由 `isValidRegex` 先报过）、`data/rules/RuleDiagnostics.kt` 静态体检里内联的一份（`mapNotNull` 里直接写） | 同一个算法两处维护，差异只在编译失败时的返回值。以后想改算法（比如改用 `Pattern.compile` 带选项、或把 `matcher("")` 换成更省内存的写法），改一处忘另一处，两个页面就会对同一条正则给出不同的组数——模板体检说「`${r2}` 序号超范围」，编辑器却说正常，用户完全看不懂 | 新增 `data/rules/RegexGroupCount.kt`，只留 `internal fun captureGroupCountOrNull(pattern): Int?`；模板体检与静态体检（`RuleDiagnostics`）直接用它（保持 null 跳过）；编辑器侧 `captureGroupCount` 退成一行 `?: 0` 的转调，两处语义差异交给调用方表达 |

核过没问题的（这几项扫完确实没有多余代码，记下来免得下轮重复扫）：
顶层声明零引用——只有 `HookEntry`、`SmsCodeReceiver` 两个类不被代码引用，都是框架/manifest 入口；
私有函数在文件内都有调用；`strings.xml` 706 条里只有 `app_name`、`xposed_description` 不被 `R.string` 引用
（前者给 manifest 的 label、后者给 Xposed 模块描述，都是资源引用）；drawable/mipmap/xml 资源零未引用；
没有 `@Suppress("unused")`/`@Keep` 兜着的东西；顶层 `val`/`const` 常量全部被引用过。
`ui` 目录里 81 处「看似未使用的 import」全是 `getValue`/`setValue`——`by remember { mutableStateOf }`
靠它们提供委托运算符，删了会直接编译红，不是死代码。复制直达这轮没碰。

单测 846 → **848**（新增 `RegexGroupCountSourceTest` 两条：数捕获组的实现只允许出现在一个文件里——这条当场就抓出第三份、红过一次，改完才绿；
两处调用分别保留自己的「写不通怎么办」语义）。

下一轮查「代码质量低」：老一代文件里函数过长/参数过多的地方，以及 Java hook 那侧残留的重复判空与
`catch (Throwable ignored)` 吞异常点，挑一处确实影响可读性或掩盖失败的收口。

## v1.346 — UI 不统一：「复制」在全 App 都是 Copy 图标，只有规则编辑页画了个箭头

这轮查「UI 不统一」，接上一版预告。扫的是跨页面同类元素的图标口径。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 规则编辑页右上角「导出规则」的图标是 `MiuixIcons.Forward`（一个向右的箭头），而它做的事是 `AppClipboard.copyVerified` 把规则 JSON 塞进剪贴板；全 App 其它复制位置（首页码卡、设置项、邮件码卡、记录页）都画 `MiuixIcons.Copy` | 同一个动作两种长相，而且箭头是「转发 / 下一步」的通用语义，用户第一眼会以为点下去是分享或者翻页；更别扭的是这页紧挨着它的右边就是一个真·分享按钮（`UploadCloud` 提交到 GitHub），两个箭头并排，只能靠点一下才知道谁是谁 | 换成 `MiuixIcons.Copy`，跟全 App 的复制对齐；`Forward` 的 import 一起换掉，这页不再引用它 |

核过没问题的：`wrap` 的返回栏——13 个二级页里 11 个走 `SecondaryPageScaffold`，`RuleBrowserPage` 是地址栏自绘（返回键已是 `IconButton`，与别处一致），`RuleEditorPage` 走脚手架只挂 actions，没有第二套标题栏；「可点进」的行尾箭头统一是 `ChevronForward`（规则行、首页卡片），没有混用；次级文字颜色全 App 只有 `onSurfaceVariantSummary` 一个 token，无裸 `onSurfaceVariant`；空态/加载态只有 `EmptyPage`/`EmptyTextBlock`/`LoadingPage` 三个入口，没有页面自拼一段「加载中…」；字号没有裸 `xx.sp`（全走 `AppDimens`）。复制直达这轮没碰。

单测 844 → **846**（新增 `CopyIconConsistencyTest` 两条：编辑页复制按钮必须是 `Copy` 且页面不再出现 `Forward`；
全 ui 目录里不存在「用箭头图标做复制」的文件）。

下一轮查「无用代码」：前几轮清过 minSdk 33 恒真分支与死类，这轮往后扫——只被测试引用、实际没有调用方的导出函数，
`ui/components` 里没人用的 `@Composable`，以及 `data/` 层留下的一次性迁移代码。

## v1.345 — 前后逻辑冲突：记录页复制只留一条路，两条手势说同一句话

这轮查「前后逻辑冲突」，接上一版预告：记录页的「点击」和「长按」做同一件事，却是两套实现。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 点跳转行由 `JumpHistoryActivity` 里的 `copyToClipboard` 复制、toast 用「已复制链接」；长按同一行走页面内 `copyText`（`copyVerified`）、toast 用「已复制」。事件行更乱：码行点击走 `onEventClick`（第三个复制实现、第三种 toast「已复制验证码」），非码行原来压根没点击 | 同一个动作三处实现、三套文案，还都读同一个 `AppClipboard.copyVerified`：以后改复制失败的处理（比如失败时补一句去哪开权限）得记得改三处；文案也会各自演化，用户点同一行、换个手势就换一句话。这类重复不会报错，只会慢慢长歪 | 页面内收成两条 lambda：`copyLink(entry)`（点击/长按都用，没链接时 toast「没有链接」而不是塞应用名）和 `copyOrNothing`（事件行点击/长按都用，有码给码、没码给说明，两处都空就不挂点击）。`JumpHistoryPage` 去掉 `onEntryClick`/`onEventClick` 参数，`JumpHistoryActivity` 只保留「重试」回调，删掉自己的 `copyToClipboard` 与两个不再被引用的文案 |

核过没问题的：重试回调仍走 `AppIoScope` + 主线程 toast，没被顺手改；`copyText` 仍用 `copyVerified`，写失败仍报「复制失败」不假报成功；`clipboard_copy_failed` 还被页面用着，没跟着删。复制直达这轮没碰。

单测 840 → **844**（新增 `JumpHistoryCopyPathTest` 四条：页面不再对外接点击回调、事件行两条手势同一个 lambda、
Activity 不再自己复制、两条重复文案已随实现清掉），并同步修了上一轮 `JumpHistoryEventTapTest` 里钉旧写法的
一条断言（实现换名字后它先红，属预期）。

下一轮查「UI 不统一」：新周期里这一类上次是 v1.338（诊断页结论色）。往后看跨页面同类元素——二级页返回栏、
列表行右侧箭头/开关、空态与错误态的措辞与配色、深浅色下同一状态色的取用，挑一处「同一种东西两种长相」收口。

## v1.344 — 功能欠缺：活动记录里没码的那几行终于点得动了

这轮查「功能欠缺」，新周期第一类。按上一版预告过了一遍用户真会走的路径（复制直达命中后的提示、
候选页空态、超长文本截断、备份恢复后的开关状态），前两项都已有兜底：`confirm` 对过期/被顶掉的
跳转都会弹「已过期」，候选页空态也有 `EmptyPage` 标题和说明。落在活动记录页。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 活动记录里只有验证码行挂得住点击（点了复制码），其余事件行（命中 / 未匹配 / 跳过 / 超时 / 监听重建）的 `onClick` 是空的：整行和上面那条长得一模一样，点下去没有任何反应 | 一是同一种行两种行为，用户没有线索知道「上一行能点、这行不能」；二是这些行的说明本来就 `maxLines = 1` + 省略号，长一点的规则名 + 包名会被截掉，唯一能看到全文的办法是长按复制、再粘到别处看——为了看一句话要切一次 App | 抽出 `eventTapCopy(event)`：有码给码，没有码给说明，空白码也退回说明（`code` 是空串时会挡住 detail），两处都空返回 null。非码行按它挂 `onClick`，点击即复制；两处都空时仍不留点击位，免得点一下弹「已复制」而剪贴板没变化 |

核过没问题的：候选页过期态有 `EmptyPage` 文案且 `confirm` 会 toast「已过期」，不是死胡同；长按复制走
`AppClipboard.copyVerified`，写失败时不会假报「已复制」；`onlyMissed` 筛选空态已有「回到全部」按钮。
复制直达的接管点这轮没碰。

单测 835 → **840**（新增 `JumpHistoryEventTapTest` 五条：有码给码、无码给说明、空白码退回说明、
两处都空不给点击位、非码行的 `onClick` 确实接上了复制）。中途红过一次：这条源码断言扫到注释里
写着旧写法 `onClick = null` 字样，改注释措辞后通过。

下一轮查「前后逻辑冲突」：活动记录页现在「点击 = 复制链接」「长按 = 复制链接」两种手势做同一件事，
和事件行「点击 = 复制码」并存，看是收掉一路（比如点击改为打开详情）还是明确分工；另加一条待办：
`CopyDirectBridge` 规则路 `detail` 取规则名、内置表路取 App 名，同字段两义，等真机能看气泡再定。

## v1.343 — 布局逻辑复杂：水印三个数收成一个，高度写明是卡片行高

这轮查「布局逻辑复杂」，盯的是 v1.320 留下的那笔：`MainStatusCard` 右下角出界水印写着
`size(StatusWatermarkSize)` + `offset(StatusWatermarkOffsetX, StatusWatermarkOffsetY)`，
三个常量 136 / 34 / 38 各自独立，且 136 是被父约束夹成 112 才刚好铺满卡片高的。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 三个常量各自是裸数值，注释里只写了「推出量 ≈ 尺寸的四分之一」这种口径，改尺寸得人肉算另外两个 | 比例靠注释维系，就是下一个「改了 136 忘了改 34」的来源；而 v1.335 已经把 `DockInset` 从三段加法收成表达式，这里还留着三个自由变量，同类问题两套写法 | `StatusWatermarkSize` 留作唯一自由变量：`StatusWatermarkOffsetX = StatusWatermarkSize / 4`（136/4 = 34），`StatusWatermarkOffsetY = StatusWatermarkOffsetX + SpacingXs`（34 + 4 = 38）。改动只动一个数，比例自动保持 |
| 图标高度是「136 被父约束夹成 112」得来的，代码里读不出这是有意的 | 这是最难读的一类布局：数值本身不表达意图。下一个人把 136 调到 200，宽度上限变了、高度还是被夹在 112，图标就被压扁得更多；或者调整卡片高度时以为图标会跟着长 | 改成 `size(width = StatusWatermarkSize, height = StatCardHeight)`：高度直接声明「与卡片行高同高」，宽度仍留上限、由父约束在窄卡上收窄，不会溢出 |

量出不改视觉：`136/4 = 34`、`34 + SpacingXs(4) = 38`，与原值逐位相同；`size(width = 136, height = StatCardHeight)`
在 112dp 高的卡片里测得的仍是 136×112（宽度照旧由父约束收窄），渲染与 v1.342 一致。

核过没问题的：`offset` 仍只锚一次 `align(BottomEnd)`，中间那层 `fillMaxSize` 没被补回来；卡片行高仍由
`MainStatusCard` 自己带；`DockInset` 四段式这次没动。

单测 832 → **835**（`HomeStatusCardLayoutTest` 把「三个常量各自的字面量」换成三条新守卫：偏移必须由尺寸
推出来、推导结果仍是 34/38、高度必须是 `StatCardHeight` 且不再出现单参数 `size`）。中途红过一次：
注释里为了说明历史写了 `size(136.dp)` 字样，被「不再裸写」那条断言扫到，改注释措辞后通过。

下一轮查「功能欠缺」：新周期第一类。先过一遍最近用户实际会走的路径（复制直达命中后的提示、候选页
空态、超长文本截断、备份恢复后的开关状态），挑一处「该有提示却没有」或「该拦没拦」的补上，避免动
复制直达的接管点。

## v1.342 — 反应慢：候选页第一帧替 Shizuku 买单

这轮查「反应慢」。先按上一版预告核了三处，都合格、没动：

- `MailCodePollReceiver` 的 15 分钟闹钟没有重复排队：`pollNow` 开跑前先 `compareAndSet` 占住
  `running`，`schedule()` 在连网之前就排好下一轮并置 `armed = true`，`finally` 里据此不再排第二遍
  （每次 `setAndAllowWhileIdle` 都是一次闹钟 IPC，排两遍只是把时间往后推）；开关关着或账号没配齐时
  `schedule()` 直接 `cancel`，不留空转定时器。
- `ClipboardFocusRequester` 取前台包不再每次都跑 dumpsys：前台包缓存 1.5s + 800ms 防抖 + 单线程队列。
- `PackageIcon` 的图标加载走 `AppIconCache.load`（内部 `withContext(Dispatchers.IO)`），列表滚动时
  不会把 `getApplicationIcon` 压在主线程上。

问题在候选页。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `JumpChoiceActivity` 在 `remember(intentId) { PendingJumpCoordinator.peekChoices(...) }` 里一次算完整页，而 `peekChoices` 末尾会拼 `cloneChoices`——后者要 `readUsers()`（`pm list users`，Shizuku 是 fork app_process）加每个用户一条 `isPackageInstalledForUser`（`pm path --user N`），全是同步 fork | 这些 fork 直接跑在组合（主线程）里，等于把几百毫秒压在第一帧上，点开这一页先白一下。两个缓存都只有 30 秒 TTL：`jumpActions` 在通知线程预热过，可用户复制完过一会儿才点岛体，缓存已经过期，那几刀就真切在页面上——赌缓存的写法迟早露馅 | 把「内存那份」和「带 shell 的那份」拆开：新增 `PendingJumpCoordinator.peekBaseChoices(context, id)`，只读内存里的候选 + 应用名，一个 shell 都不跑；`peekChoices` 保留原语义 = `peekBaseChoices(...) + cloneChoices(...)`。`JumpChoiceActivity` 第一帧用 `peekBaseChoices` 直接画，`peekChoices` 放 `LaunchedEffect` + `withContext(Dispatchers.IO)` 算完再把分身行补进 `choices` 状态。没分身歧义时结果与原来一致；有分身时先看到候选、几百毫秒后多出分身行，不再白屏 |

核过、确认没问题的：`JumpChoicePage` 本身没有 IO，`PackageIcon` 走缓存 + IO；候选页 `onChoice` 走的是
原有确认路径，本次没碰。

单测 830 → **832**（新增 `JumpChoiceFirstFrameTest` 两条：第一帧只走 `peekBaseChoices` 且 `peekChoices` 必须在
`Dispatchers.IO` 上、`peekBaseChoices` 函数体不许出现任何 shell 调用且 `peekChoices` 必须由这两段拼成）。

下一轮查「布局逻辑复杂」：`MainStatusCard` 的 136dp 水印（`size` 被父约束夹到 112dp）与 `offset(34.dp, 38.dp)`
是已知遗留，配合 `DockInset` 四段式，看看能不能改成不依赖魔法数字的相对布局，且量出不改视觉的做法。

## v1.341 — 要求多余权限：权限看门狗只盯源码清单，库塞进来的看不见

这轮查「要求多余权限」。先把 7 条系统权限 + 4 条自签名权限逐条对调用点：`INTERNET`（IMAP 收信、
HeadlessWebView 解析短链）、`QUERY_ALL_PACKAGES`（图标/应用名/`resolveActivity`）、
`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`（Shizuku 剪贴板监听
服务）、`RECEIVE_SMS`（`SmsCodeReceiver`）、`RECEIVE_BOOT_COMPLETED`（`BootReceiver` 重排轮询），
四条自签名权限都在 `HookEntry` 注册接收器时当 broadcastPermission / App 侧发广播时当 receiverPermission
用，没有一条是闲着的；运行期申请也都挂在功能开关上（`HomePage` 的短信提醒要「短信验证码已开」才出现，
通知权限要切到 Shizuku 模式或开邮箱验证码才问）。**结论：没有多余权限可删。**

问题出在看门狗本身。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `ManifestPermissionAuditTest` 只读 `src/main/AndroidManifest.xml`，而装进 APK 的是**合并后**的清单——依赖库往里塞权限它一律看不见。`ACCESS_NETWORK_STATE` 就是 ML Kit 的 datatransport 这么塞进来的（当初靠人工发现，才补上 `tools:node="remove"`） | 这个类别最危险的形态不是「我主动多要了一条」（那会立刻被源码清单测试拦住），而是「我没要，但我引入的库要了」——审核看的是装出来的 APK 权限列表，源码清单干净不代表 APK 干净 | `ManifestPermissionAuditTest` 增两条：① 合并清单里的 `android.permission.*` 必须与源码清单完全一致，并单独钉死 `ACCESS_NETWORK_STATE` 不许出现；② 非系统权限必须都在登记表里，当前合法的是四条自签名 + Shizuku 库的 `API_V23` + AGP 给 `registerReceiver(NOT_EXPORTED)` 自动生成的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`。以上任一条不符就红，提示「是新依赖塞进来的，还是我们自己加的，确认后写进名单」 |

顺手核过、**评估后决定不动**的：`SmsCodeReceiver` 的 `android:exported="true"` 看着可以收窄成 false
（它只吃系统广播 `SMS_RECEIVED`）。但 `SMS_RECEIVED` 是由 `com.android.phone`（uid 1001）发出的，
`checkComponentPermission` 只对 root / system(1000) 放行，1001 不在其中——改成 `exported="false"` 会
让这条兜底通道直接收不到短信，等于拿功能换一个几乎不存在的攻击面。同理 `ClipboardTextReceiver`、
`ClipboardFloatingActivity` 的 `exported="true"` 都不能收（hook 跑在**别的 App 的进程、别的 UID** 里，
签名级权限对它不生效），前者已有 `BroadcastGate`（同来源 1 秒一条 + 8KB 上限）、后者已有一次性 token 兜底，
维持现状并在清单注释里写明理由。

单测 828 → **830**（`ManifestPermissionAuditTest` 增两条合并清单断言）。

下一轮查「反应慢」：`PendingJumpCoordinator` / `HeadlessWebViewResolver` / `AppIconCache` 之外，重点看这轮没碰过的 `JumpChoicePage` 首帧与 `MailCodePollReceiver` 的 15 分钟闹钟是否有重复排队；`ClipboardFocusRequester` 的 dumpsys 取前台包有没有可再省的 IPC。

## v1.340 — 代码质量低：cue 改写写不进也用「已改写」报成功

这轮查「代码质量低」，先按上一版预告把 `hook/` 下 `catch (Throwable)` 的落点过了一遍：
`CopyDirectHook`（图标 URI、快照、模式、调用痕、状态读写）、`CopyDirectBubble`（挂载、换图）都已
按「留一条能看到真实原因的 WARN」处理成 `HookLog.w` + 说明，`HookLog.init` 读不到 prefs 也补过 WARN；
`CopyDirectDexScan` 三处失败统一 `Log.d` 一句话。这些都合格。

问题集中在 `CopyDirectCue.write`。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `write(cue, key, value)` 是 `void`：循环里没找到 `f5c.d(t62,Object)` 就直接返回，反射异常被空 `catch` 吞掉；`rewrite` 随后无条件落探针并打 `copy direct cue: X -> Y，标题=…` | 探针和日志都报「改写成功」，可四项里可能一项都没写进去——气泡还是系统选的那个 App。这与本项目反复踩过的形态一模一样（日志绿、现场红），而且会把排查引向 hook、作用域、字段名，唯独不会怀疑「写没成功」 | `write` 改为 `return boolean`（命中并 invoke 成功才 true，找不到方法/抛异常都 false）。`rewrite` 里目标包是根：写不进就 `Note` + `HookLog.w` 并 `return original`，不给系统原来那个 App 改名；App 名 / 标题 / 图标名写不进各自留一句 WARN 说明气泡上会看到什么，其余照旧 |

核过、确认没问题的：`CopyDirectHook` 的 `iconUri`、`snapshot`、`rewriteRequested`、`noteCalled`、
`writeState(UnlessOk)` 五处 catch 都有 WARN 与「这对接管意味着什么」的注释；`CopyDirectBubble`
挂载失败 WARN、换图失败 DEBUG（包不存在是正常情况，不该刷 WARN），口径合理；`HookLog.i` 走 BASIC 档，
复制直达的诊断行默认就能出来。

单测 826 → **828**（新增 `CopyDirectCueWriteTest` 两条：write 必须回报成败、四项写入都必须检查返回值且目标包失败要整条放行）。

下一轮查「要求多余权限」：`AndroidManifest.xml` 的 11 条权限与运行期申请再对一遍（`POST_NOTIFICATIONS`、`RECEIVE_SMS`、`FOREGROUND_SERVICE_SPECIAL_USE`、`QUERY_ALL_PACKAGES`），确认本轮没因删分支影响权限路径；顺便看 `SmsCodeBridgeReceiver` 这类 exported 组件有没有可以收窄的。

## v1.339 — 无用代码：minSdk 33 下恒真的版本分支（6 处）

这轮查「无用代码」。按上一版预告把 `SDK_INT` 判断全扫了一遍：`minSdk = 33`，凡拿
`TIRAMISU`(33) 及更低版本做门槛的分支都是恒真，只剩 `ClipboardMonitorForegroundService`
的 `UPSIDE_DOWN_CAKE`(34) 是真分叉，保留。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `SystemLinkHandler.queryPackages`、`AppActivityPickerDialog.loadPickableActivities`、`PackagePickerDialog.loadPickableApps`、`AppListPage.loadInstalledApps` 各有 `if (SDK_INT >= TIRAMISU) 新重载 else @Suppress("DEPRECATION") 旧重载`；`MailCodeNotificationListener.registerScreenReceiver` 有 `RECEIVER_NOT_EXPORTED` 与不带标志两分支；`HookEntry` 清剪贴板有 `clearPrimaryClip()` 与 `setPrimaryClip(newPlainText(""))` 两分支（判 `>= P`） | 这些 else 分支一条都执行不到，`@Suppress("DEPRECATION")` 压着的是早就不存在的兼容问题。读代码时它们会让人以为还要照顾 Android 12 及以下，每改一次这几处都得顺着想一遍不存在的场景——`PermissionRequests.kt` 里那句注释抱怨的就是同一件事 | 六处全部只留恒真的那一支，删掉旧重载与 `@Suppress`，同时删掉四处已经不用的 `import android.os.Build`（Kotlin 四处 + `HookEntry.java` 一处；`SystemLinkHandler` 原本就是全限定名，无导入可删）。行为零变化：留下的是原来真正在跑的那一支 |

修的过程中红了一次，如实记一下：`ClipboardLabelInvariantTest` 的「清空剪贴板是唯一不带前缀的写入」这条
断言的是 `HookEntry.java` 里必须有 `newPlainText(Config.CLIP_LABEL_CLEAR, "")`——而那句恰好就在被删的
`else` 分支里，也就是说这条断言一直在给一段死代码上锁。改成按文件分别断言：App 侧仍是「空 label + 空文本」
（`AppClipboard`），hook 侧改成 `clearPrimaryClip()`（`clearPrimaryClip` 不产生更多 ClipData，没有 label
可漏，回流风险不变），并把这个理由写进测试注释。

核过、确认没问题的：

- `ClipboardMonitorForegroundService` 的 `UPSIDE_DOWN_CAKE` 判断保留——33 的设备上确实为假；
- 删分支后 `queryIntentActivities` 四处仍带 `ResolveInfoFlags`，`MATCH_DEFAULT_ONLY` 的语义没丢；
- `HookEntry` 里 `ClipData` 仍被十几处使用，只删了 `android.os.Build` 导入，没有连带删错；
- 全仓未发现残留的 `TODO`/注释掉的旧实现块。

单测 822 → **826**（新增 `DeadVersionBranchTest` 四条：恒真分支清零、只留带 flags 的查询重载、清剪贴板无 API 28 兜底、注册广播必须带导出标志；`ClipboardLabelInvariantTest` 一条按新写法调整，条数不变）。

补一句提交范围：`AppActivityPickerDialog.kt` 与 `PackagePickerDialog.kt` 原来是 CRLF 换行，
这次一改就被 `.gitattributes` 的 `* text=auto` 归一成 LF，diff 里会看到整文件变化，功能改动只有那三行。

下一轮查「代码质量低」：`hook/` 下几个 Java hook 类的异常吞掉与日志级别是否一致（`catch (Throwable)` 后只 `Log.d` 的地方），以及 `CopyDirect*` 五个文件之间的职责边界有没有重叠。

## v1.338 — UI 不统一：诊断页四张卡的「结论行」有的标红有的灰

这轮查「UI 不统一」。先按上一版预告核了诊断页三张卡的状态行措辞：「还没发出过验证码通知，
暂时判断不了」「106 条规则，没有重复」「没接管：…」口径一致，都是「一句结论 + 细节」，
没有同义不同词；占位符个数与中英文条目也都对得上（`values` / `values-en` 各一条，无缺漏）。

问题在配色。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 同一页里，剪贴板链路卡把规则链路的失败标成 `StatusColors.Danger`，而超级岛「会被系统拦」、规则库「其中 45 条重复」「另有 45 条静态问题」、复制直达「没接管」四条结论行一律 `onSurfaceVariantSummary`，和「正常，没有被拦」「没有重复」长得一模一样 | 诊断页的用法是「扫一眼看出有没有毛病」。同一页两套表达，用户必须逐字读完才知道哪行是故障，等于把配色这个信号白白丢掉；「没接管」这种最要命的状态和「正常」视觉同级，更不合理 | 新增 `DiagnosticLevel { Neutral, Warn, Bad }` 与 `diagnosticColor(level)` 收成唯一出口（`Warn` 用 `StatusColors.WarningText`，12sp 正文用的深一档；`Bad` 用 `StatusColors.Danger`，与链路卡保持一致）。四处结论行改走它：会被拦→Warn、有重复→Warn、静态体检汇总→Warn、没接管→Bad；「判断不了」「读不到状态」仍 Neutral，不吓人 |

核过、确认没问题的：

- 四张卡的版式（标题 headline1 + 结论 body2 + 细节 body2）本来就一致，不用动；
- `diagnostics_rules_ok/duplicated`、`diagnostics_audit_summary/more` 的中英文占位符个数一致；
- 「读不到状态」与「没接管」的语义分叉是 v1.330 做的，这轮沿用、没有回退；
- 「超级岛探测 / 规则库 / 小米复制直达」三个标题的命名风格不齐（一个带「探测」），但那是标题不是状态，属文案范畴、改动会动到卡片标题，先不动。

单测 820 → **822**（新增 `DiagnosticsVerdictColorTest` 两条：配色只能走 `diagnosticColor` 且级别分轻重，不能一律 Danger）。

下一轮查「无用代码」：`minSdk 33` 下恒真的 `SDK_INT >= TIRAMISU` 分支（`SystemLinkHandler.kt:125`、`MailCodeNotificationListener.kt:184`、`AppActivityPickerDialog.kt:58`、`PackagePickerDialog.kt:50`、`AppListPage.kt:138`、`HookEntry.java` 的 `>= P`）逐处确认能否直接落地；再顺手扫一遍全仓 `TODO`/注释掉的旧实现。

## v1.337 — 前后逻辑冲突：接管成功那行日志报的是「另一个」图标的有没有

这轮查「前后逻辑冲突」。先核了`pm4.b`与`z79.f`两条路对同一段文本的判定：两边都调
`CopyDirectBridge.decide`，快照、类加载器、trace 前缀都由调用方传同一份，判定本身不会分叉；
`CopyDirectBubble.remember` 存的标题就是 `z79` 写进 `copy_text_cue_title` 的那个值，`BY_TEXT`
同时存的 `label` 只用于「标题里带 App 名」那一档兜底，不会串包。这两处没问题。

问题在 `CopyDirectHook.rewrite` 成功后那一行诊断日志。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 日志写 `图标=` 时判的是 `decision.getIconUri() == null`，而真正交给 `pm4.f(Title, Desc, iconUri, Intent)` 的是局部变量 `iconUri`——它先问系统的 `pm4.g(Context, int)`，拿不到才退回 `decision.getIconUri()`（自拼 FileProvider） | 自拼那份在多数机器上写不成功，于是「g() 成功、气泡图标正常」这个最常见的好情况，日志一律打成「图标=无」。真机排查时这行是唯一线索，它说无、人就会去查 FileProvider/权限，方向整个错。日志和实际行为不一致，属于前后逻辑冲突 | 改成按 `iconUri` 与 `decision.getIconUri()` 是否同一个值来判断来源，日志里直接写「系统资源图」还是「自拼 URI」。实际交付的 URI 一个字符没变，只是把话说对 |

核过、确认没问题的：

- 两条路的判定口径一致（同一个 `decide`、同一份快照、同一套内置表）；
- `BY_TEXT` 的键：`remember` 拿的是 `decision.getTitle()`（`在X中打开`）与 `label`，气泡标题取的正是前者，`packageFor` 先精确后包含，能对上；
- `intentUriKey`（`q82.COPY_TEXT_INTENT_URI_KEY`）只被读、没被写，是取不到 `recognitionText` 时的兜底来源，不构成冲突；
- 规则路 `detail` 取的是规则名、内置表路取的是 App 名，同一字段两种含义——确实不齐，但改它等于改气泡第二行文案，属视觉变更，等真机能看气泡再定，先记着。

单测 818 → **820**（新增 `CopyDirectIconLogTest` 两条：日志必须按真正交出去的 `iconUri` 判来源、且 `iconUri()` 必须先问系统资源再退回自拼）。

下一轮查「UI 不统一」：诊断页三张卡（剪贴板链路 / 小米复制直达 / 规则库）的状态行措辞与「已接管/未接管」口径是否一致；再核全仓 Toast 与 Snackbar 的用法有没有同义不同词。

## v1.336 — 功能欠缺：气泡换图标那一步取反了字段，从来没生效过

这轮查「功能欠缺」。先核了上一版预告里的副标题问题：`z79.f` 写 cue 时
`COPY_TEXT_CUE_DESCRIPTION_KEY` 取的是 `p92.a()`，而 `p92` 的三个字段是
`title`/`description`/`displayAppName`，构造时传进去的第二个实参就是 `recognitionText`
——也就是说系统给的副标题本来就是用户复制的那条链接原文。我们不去写它是对的，
写 `decision.getDetail()` 等于把链接换成一句说明，属于倒退，这一路不改。

转去核 `:aibubble` 进程那个 bubble hook，发现问题在取字段上。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectBubble.fixIcon` 里 `TextView` 取 `"b"`、`ImageView` 取 `"c"`，而 aicr 4.14.0 的 `BubbleView` 声明正好相反：`b` 是 `ImageView`(startIcon)、`c` 是 `TextView`(title)、`d` 是 `TextView`(description)、`e` 是 `ImageView`(endIcon) | `field()` 最后一步是 `type.isInstance(value) ? cast : null`，类型对不上就返回 null。于是两个变量同时为 null，方法第一行 `if (textView == null || imageView == null) return;` 直接返回——**换图标这条从上线起一次都没执行过**，真机上表现为「气泡永远用系统那张网页图」，而且编译、单测、日志全都不报 | 按 dexdump 的声明把口径改回来：文案读 `c`、图标读 `b`，并在方法里写清四个字段各是什么，省得下次又凭字母猜 |

核过、确认没问题的：

- 副标题（`copy_text_cue_description`）保持系统原值是对的，理由见上；
- `a(CueData)` 方法名与签名（`getDeclaredMethod("a", CueData.class)`）与 4.14.0 一致，方法在 `BubbleView` 自己身上，不用往父类找；
- 合并气泡（多条 cue）时 `c` 会被写成「N 条」计数文案，`packageFor` 匹配不上就返回 null，保留系统图标——这是想要的行为，不用额外挡；
- `e`（endIcon）是右侧箭头，和图标无关，不碰。

单测 816 → **818**（新增 `CopyDirectBubbleFieldTest` 两条：文案读 `c`、图标读 `b`；且不允许再出现对调的取法）。

下一轮查「前后逻辑冲突」：`CopyDirectHook` 与 `CopyDirectCue` 两条路都会调 `CopyDirectBridge.decide`，看两条路对同一份文本的判定是否一致；另核 `CopyDirectBubble.remember` 写的标题与 `z79` 实际写进 `copy_text_cue_title` 的值是否总相同（现在 `remember` 用的是 `decision.getTitle()`，而 cue 里写的是同一个值，但 `nameKey` 那条路写的是 `label`，`BY_TEXT` 同时存了两者，要确认不会串包）。

## v1.335 — 布局逻辑复杂：底部留白 96dp 的四个加数散在两个文件里

这轮查「布局逻辑复杂」。首页状态卡那个 136dp 水印先放过了——它被 `Box(fillMaxSize())`
的父约束夹到 112dp 是 Compose 的既定行为，改 `requiredSize` 会放大出界幅度、是纯视觉变更，
没真机看之前不动。转去核底部 Dock 的占位。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `DockInset = 96.dp` 是个裸常量，它的 96 其实是四段之和：`AppDock` 的上留白 `SpacingSm`(8) + `DockHeight`(62) + 下留白 `SpacingMd`(12) + 一轮没人命名的余量(14)。这四段分散在 `AppDimens.kt` 和 `AppDock.kt` 两个文件里，只靠注释维系 | 改 `DockHeight`（比如内层图标变大要抬高 Dock）时，没有任何东西提醒你 `DockInset` 也要跟着改：表现为列表最后一行被 Dock 压住，或者底部空出一大块。这种错编译不报、单测不报，只能靠眼睛在真机上发现 | 把那段 14dp 命名成 `DockContentGap`，`DockInset` 改成 `SpacingSm + DockHeight + SpacingMd + DockContentGap`——算出来还是 96，视觉零变化，但改 Dock 高度时留白自动跟上 |

核过、确认没问题的：

- 三个用到 `DockInset` 的地方（`AppScreen` 的两个 pager 分支、`AppSettingsTab`）都是 `pagePadding.calculateBottomPadding() + DockInset`，写法一致，没有哪一处自己另算；
- `DockTabCornerRadius = DockCornerRadius - DockVerticalInset` 本来就是推导式的（内层减去 Docker 自身内边距才同心），不需要动；
- 二级页（`SecondaryPageScaffold`）不挂 Dock，用的是 `PageBottomInset`，和 `DockInset` 各管一路，没有交叉；
- `MainStatusCard` 的 `StatusWatermarkSize = 136.dp`：确认是父约束 `enforceIncoming` 把它夹到 112dp，只观察不改。

单测 813 → **816**（新增 `DockInsetTest` 三条：留白等于 Dock 实际占位之和、算出来仍是 96 且余量仍是 14、`AppDock` 确实用 `SpacingSm`/`SpacingMd`/`DockHeight` 而不是自己写数）。

下一轮查「功能欠缺」：`z79.f` 那一路的 `COPY_TEXT_CUE_DESCRIPTION_KEY`（副标题）一直保持系统原值，要不要写 `decision.getDetail()`；以及复制直达在 `:aibubble` 进程的 bubble hook 有没有漏掉的入口。

## v1.334 — 反应慢：候选页首帧在等一个 shell 进程

这轮查「反应慢」，重点看通知/岛这条路有没有同步 IO 或主线程等待。通知本身没问题：
`postNotification`、图标加载（`AppIconCache.loadNow`）、活动记录落库都在
`HyperJumpNotification` 这个后台线程上跑，主线程那段只剩 `handler.post` 的定时器。

问题出在候选页——也就是点岛体打开的那一页。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `JumpChoicePage` 的候选是 `remember(intentId) { PendingJumpCoordinator.peekChoices(...) }` 算出来的，而 `remember` 的 lambda 跑在**组合里、主线程上**；`peekChoices` 为了补分身行会调 `cloneChoices` → `SystemLinkRepository.readUsers()` + 每个用户一次 `isPackageInstalledForUser()`，前者是 `su -c pm list users`（Shizuku 模式是 fork app_process），后者是 `pm path --user N`——都是**同步 fork 一个进程再等它退出**，单次几十到几百毫秒 | 用户点岛体到看到候选之间，首帧就卡在这一串 exec 上：白屏一下才出列表，机器慢的时候要一秒。这些数据在通知发出时已经在后台线程算过一遍了（`jumpActions` 同样要问用户列表和装没装），主线程完全是在重复付费 | 给 `readUsers()` 加 30 秒缓存（和已有的 `isPackageInstalledForUser` 装包缓存同一个口径），由通知发出时那次后台查询预热；候选页随后命中缓存，一次 exec 都不做。真加了分身，30 秒后自然刷新；用户列表本来也不会秒级变化 |

核过、确认不慢的：

- `postNotification` 里 `packageLabel` / `readUsers` / `isPackageInstalledForUser` 都在 `HyperJumpNotification` 线程，主线程不参与；
- `entry.cancel` 里的 `NotificationManagerCompat.cancel` 是一次轻量 binder 调用，还留在主线程可以接受；
- 剪贴板热路径的缓存（1 秒设置快照、规则列表版本号、500ms stat、浏览器集 60s、URL→包 16 条）上一轮已核过，这轮没有新发现；
- `HeadlessWebViewResolver` 的 `WebView` 创建本来就必须在主线程，且是在通知发出**之后**才 `post` 过去的，不影响岛先出现。

单测 809 → **813**（新增 `SystemLinkUsersCacheTest` 四条：窗口内命中、到点重问、时间倒退不算新鲜、`readUsers` 里缓存判断必须在 fork 之前）。

下一轮查「布局逻辑复杂」：`MainStatusCard` 里 `size(136.dp)` 被父约束夹成 112dp 那处（`StatusWatermarkSize` 与实际渲染高度不一致），以及 `DockInset = 96.dp` 与 `DockHeight = 62.dp` 的隐式耦合。

## v1.333 — 要求多余权限：清单没多余项，把散开的权限判断收成一处

这轮查「要求多余权限」。先把运行期会弹框的那几条逐一对着调用点核了一遍：

| 权限 | 什么时候申请 | 谁在用 | 结论 |
|---|---|---|---|
| `POST_NOTIFICATIONS` | 开短信验证码、开短信提醒、开邮箱验证码、切到 Shizuku 模式 | 验证码通知、跳转提醒、前台服务常驻通知 | 都要，不是多余 |
| `RECEIVE_SMS` | 只开短信验证码时（且已授权就不再申请） | `SmsCodeReceiver`（系统广播这条兜底路；system_server 那条不需要它） | 要，但注释已声明是兜底 |
| Shizuku 授权 | 只在 Shizuku 模式下、前台服务起来时 | `ShizukuClipboardMonitor` | 非 Shizuku 模式不会弹（首页首帧只读状态，`BootReceiver` 也先查 `isGranted`） |
| root | 只在用户自己切到 root 模式那一次 | `RootPermission` | 同上，首帧不申请 |
| `QUERY_ALL_PACKAGES` | 不弹框（普通权限） | 规则可指向任意包、云规则要判断任意包是否已装 | 换 `<queries>` 只能覆盖浏览器/启动器，规则目标包会失效，留着 |

所以这条**没有多余权限**。但这轮核的过程里发现权限判断本身没收口：

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `PermissionRequests.kt` 的注释写着「运行时权限该不该要只在这里判断」，实际有四处各自调 `ContextCompat.checkSelfPermission`：`HomePage` 两处（短信提醒）、`AppNotificationChannels.canDeliver`、`PendingJumpCoordinator.canPostJumpNotification` | 判断散开以后，加减一条权限只要漏掉一处，就会出现「申请了却不看它」或「看了却从没申请过」——两种都不报错，只表现为某功能没反应。这个模块已经因为「权限/通道判断只查了一半」栽过一次（只看权限、不看应用级开关和渠道，通知发出去被系统丢掉） | 四处统一走 `PermissionRequests.isPermissionGranted`，删掉各自的 `ContextCompat` / `PackageManager` 导入；行为完全不变，只是把「问系统」这件事收到唯一入口 |

核过、确认不多余的：`FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` 只在 Shizuku 模式用得到，但清单权限无法按模式声明，留着是对的；`RECEIVE_BOOT_COMPLETED` 只用来开机后把 IMAP 轮询和监控接回去，普通权限、不弹框；四条签名权限都是模块与 hook 之间的私有通道。

单测 807 → **809**（新增 `PermissionEntrySourceTest` 两条：`ContextCompat.checkSelfPermission` 只许出现在 `PermissionRequests.kt`；首页/通知渠道/跳转协调器都必须走 `isPermissionGranted`、不许自己比 `PERMISSION_GRANTED`）。

下一轮查「反应慢」：剪贴板热路径的缓存上一轮已核过，这轮看通知/岛的发送路径有没有同步 IO 或主线程等待（`PendingJumpCoordinator` 的通知构建、图标加载、`HeadlessWebViewResolver` 预热的时序）。

## v1.332 — 代码质量低：两处 hook 的「扫 dex 找混淆类」合成一份

这轮查「代码质量低」，按上一版预告从复制直达的两处 hook 往下看。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectHook.findHandlerClass` 与 `CopyDirectCue.findCueClass` 里各有一份几乎逐字相同的扫 dex 实现：`pathList` 反射、`dexElements`、逐 `dexFile.entries()`、`MAX_SCAN_NAME_LENGTH`、`SCAN_BUDGET_MILLIS` 限时三秒、`dexEntries` / `readField` 两个私有小工具各一份。两处唯一差别是「这个名字对应的类是不是我要的」的判据和日志头 | 同一套逻辑两份，改一份忘另一份不会编译报错、也不会单测报错，只会在真机上表现成「某一版某个 hook 找不到类」，而且没有报错指向这里。这半年为了容错在这段上动过好几次（限时、短名阈值、loader），每动一次都得记得改两处 | 新增 `hook/CopyDirectDexScan.java`：`find(classLoader, knownNames, matcher, what)`，判据做成 `Matcher` 回调（两个 hook 各自只留自己的 `candidate()`），日志头由调用方给（`copy direct` / `copy direct cue`）。两处 `findHandlerClass` / `findCueClass` 收成一行委托，删掉各自的常量与 `dexEntries` / `readField` 抄件 |

顺手清掉的：`CopyDirectHook` 与 `CopyDirectCue` 里不再需要的 `Enumeration`、`Log` 导入。

核过、这轮不改的：
- `CopyDirectHook.rewrite` / `CopyDirectCue.rewrite` 里「取 Context / 取 Bundle 字段 / 打日志」看着像重复，但两边的取值路径本质不同（一个是入参数组里挑 `Context` + `Bundle.getString("in")` 解 JSON，一个是从 `CueData.b().getParams()` 里取 `intention` 元素再取 content），强行合并只会多一层难懂的抽象，留着更清楚。
- `DiagnosticsCards.kt` 那几张卡的三段式骨架（标题 / 正文 / 按钮）暂不动：下一步先看有没有真正重复到影响一致性的地方，不为「看着重复」改 UI 结构。

单测 805 → **807**（新增 `CopyDirectDexScanSourceTest` 两条：两个 hook 都不许再自己实现扫 dex；`CopyDirectDexScan.find` 恰好被调用两次、预算常量只有一处）。

下一轮查「要求多余权限」：清单已在前一轮逐条对过调用点，这轮改看运行期主动申请的那几条（通知、短信、`QUERY_ALL_PACKAGES` 的使用是否越界），以及有没有申请了但只在某个模式用得到的权限。

## v1.331 — 无用代码：删掉 CopyDirectStatus.isActive

这轮查「无用代码」，按上一版预告从复制直达这半年的迭代痕迹扫过去。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectStatus.isActive(service)` 全仓零调用方（连同它专用的 `OK_PREFIX`）。它的注释写着「拿不到、或者不是 `ok` 开头的，调用方就该退回超级岛/普通通知」 | 那个降级路径已经整条删掉了：分派改成纯函数 `jumpDelivery`，`PendingJumpCoordinator` 里连 `CopyDirectStatus` 都不出现（有测试钉着）。方法留着，等于在代码里声明一个并不存在的降级行为——下一个人照它去改协调器，就会把「系统气泡和我们的岛同时出现」这个已经修好的毛病请回来 | 删掉 `isActive` 和 `OK_PREFIX`，把注释改成「曾经有过、那条路已整条去掉，分派见 `jumpDelivery`」，让读到的人知道别再往这加 |

扫过、没问题的（都不止一处引用，不是死代码）：
- `Config` 里所有 `KEY_*` 都有读取方，没有「只写不读」的键。
- `CopyDirectProbe` 的 `mark()` 有 6 处调用，写 logcat + `externalCacheDir/hypercopy_probe.log` 两处，注释里说明了「只写不读是故意的」。
- `CopyDirectIcons` 的 `resName` / `resId` / `usableResName`、`CopyDirectDriveTable` 的 `firstUrl` / `lookup` / `hostOf`、
  `CopyDirectBridge` 的 `decide` / `resolveBuiltIn` / `openTitle` / `writeIcon` 全部有调用方。

单测 804 → **805**（`CopyDirectDeadCodeTest` 新增一条：`isActive` / `OK_PREFIX` 不许回来，`state` / `called` 必须还在）。

下一轮查「代码质量低」：重点看 `CopyDirectHook` 与 `CopyDirectCue` 里重复的「取 Context / 取 Bundle 字段 / 打日志」
这套小动作，以及 `DiagnosticsCards.kt` 里几张卡重复的三段式骨架。

## v1.330 — UI 不统一：诊断页「没接管」把三种情况说成了一种

这轮查「UI 不统一」，按上一版预告看诊断页复制直达那张卡的判定口径。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectCard` 只有两种说法：有状态显示「已接管：…」，其余一律「没接管：气泡里还是系统自己选的 App（LSPosed 里要勾上小米澎湃 AI 引擎…）」。但「其余」里混了三件事：模块服务没连上、服务连上了但 hook 从没写回、写回了但不是 `ok` | 服务没连上的时候，这一页根本读不到任何东西，跟 hook 挂没挂上无关；可它就写着让你去 LSPosed 里勾应用、去重启小米澎湃 AI 引擎。用户照着改了一个本来就没问题的设置，改完还是一样——这跟别的卡（「模块服务未连接」单独一句）也不一致 | 拆成三态：有状态 → 「已接管」；`service == null` → 新增 `diagnostics_copy_direct_disconnected`「读不到状态：模块服务还没连上（下拉刷新或重开本页），跟 hook 有没有挂上是两件事」；其余才是原「没接管」那句。中英两份文案同步加 |
| 「系统已经调用过」那行直接读 `App.xposedService`，与上面那行的判定各读一次 | 同一张卡里对同一个东西读两遍，以后要改「服务拿法」就得记着改两处 | 两处都用同一个局部 `service` 变量 |

核过没问题的项：
- 标题用 `headline1`、正文用 `body2` + `onSurfaceVariantSummary`、卡片内边距用 `DiagnosticsMargin`，
  与同文件里其它卡片一致，没有另起一套。
- 「没接管」那句本身仍然准确（服务连着、hook 没写回，就是没接管），没有改它的措辞。
- 「系统已经调用过」仍然只在有值时出现，不会给空行。

单测 802 → **804**（新增 `DiagnosticsCopyDirectTextTest`：三态顺序、两语言文案齐全）。

下一轮查「无用代码」：从复制直达这半年的迭代痕迹看——`CopyDirectProbe`、`CopyDirectStatus` 的几个读取口、
以及 `Config` 里可能已经没人读的键，逐个看有没有只剩写入方没有读取方的。

## v1.329 — 前后逻辑冲突：hook 要读的跳转方式过去是 apply 写的

这轮查「前后逻辑冲突」，按上一版预告从「App 侧 apply、hook 侧按文件跨进程读」这条时序切进去。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `persistJumpNotificationMode` 用 `edit { }`（即 `apply()`）写 `KEY_JUMP_NOTIFICATION_MODE`，而 `CopyDirectHook.rewriteRequested` 在 aicr 进程里用 `getRemotePreferences` 读它 | `apply()` 只保证本进程内存里立刻可见，落盘是异步的；跨进程那一侧走的是文件。用户刚把跳转方式切成超级岛、接着复制一条链接，hook 可能还读到旧值（再叠上它自己 3 秒的缓存），于是系统气泡照样被改写——超级岛和复制直达两套东西一起弹，而界面上写着只该弹一套。这是「写完立刻跨进程读」的经典时序冲突，不是谁慢了一点的问题 | 这一处改成 `edit(commit = true)`。它只在拨开关时发生一次，同步写盘的代价可以接受；注释里写清了为什么这一处不能跟着默认策略走 |
| `settingsPreferences` 的注释还写着「本应用没有跨进程直读 prefs 的地方」，并以此证明 apply 够用 | v1.328 补上 `xposedsharedprefs` 之后，这个前提已经是假的：hook 进程通过 remote prefs 读的正是这份文件。注释留着会把下一个人引到同一个坑里（照着这句话继续用 apply） | 注释改成「这句『读侧』只对本进程成立」，并把「hook 要读的键」列进保留 commit 的例外清单 |

核过没问题的项：
- hook 侧真正用 remote prefs 写的两处（`RuleSnapshotSync` 的规则快照、`SettingsRepository.syncLogLevelToLsposed` 的日志级别）
  本来就是 `commit()`，不受这条影响。
- hook 读的键一共五个（`KEY_COPY_DIRECT_CALL` / `KEY_COPY_DIRECT_STATE` / `KEY_JUMP_NOTIFICATION_MODE` /
  `KEY_LOG_LEVEL` / `KEY_RULES_SNAPSHOT`），除跳转方式外都由 hook 自己写或由 remote prefs 写，没有第二个 apply 受害者。
- hook 侧对「读不到模式」的处理是故意 fail-open（照做改写），这点不改：读不到不等于用户选了别的模式，
  改成 fail-closed 会让 prefs 一抖就整套静默失效。

单测 800 → **802**。过程中红过一次：新加的正则断言 `fun persistJumpNotificationMode(...) \{.*?
    \}` 忘带
`RegexOption.DOT_MATCHES_ALL`，函数体跨行匹配不上，报「没找到 persistJumpNotificationMode」。是我测试写错，
补上选项后全绿，生产代码没动过。

下一轮查「UI 不统一」：重点看诊断页复制直达那张卡的文案与其它卡是否同一口径，以及「没接管 / 读不到」
两种原因在界面上是否还混成一句（v1.328 只修了通道，判定口径没动）。

## v1.328 — 功能欠缺：给复制直达的状态回报补上开关（remote prefs 一直是死的）

这轮查「功能欠缺」，按上一版预告从「接管失败只有静默放行、用户只能翻 LSPosed 日志」切进去，
顺着诊断页那行「没接管」往回查，发现问题不在诊断页，在更下面：**它读的那份 prefs 从来就读不到。**

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `AndroidManifest.xml` 没有声明 `xposedsharedprefs`。而复制直达的状态、调用痕、日志级别全走 `getRemotePreferences`（`CopyDirectStatus` 两处读、`CopyDirectHook` 的 `writeState` / `writeStateUnlessOk` / `noteCalled` / `snapshot` / `rewriteRequested` 五处读写、`HookLog.init`、`SettingsRepository.syncLogLevelToLsposed`） | 这是 libxposed 远程 prefs 的硬前提，缺了它 `getRemotePreferences` 每次都抛，而我们所有调用点都是 `runCatching` / `try-catch`——「prefs 读不到」和「hook 根本没挂上」在界面上长得一模一样。这就是诊断页一直写「没接管」、`KEY_COPY_DIRECT_CALL` 那行「系统已经调用过」从来没出现过、hook 侧写的状态从来没落过盘的直接原因；连带 `rewriteRequested` 每次都读不到模式、`HookLog` 每次退回默认级别。这类缺失不报错、不崩溃，只能靠清单本身看出来 | 清单里补 `<meta-data android:name="xposedsharedprefs" android:value="true" />`，并注清楚它管的是什么 |
| prefs 名 `hypercopy_settings` 是字面量还是常量，没有任何东西守着 | App 侧写、hook 侧读必须同一个名字。哪天有人在某个文件里写死字面量、之后再改 `Config.PREFS_NAME`，两边就各读各的——症状和上一条完全一样，而且更难查 | 新增 `RemotePrefsSourceTest`：一条断言清单里必须有 `xposedsharedprefs=true`，一条把 `"hypercopy_settings"` 的字面量出现范围钉死在 `Config.kt` |

修完之后这条链路才有可能说话：hook 装上了会写 `ok:<类名>`，系统第一次调进来会写 `target_code=…`，
诊断页这两行才有内容可显示。**真机上是否真的通了，要等你装下一版包看诊断页**——
这一版只保证「通道不再是死的」。

核过没问题的项：
- `state()` / `called()` 的读取语义本身没问题：读不到返回 null、`isActive` 只认 `ok` 前缀，
  不会把异常当成「没接管」之外的结论。
- hook 侧写状态用 `commit()`（同步）而不是 `apply()`，跨进程读得到，这点本来就对。
- 清单其余 meta-data（`xposedminversion` / `xposeddescription` / `xposedscope` / `libxposed`）
  齐全，`staticScope=true`、作用域 `system` + `com.xiaomi.aicr` 未动。

单测 798 → **800**。

下一轮查「前后逻辑冲突」：重点是 App 侧写 prefs 用 `apply()`（异步落盘）、hook 侧却按
「一次复制读一次」跨进程取——时序上是否会出现刚改设置、下一次复制仍读到旧值；以及诊断页
把「读不到 prefs」和「hook 没挂上」显示成同一句话这件事，判定口径要不要分开。

## v1.327 — 布局逻辑复杂：首页三张卡的定义和行高都不再各写一遍

这轮查「布局逻辑复杂」。上一版预告里说的 `MainStatusCard` 那组 `offset(34.dp, 38.dp)` +
`size(136.dp)` 其实 v1.320 已经收进 `AppDimens` 了（`StatusWatermarkSize` /
`StatusWatermarkOffsetX` / `StatusWatermarkOffsetY`），预告过期，所以按现状重新找：
问题不在那一张卡内部，而在**它外面那层「宽屏 / 窄屏」分支**。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `StatusCard` 的宽屏分支和窄屏分支各把三张卡完整写一遍：`active` / `moduleConnected` / `batteryUnrestricted` 各出现两次、两段文案各出现两次、`.height(StatCardHeight)` 出现六次 | 三张卡的实际内容只有一份，却要在两个分支里同步维护。给状态卡加一个参数（比如「监听方式」），只改宽屏分支不会报错、不会崩，只会让同一个首页在平板和手机上长得不一样——这种差异只能等用户截图。这也正是这个文件当初从 742 行的页面里拆出来要解决的同一类问题 | 三张卡各定义一个 `@Composable (Modifier) -> Unit`（`statusCard` / `workModeCard` / `ruleCountCard`），两个分支只决定怎么排：宽屏 `Row` 三张各 `weight(1f)`，窄屏 `Column` 里状态卡 `fillMaxWidth()`、下面 `Row` 放两张数字格。参数和文案现在各只有一处 |
| 卡片行高由调用方传：六处调用点各自追加 `.height(StatCardHeight)` | 行高是「首页这三张卡」的固有属性，不是排布方式的一部分。调用方少传一次，那张卡就比旁边矮一截，而宽屏分支用的是 `verticalAlignment = CenterVertically`，矮的那张会居中错位；以后复用 `StatCard` 到别处也得记得补这一句 | `.height(StatCardHeight)` 移进 `MainStatusCard` 和 `StatCard` 自身，调用方只决定宽度（`weight(1f)` / `fillMaxWidth()`） |

行为上没有变化：宽屏三张等宽等高并排、窄屏状态卡独占一行 + 两张数字格并排，和 v1.326 一致，
只是「同一件事写两遍」变成了「写一遍、排两次」。

核过没问题的项：
- 宽屏断点仍走 `WideLayoutBreakpoint`（600dp），窄屏正方形卡的老问题（折叠屏展开时状态卡长到
  270dp）保持已修状态，`aspectRatio(` 仍未回来。
- 水印图标仍是「锚右下角 + 偏移出界」一层，没有补回中间那层 `fillMaxSize().offset(`。
- `StatCard` / `MainStatusCard` 全仓只有 `HomeCards.kt` 在用（`grep` 确认），把它们的高度收进自身
  不会影响别的页面。

测试：`HomeStatusCardLayoutTest` 新增 2 条（三张卡各定义一次、行高归卡片自身），
`HomeStatusLayoutTest` 里「六处调用各传一遍」的断言改成「两张卡各带一次」。

单测 796 → **798**。

下一轮八类已走完一圈，回到「功能欠缺」：从诊断页与首页的入口齐不齐看起，
重点看复制直达这条链上「接管失败」有没有可自查的告警入口（现在是静默放行，用户只能靠 LSPosed 日志）。

## v1.326 — 反应慢：Shizuku 那条路把整段规则匹配压在主线程上

这轮查「反应慢」，按预告沿剪贴板主链路走一遍「一次复制到岛出现」。广播那条路三个月前
就专门优化过（`ClipboardTextReceiver` 里那段注释写得很清楚：读盘、判模式、跑规则、发通知
全部挪到工作线程，主线程只取 extra）。**但 Shizuku 那条路漏了同一件事。**

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `ClipboardFloatingActivity.readClipboardAndFinish` 用 `Handler(Looper.getMainLooper()).postDelayed({ ClipboardTextHandler.handle(...) }, 120)` 把处理扔回主线程 | 这个 `handle()` 一次要干：读设置 prefs、读规则文件（冷启动是整份 JSON 解析）、编译上百条正则、跑 `resolveRuleCandidates`、再跑 `SystemLinkHandler` 的 `queryIntentActivities`（跨进程 IPC，冷启动两条）。整段压在 App 主线程上，而这条主线程此刻还要收尾透明 Activity 的窗口动画；不锈钢窗口明明已经退场，岛要等这几百毫秒才出现——用户看到的就是「复制完愣了一下才弹」。而且 `handle()` 本来就在广播路的**工作线程**上跑，是被证明可以离主线程的 | `ClipboardTextReceiver` 的工作线程换成 `newSingleThreadScheduledExecutor`，并开一个 `internal fun postDelayed(delayMillis, block)`；Activity 改成 `ClipboardTextReceiver.postDelayed(120) { handle(...) }`。120ms 的延迟照旧留着（先让窗口退场，别和岛抢焦点），但排队排到工作线程，且和广播路共用同一条线程，两条路不会并发跑进 `ClipboardTextHandler` |

核过没问题的地方（都是早就做好的，这次只确认没退化）：
- `ClipboardTextHandler.settingsFor` 有 1 秒快照缓存；`rulesFor` 用列表实例 + 命中计数版本号
  决定要不要重排，避免每次复制重编译正则；`RuleRepository.readRules` 有 500ms stat 缓存。
- `SystemLinkHandler`：通用浏览器集合缓存 60 秒、URL → 处理包缓存 16 条 / 60 秒，都用单调时钟。
- `ClipboardFocusRequester`：800ms 防抖 + 前台包缓存 1.5 秒（命中缓存就不跑 `dumpsys window`），
  `dumpsys` 与 `am start` 合成一条 shell，fork 也挪到了单线程队列，不再卡住 logcat 读取线程。
- `RuleUsageStore.record` 只改内存 + `version++`，落盘交给自己的单线程调度器。
- 一次复制实际读盘次数：设置 prefs（内存缓存）、规则文件（500ms 内复用，超出只做两次 stat）。

新增 1 条测试：透明 Activity 不许再把处理 `postDelayed` 到主 Looper，必须走
`ClipboardTextReceiver.postDelayed`，且 120ms 延迟不许被顺手删掉。

单测 795 → **796**。

下一轮查「布局逻辑复杂」：按遗留清单先动 `MainStatusCard` 里
`offset(34.dp, 38.dp)` + `size(136.dp)` 那组魔法数字。

## v1.325 — 要求多余权限：十一条权限逐条对回调用点，没有一条是多余的；顺手把这份清单钉成测试

这轮查「要求多余权限」。做法是把 `AndroidManifest.xml` 里手写的权限、以及
`processReleaseMainManifest` 合并出来的**最终**权限列表，逐条对回代码里真实的调用点。
结论：**没有需要删的权限**，这一轮不改行为。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 权限清单只在人脑子里，合并进来的新权限没人看得见 | 不是凭空担心：ML Kit 的 datatransport 已经悄悄塞过一条 `ACCESS_NETWORK_STATE`，而模块一张图都不上传、也从不判网，那条权限零调用方，只能靠 manifest 里的 `tools:node="remove"` 按名删。手写 manifest 看不出这件事，人眼审代码也审不出来，下次换个依赖升级照样会被塞 | 新增 `ManifestPermissionTest`（3 条）：① 手写权限必须严格等于这十一条，多加一条就得改测试并交代用途；② 自己声明的四个能力权限必须仍是 `signature` 级；③ `ACCESS_NETWORK_STATE` 的 `tools:node="remove"` 不许被删掉 |

逐条核过（都有真实调用点，一条不缺也一条不多）：

| 权限 | 调用点 |
|---|---|
| `INTERNET` | `CloudRulesRepository` 拉云规则（`HttpURLConnection`）、`OneRedirectResolver` 跟老式 http 短链的 301 |
| `QUERY_ALL_PACKAGES` | `SystemLinkHandler`/`AppActivityPickerDialog`/`PackagePickerDialog`/`AppListPage` 的 `queryIntentActivities`，规则要按包名判「目标装没装」 |
| `POST_NOTIFICATIONS` | `AppNotificationChannels`、`PendingJumpCoordinator`、`MailCodeActivity`、`AppScreen` 的运行时请求 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | `ClipboardMonitorForegroundService`（manifest 里 `foregroundServiceType="specialUse"`，带的 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` 说明写的是 Shizuku 剪贴板监控） |
| `RECEIVE_SMS` | `SmsCodeReceiver`（系统广播兜底），另有 `HookEntry` 在 system_server 直收 `SMS_RECEIVED` |
| `RECEIVE_BOOT_COMPLETED` | `BootReceiver` 收 `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 重排后台任务 |
| `CLEAR_CLIPBOARD` | `ClipboardClearAfterJump` 发广播带此权限，hook 侧 `registerReceiver` 用它当接收权限 |
| `SYNC_TRIGGERS` | `TriggerIndexSync` 发、`HookEntry` 注册时要求 |
| `WRITE_CLIPBOARD` | `PrivilegedClipboard.sendOrdered` 发、`HookEntry` 注册时要求 |
| `INJECT_TEXT` | `PrivilegedClipboard` 注入文本用、`HookEntry` 注册时要求 |

合并清单里还多出两条，都不是我们写的、也都必须留着：
`io.github.hypercopy.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`（AGP 给
`RECEIVER_NOT_EXPORTED` 自动加的），`moe.shizuku.manager.permission.API_V23`（Shizuku 库的，
模块确实在用 Shizuku 模式）。

`scope.list` 也没多要：`system` 对应 `HookEntry` 在 system_server 里干的四件事（免权限读剪贴板、
代写剪贴板、代收短信、`INJECT_EVENTS` 敲字），`com.xiaomi.aicr` 对应复制直达。

单测 792 → **795**。

下一轮查「反应慢」：剪贴板主链路（`ClipboardMonitor` → 规则匹配 → 岛/通知）上再看一次有没有
在热路径上做同步 IO 或重复读 prefs 的地方，重点看一次复制到气泡出现之间到底读了几次盘。

## v1.324 — 代码质量低：两条接管路的两级判定收进一处，改一处不会再漏另一处

这轮查「代码质量低」，按上一版预告做复制直达的去重。三条钩子里，`pm4.b` 那条（handler）
和 `z79.f` 那条（cue）都有一模一样的一小段：读规则快照 → `resolve()` → 没命中就问
`resolveBuiltIn()` 内置网盘表 → 还不行才放行。两边逐字雷同，只有日志前缀不一样。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectHook.rewrite()` 与 `CopyDirectCue.rewrite()` 各有一份「规则库 → 内置表」两级判定，13 行几乎逐字相同 | 这段是**唯一**决定「气泡换不换」的逻辑。以后调优先级（比如内置表要排在规则前面、或者要新增第三级）只要漏改一份，就会出现「handler 那条路好了、cue 那条路还落回浏览器」——而真机上哪条路被走到取决于系统版本，肉眼分不出来，只能靠猜。v1.321 修图标时就正好要同时改两处 | 在 `CopyDirectBridge` 里加 `decide(context, text, snapshot, classLoader, trace)`：先 `resolve()`，有结果直接返回；否则 `resolveBuiltIn()` 并把结果回调给调用方打日志。两处改成各一行调用，前缀仍由调用方拼（`b():` / `cue:`） |

`trace` 用 Kotlin `fun interface Trace`，Java 侧直接写 `message -> note(module, "b(): " + message)`
就是一行 lambda，不需要 Java 那边再开一个匿名类。日志文案有一处微调：cue 路原来打
「也没认出」，现在和 handler 路统一成「也没认出这段文本」——只在诊断日志里，行为不变。

核过没问题的（同类项，不动）：
- `resolve()` / `resolveBuiltIn()` 本身没有重复：一个查规则快照、一个只认域名，职责不重叠。
- 两条路的「取文本」差异是真实的差异，不能合并：handler 从 `Bundle["in"]` 的 JSON 取
  `recognitionText`，cue 从 `Intention.params` 取，且取不到时还能退到系统存的 intent URI。
- 两条路的「判同一个包」行为不同也是故意的：cue 有原包名可比（相同就跳过改写），
  handler 的入口 Bundle 里没有原包名，只能靠 `target_code`。
- `Note.first` 与 `note` 仍是两条独立通道：前者只记第一次（cue 会被反复调），
  后者每次都记（handler 需要看到每次进入）。

`CopyDirectFallbackTest` 里「两处接管都留了内置表兜底」这条改为盯新结构：
两条路都必须调 `INSTANCE.decide(`、`decide` 里必须真的问内置表、规则命中才允许提前返回。

单测 792 → **792**（这次是改结构，没新增用例；原断言同步到新调用点）。

下一轮查「要求多余权限」：把 `AndroidManifest.xml` 的 `uses-permission` 与
`META-INF/xposed/scope.list` 逐条对一遍代码里真实的调用点，看有没有声明了却根本没用到的。

## v1.323 — 无用代码：cue 那条路少反射一个从不使用的键，方法注释不再两段叠着写

这轮查「无用代码」，范围按上一版的预告限定在复制直达的三处钩子。这三个文件的共同难点是
**改错不报错**：少一个键、多一个键，编译都过，只在真机上表现为「气泡一动不动」。所以这一轮
只删「确实没有任何读方」的东西，不碰任何还在链路上的代码。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectCue` 里的 `descriptionKey`：install 时反射取 `COPY_TEXT_CUE_DESCRIPTION_KEY` 存进静态字段，之后**再没有任何地方读过它** | 一来 install 时白多一次 `getDeclaredField`；二来它是「我们改过副标题」的假象——气泡上的副标题始终是系统原值，将来谁想改副标题会以为这里已经接好了 | 删掉 `DESC_KEY_FIELD` 常量、`descriptionKey` 字段和那一行赋值。写 cue 的四个键（包名/名字/标题/图标）原样保留 |
| `noteCalled` 上面压着两段 `/** */` 文档注释 | Java 只把紧邻方法的最后一段当文档，前一段在 IDE 悬停里根本看不到——而它写的正是「为什么这条线索和 `KEY_COPY_DIRECT_STATE` 分开存」这条关键结论，等于白写 | 合并成一段：保留「两个问题不能混在一个字符串里」的原意，补上「返回 false 时不置记过标记，下次复制还会再试」，也就是调用方真正的语义 |

新增 `CopyDirectDeadCodeTest`（3 条）：cue 不许再出现 `DESC_KEY_FIELD`/`descriptionKey`
且四个真在用的键必须还在；`CopyDirectHook.java` 里不许出现相邻两段文档注释；
`notedEntry` 的置位必须以 `noteCalled` 返回 true 为前提（commit 失败不能被当成记过了）。

核过没问题的（同类项，不动）：
- `CopyDirectCue` 其余五个键（`packageKey`/`nameKey`/`titleKey`/`iconKey`/`intentUriKey`）
  都有读路径：前四个写进 cue，`intentUriKey` 在 `recognitionText` 取不到时兜底。
- `CopyDirectHook`：`MAX_SCAN_NAME_LENGTH`/`SCAN_BUDGET_MILLIS`/`processName()`/`installed`
  都还在扫描与入口路径上；`noteCalled` 的返回值被 `notedEntry` 使用，不是只写。
- `CopyDirectProbe` 只写不读是**故意**的（注释已写明：logcat 与 `hypercopy_probe.log` 是
  没有 root 也能取证的两条通道），不属死代码，保留。
- `CopyDirectBubble.TARGET_FILE`（`hypercopy_cue_target.txt`）对应「决策进程写、气泡进程读」，
  读方在同文件的 `packageFor`，是活的跨进程通道。
- `CopyDirectBridge.Decision.iconUri` 仍是 `pm4.g` 失败后的兜底，`iconUri()` 末尾会用到。

单测 789 → **792**。

下一轮查「代码质量低」：`CopyDirectHook.rewrite()` 与 `CopyDirectCue.rewrite()` 前半段
（取文本、规则、内置表兜底、判同一个包）几乎是同一段复制品，看能不能抽成一处而不动行为。

## v1.322 — UI 统一：底部留白收成一份常量，规则 Tab 不再比别的 Tab 多一截

这轮查「UI 不统一」。上一轮把首页状态卡的水印魔法数字收进 `AppDimens` 之后，顺手把
「页面四边的留白」也过了一遍。左右 `PagePadding`、顶部 `PageTopInset` 都是单一来源，
唯独**底部**那个 16dp 写了两遍、还有一页在它上面又叠了一层。

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 底部留白在页面参数默认值 `bottomContentPadding: Dp = 16.dp` 里写一份，在二级页 Activity 的 `paddingValues.calculateBottomPadding() + 16.dp` 里又写一份 | 同一个数在两处各自成立：谁改了页面默认值，六个二级页的调用点不会有任何变化（它们传的是自己的 16），反之亦然。同一条「最后一项离底边多远」的规则，在代码里有两个可以单独改的旋钮 | 新增 `PageBottomInset = 16.dp`；10 个页面的参数默认值和 6 个二级页 Activity 的偏移量全部改从这一个常量取 |
| 规则 Tab 的内容底部是 `bottomContentPadding + 12.dp`，其它四个 Tab 都是一分不加 | 主页面底栏是同一套 `DockInset`，五个 Tab 里只有规则页最后一列多出 12dp 空地。没有任何注释说明这 12 是为什么留的，看着就是一次调间距留下的尾巴 | 去掉 `+ 12.dp`，五个 Tab 统一按 `PageBottomInset` |
| 云规则分区塞进规则页时 `topContentPadding = 4.dp` | `SpacingXs` 就是 4dp，同一处却裸写了数字，跟旁边 `top = SpacingXs` 自相矛盾 | 改 `SpacingXs` |

顺带清掉 11 个文件的 `import androidx.compose.ui.unit.dp`——它们的最后一个 dp 字面量
就是这次收掉的那个 16，常量一接手，导入就空了，留着只是噪声。

新增 `PageInsetSourceTest`（4 条）：常量只有一份且 AppDimens 里 16dp 只允许
`SpacingLg` / `PageBottomInset` 两个有名字的；十个页面参数默认值必须走常量；
六个二级页 Activity 不许再写 `+ 16.dp`；任何页面不许在 `bottomContentPadding` 之上再加数。

核过没问题的（同类项，不动）：
- 左右留白：十个页面与 `AppScreen` / `AppSettingsTab` 全部走 `PagePadding`，没有裸值。
- 顶部留白：六个二级页 Activity 与两个主 Tab 容器都走 `PageTopInset`。
- 标题栏：九个二级页里八个走 `SecondaryPageScaffold`；`RuleBrowserPage` 保留自绘，
  但那行是浏览器地址栏（返回键 + 输入框 + 打开按钮），不是标题栏，注释已写明原因。
- 空态/加载态：`EmptyPage` / `LoadingPage` / `LoadingPageWithDefaultLabel` 已覆盖全部列表页，
  页面里没有手写的进度圈或灰字空态。
- 字号：`fontSize` 只出现在 `AppDimens` 的五个常量定义处，页面里没有裸 sp。

单测 785 → **789**。

下一轮查「无用代码」：`CopyDirectHook` / `CopyDirectCue` 两条接管路径在 v1.321 之后
又多了几处只写不读的字段和只记不用的日志，对着调用图逐个问「还有谁在用」。

## v1.321 — 复制直达：图标给 null 导致整条数据被系统丢掉（真机「还是不行」的根因）

上一版把「规则快照 / 模式开关」这两个门禁拆了，还是不行。这一版按用户的意见，逐行对比
HyperEnhance 的反编译结果，把两边**实际塞给系统的东西**摆在一起比，找到了差别不在门禁，
而在图标：我们交出去的 `iconUri` 是 null，HyperEnhance 永远是 `pm4.g(ctx, resId)` 的真 URI。

证据链（aicr 4.14.0 字节码）：

1. `pm4.f(title, desc, iconUri, intent)` 生成的 JSON 是
   `{"status":0,"copyDirectData":{"title":…,"description":…,"iconUri":…,"intentUri":Intent.toUri(1)}}`。
2. 消费端 `q82.parse(String)` 把这个串用 kotlinx.serialization 解成 `CopyDirectData`，
   四个字段都是非空 `String`。`iconUri` 为 null 时反序列化直接失败。
3. `parse` 的失败分支不是抛错，而是返回 `r82(status, null, null, null, null)`——
   标题、副标题、图标、跳转 intent 全空。系统拿不到可用数据，就退回它自己那份
   「获取小米浏览器应用」。界面上看起来，和「hook 完全没生效」一模一样。

而我们的两条图标兜底当时都是断的：

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 内置表里的图标名是照「`app_icon_` + 包名」猜的（`app_icon_com_quark_browser`） | 反编译 `w40.a(pkg)`：它也只是把包名拼成这个名字，**不检查图在不在**。夸克、123 网盘这些系统不认识的包，aicr 里根本没有这张 drawable，`getIdentifier` 返回 0 | 新增 `CopyDirectIcons.usableResName(context, name)`：名字落地查一次，查不到就换系统一定有的 `notification_icon_website`（HyperEnhance 用的就是这张） |
| `writeIcon` 里 `Class.forName(HCE_PROVIDER_CLASS)` 没带类加载器 | 它会用**调用方**（HyperCopy 模块自己的 APK 加载器）去找 aicr 的 FileProvider，必然 `ClassNotFoundException`，这条兜底从来没成功过一次 | 加 `classLoader` 参数并 `Class.forName(name, true, loader)`；`resolve()` / `resolveBuiltIn()` 都把 aicr 的 loader 透传下来 |
| `pm4.f(..., iconUri=null, ...)` 照发不误 | 见上：null 会让系统那条数据整块作废，等于主动把气泡顶回浏览器 | `rewrite()` 里图标仍为空就**不下发**（记一条日志后放行），宁可这次不接管，也不提交一份坏数据 |

顺带把 cue 那条路也纳入同一套口径：写进 `copy_text_jump_app_icon_res` 的名字同样先落地校验，
不再往里塞一个查不到的 drawable 名。

新增 `CopyDirectIconTest`（5 条）：兜底常量取值、`Class.forName` 必须带 loader、`writeIcon` 签名、
内置表命中要走 `w40`、两处接管都必须过 `usableResName` 且禁止下发空图标。
`CopyDirectFallbackTest` / `CopyDirectPortSourceTest` 跟着新签名同步。

单测 780 → **785**。

## v1.320 — 权限面复核（无多余项），顺手收掉首页状态卡的水印魔法数字

这轮按八类里的「要求多余权限」查了一遍清单，结论是**没有多余权限可删**，逐条见下。既然这一类
已经见底，就把任务里挂着的遗留一并收掉：`MainStatusCard` 里 `offset(34.dp, 38.dp)` + `size(136.dp)`
三个裸数字（属「布局逻辑复杂」类）。

权限逐条核对（都有活调用方，不动）：

| 权限 | 实际用途 |
|---|---|
| `INTERNET` | 云端规则同步、更新检查、IMAP 收验证码 |
| `QUERY_ALL_PACKAGES` | 应用列表/白名单、规则候选的应用名与图标 |
| `POST_NOTIFICATIONS` | 跳转通知、验证码提醒 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Shizuku 剪贴板监控前台服务（清单里已带 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`） |
| `RECEIVE_SMS` | `SmsCodeReceiver` 收系统短信 |
| `RECEIVE_BOOT_COMPLETED` | `BootReceiver` 重排 IMAP 轮询与监控 |
| 4 个 `io.github.hypercopy.permission.*`（signature） | 都不是清单组件权限，而是 `registerReceiver(..., broadcastPermission, ...)` 里的广播权限，hook 侧与 App 侧各持一端 |

| 找到的问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 状态卡水印的三个数字裸写在布局里 | 改图标大小不知道该动哪个，另外两个要不要跟着动也没依据；靠读代码猜「34 和 136 是什么关系」 | 收进 `AppDimens`：`StatusWatermarkSize/OffsetX/OffsetY`，注释写明「推出量 ≈ 尺寸四分之一」这条比例 |
| 水印套了两层 Box | 外层 `fillMaxSize().offset(...)`，里层 `contentAlignment = BottomEnd`，读起来像「先铺满再整体平移」，实际等价于「右下角 + 偏移」 | 去掉中间层，直接 `align(Alignment.BottomEnd).offset(...).size(...)`，视觉等价、代码只表达一件事 |

新增 `HomeStatusCardLayoutTest`（3 条）：布局里不许再出现裸数字、常量必须定义在 `AppDimens` 且比例合理、
不许把中间那层 `fillMaxSize().offset(` 补回来。

单测 777 → **780**。

## v1.319 — 复制直达：补一条不依赖规则库的底线

照着 HyperEnhance 的 `CopyDirectHooks` 逐行对了一遍，问题不在 hook 挂没挂上，而在**两处接管都把
「能不能动手」绑在了两个随时可能为空的东西上**：App 侧的模式开关、App 侧推过来的规则快照。
任何一个是空的，接管就静默放行，气泡原样退回系统那句「获取小米浏览器应用」——外表和「hook 没挂上」
完全一样。HyperEnhance 之所以在这台机器上稳，是因为它两条都不看，只认域名。

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `rewriteRequested` 读不到 prefs 时返回 `false` | `getRemotePreferences` 在多进程冷启动早期、被清 data 后会读失败；一失败就把「复制直达模式」判成「不是」，两处 hook 全部放行。这正是「装上了却没效果」的最短路径 | 读不到 / 从没设置过一律按「照做」；只有读到明确的别的模式（超级岛、普通通知、关闭）才让系统留着 |
| `snapshot` 为空时直接 `return original` | 规则快照是 App 异步推的，进程刚起、刚开过功能时就是空。空了就一条都不改，等于没装 | 新增 `CopyDirectDriveTable`（内置网盘域名表）+ `CopyDirectBridge.resolveBuiltIn`：规则库优先，规则库不可用就用域名直判，目标必须已安装且能接 VIEW |
| 规则库没命中就彻底放弃 | 规则库是用户可编辑的，「网盘类」规则可能被删、被禁用、被判重逻辑跳过；这不该等于「系统气泡不许接管」 | 同上，内置表兜底；两处（`pm4.b`、`z79.f`）都加 |
| `z79` 只认 `recognitionText` | 决策框架不保证这个参数一定在，取不到就整条放行 | 取不到时退回读 `q82.COPY_TEXT_INTENT_URI_KEY` 的 intent 原文，从里面提链接 |

新增 `CopyDirectFallbackTest`（7 条）：夸克链接、微信整段文本提取、百度/迅雷/123 域名、子域名与结尾标点、
普通链接与纯文本不接管、两处都必须留内置表兜底、模式读不到必须照做。

单测 770 → **777**。

## v1.318 — 状态写入不再「先当成成功」，读不出来宁可不写

自审这轮查代码质量，盯着状态写入的失败路径——这一路写的是诊断页的全部结论，写错比不写更坏。

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `notedEntry = true` 写在 `noteCalled(...)` **之前** | 写入失败（commit 返回 false 或抛异常）也算「记过了」，这个进程之后再也不会尝试。诊断页就永远停在一句「系统没调用过」，而这句话是假的 | `noteCalled` 改成返回 `boolean`（`commit()` 的返回值），写成功才落标记，失败下次复制再来 |
| `readState` 把「读失败」和「还没写过」都返回 `null` | 多进程抢跑时，一次读失败会被当成「没有状态」，随后把另一个进程写好的 `ok:...` 覆盖成「未找到」。诊断页从此一直说没接管，实际上早就挂上了 | 读放在 `writeStateUnlessOk` 内直接 try；读失败就记一句日志并 `return`，这次不写。`readState` 删掉，不再用一个 `null` 表达两种含义 |

新增 `CopyDirectStateWriteTest`（3 条）守：标记在写入成功之后才落、`noteCalled` 的 catch 必须返回 false、读失败必须直接返回且不再有 `readState`。

单测 767 → **770**。

## v1.317 — 「当前进程的 Application」四处反射收成一处

自审这轮查无用代码/重复实现，翻到 hook 包里同一段反射被抄了四份：

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `CopyDirectProbe.context()`、`CopyDirectCue.application()`、`CopyDirectBubble.application()` 各自反射 `ActivityThread.currentApplication()` | 同一件事四份实现，只有探针那份带缓存；哪天有份要加条件（比如判进程），另外几份不会跟着变，行为就悄悄分叉 | 新增 `HookAppContext.current()`，一处反射 + 进程内缓存；三处改为委托 |
| 探针那份独占的 `cachedContext` 字段 | 缓存写在用它的类里，谁想复用都得连字段一起抄 | 缓存收进 `HookAppContext`，调用方只管问一句 |

`HookEntry.cachedContext` 没动：它缓存的是从 `service` 反射出来的 system_server Context，
不是 `currentApplication`，两者来源不同，合并反而会串味。

新增 2 条守卫：`hook` 目录里只允许 `HookAppContext` 出现 `currentApplication`；
探针 / cue / 气泡三处都必须走 `HookAppContext.current()`。

单测 765 → **767**。

## v1.316 — 复制直达：照 HyperEnhance 把三处 hook 补齐，图标改回系统认的资源名

用户要求「看一下我发你的模块，尝试一下完整的移植」。把 HyperEnhance 0.1.71 反编译里的
`dev.isleping.CopyDirectHooks` 逐行对完，我们是**只移植了一半**：它挂三处，我们只有两处，
而且图标那条口径是错的。

| 差异 | 后果 | 这一版 |
|---|---|---|
| 图标写的是自造的 `content://`（`HceFileProvider`），系统要的是自家 drawable **资源名**（`w40.a(包名)` → `app_icon_xxx` / `notification_icon_website`） | 名字对不上，系统取不到图，这条 cue 就不按我们的数据重建气泡 | cue 那条路直接写资源名；`pm4` 那条路改用系统的 `g(Context, int)` 生成它能读的 URI |
| 少第三处 hook：`BubbleView.a(CueData)` | 图标只能落回「网页」地球；HyperEnhance 是在气泡画的那一下把 ImageView 换成目标 App 图标 | 新增 `CopyDirectBubble`，按文案反查包名换图标；决策进程与气泡进程不同，目标额外落一行到 `externalCacheDir` |
| 图标资源名靠硬编码 | 换版本、换 App 就失效 | 反射问系统自己的 `w40.a(包名)`，取不到退回 `notification_icon_website` |

新增 `CopyDirectIcons`（资源名/资源 id 两个口子）与 `CopyDirectBubble`（第三处 hook），
`CopyDirectBridge.Decision` 多带一个 `iconRes`。三处 hook 各自独立 try/catch，
厂商换个类名只坏一处，不影响另外两处。

新增 `CopyDirectPortSourceTest`（5 条）守：图标写资源名不写 URI、资源名向系统要、
handler 走 `g()`、第三处钩子存在且跨进程留痕、三处各自独立开关。

单测 760 → **765**。

## v1.315 — 整包备份补全：删过的云规则名册、已加入的短信包一起带走

用户问「当前备份能不能完整备份下我的所有设置」，核下来 prefs 是全量 dump（44 个设置项自动跟上），
但有两处不在 prefs 也不在规则/分组里的配置被漏了。这一版把整包备份升到 format 4。

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `cloud_ignored.json`（删过的云规则名册）不在备份里 | 换机恢复后点一次「下载全部」，用户亲手删掉的云规则会全部自己长回来，删一次装一次 | 导出加 `ignored` 段；导入整本替换名册 |
| `sms_packs.json`（已加入的短信关键词包账本）不在备份里 | 关键词本身在 prefs 里（有备份），但「这个包加过没」丢了：云短信页全显示「加入」，手动再加会重复塞词 | 导出加 `smsPacks` 段；导入整本替换账本 |
| 授权码默认脱敏 | 「全量」名不副实：换机后邮箱验证码是「未配置」状态，还得回去找授权码 | 导出默认带，导出中心的开关改成「关掉才脱敏」，文案一起改 |
| 老备份（format 3）没有这两段 | 直接按「空段」恢复会把新机上原有名册抹平 | 段缺失一律不动，`ignoredInBackup/smsPacksInBackup` 用 -1 表示「没有这段」 |
| 导入确认弹窗看不出这两段 | 用户不知道自己点下去会恢复什么 | 两段有内容时补一句「另含 N 条删过的云规则、M 份短信包」 |

`CloudIgnoreStore` / `SmsPackStore` 各加 `toJson()` 与 `restore(JSONObject)`，写盘复用原来的原子写。
新增 `BackupCompletenessSourceTest`（8 条）守：格式号、两段导出/导入/预检、段缺失不清空、默认带授权码。

单测 752 → **760**。

导出中心的说明文案（`export_center_summary`）也一并改成「含设置、规则、分组，以及删过的云规则名册和短信包账本」。

## v1.314 — 复制直达：接管点从「上游结账」挪到「气泡真正写的那个包名」

用户给了 LSPosed 导出的日志（`LSPosed_20261220_163641.zip`），这一把把上一轮的判断全翻了：

```
16:31:33 (com.xiaomi.aicr)          module loaded: process=com.xiaomi.aicr
16:31:33 (com.xiaomi.aicr)          copy direct package onPackageReady: com.xiaomi.aicr, installed=true
16:32:08 (com.xiaomi.aicr:aibubble) 同上，installed=true
```

- 模块**早就注入进澎湃 AI 引擎**了，`installed=true` 是钩子成功之后才写的；
- 作用域、`staticScope`、`META-INF/xposed/*` 全都不是问题；
- 那么「气泡没变」只剩一种解释：**挂上的那个方法，系统压根不拿它画气泡**。

顺着 dex 往下挖，`pm4.b(Context, Bundle)` 全包只有一处调用点，在
`se3.a(Context, Bundle)` 里：先从入参 Bundle 取 `type`，再用它去 `handlers` 表里查处理器。
而气泡上的「在 X 中打开」来自另一条路——`z79.f(f5c, Continuation)`：

```
invoke-static {}, Lm82;.d:()Ljava/util/Map;              // 包名 -> App 名
invoke-virtual {v1, v3, v7}, Lf5c;.d:(Lt62;Ljava/lang/Object;)V   // 写 copy_text_jump_app_package
invoke-virtual {v1, v3, v7}, Lf5c;.d:(...)                        // 写 copy_text_jump_app_icon_res
```

包名读的是 `Intention.params["resolvedPackageName"]`，再配 `copy_text_jump_app_name` /
`copy_text_cue_title` / `copy_text_cue_description` 四个键一起喂给气泡。系统自己清单里没有的 App，
`resolvedPackageName` 就退化成兜底包——也就是「获取小米浏览器应用」。

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| 接管点押在 `pm4.b` 上 | 它只是上游结账；气泡最终写哪个包由 cue 决定。押错层就会出现最难查的失败：hook 装上了、日志也有、气泡一动不动 | 新增 `CopyDirectCue`：hook `z79.f`，命中规则后直接把 `copy_text_jump_app_package` / `_name` / `_icon_res` / `cue_title` 改成规则目标 |
| 复制直达链路的日志全是 `Log.i` + 静默 `catch` | 真机上 `logcat -s HyperCopy` 是空的、prefs 写失败不吭声，等于现场全黑 | 统一走 `HookLog.i`（默认日志级别就输出）→ 进 LSPosed 自带日志，用户导出就能看；`snapshot`/`readState`/`writeState`/`noteCalled`/`rewriteRequested` 的异常全部改成 `HookLog.w` 打出来 |
| `HookLog.init` 失败时全静默 | prefs 读不到就退回默认日志级别，调试日志一行不出，「有没有进进程」永远查不出来 | 失败本身写进框架日志（不依赖 prefs） |

`HookLog` 新增 `i()`：`requiredLogLevel(INFO)` 落到 BASIC，默认级别就输出。以前调试信息全是 `d()`，
用户没去设置里开调试就什么都看不到。

单测 751 → 752（新增「气泡目标由 cue 决定，不能只挂 handler」）。

下一轮查「布局逻辑复杂」：`MainStatusCard` 里 `offset(34.dp, 38.dp)` + `size(136.dp)` 那组魔法数字。

## v1.313 — 复制直达：把「系统到底有没有调用我们」变成看得见的一件事

用户装 v1.311 后仍然「不弹岛、气泡照旧」，并给了 App 侧日志。日志把 A 端摘干净了：
`12-20 15:59:56 submit jump notification: target=com.yunget.app alternatives=1` 紧跟
`copy direct mode, leave it to system bubble` —— App 按规矩没发岛，把场面完全交给了系统气泡。
也就是说问题 100% 在 `com.xiaomi.aicr` 那一侧。

顺手把 aicr 4.14.0 整个包（5250 个条目、单个 resources.arsc）扫了一遍文案：
里面有「打开网址」（两处），**没有「打开链接」**。用户看到的那颗气泡写的是「打开链接」，
所以它要么不是 aicr 画的，要么文案来自云端配置（APK 里查不到）。这一条不能靠猜，得让设备自己说。

所以这轮只做一件事：让 aicr 侧把「系统有没有调进来」写出来。

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `copy_direct_state` 只说明「hook 挂上没挂上」，说明不了「系统会不会走这条路」 | 两个失败长得一模一样：没注入（状态空）和注入了但系统从不调用（状态 `ok:pm4`）。后者时诊断页写着「已接管」，用户看到气泡却一动不动，谁也判不出下一步该查什么 | 入口 `b()` 每个进程第一次被调用时，把 `target_code` 和「当前模式是不是复制直达」写进新键 `copy_direct_call`；诊断页「小米复制直达」卡片多一行「系统已经调用过：…」 |

写这条的时候把模式闸门 `if (!requested) return original;` 漏掉了，`不是复制直达模式就不改写系统气泡`
那条守卫当场报红——正是它该干的事。补回去后 751 全绿。

单测 750 → 751（新增「系统有没有调用过入口也要留痕」）。

下一轮查「布局逻辑复杂」：`MainStatusCard` 里 `offset(34.dp, 38.dp)` + `size(136.dp)` 那组
装饰图标的魔法数字，改成按容器高度算比例（上一轮已经动手，改到一半被打断，已回退，重做）。

## v1.312 — 反应慢：系统链接那两份缓存还在用墙钟，时间被回拨就永不过期

上一轮预告的「反应慢」，先把 `createJump` 的查询开销算清楚，结论是不用动：

- 每个**没见过的新链接**：1 次 `queryIntentActivities(url)`（跨进程 IPC），结果进 16 条 LRU × 60s；
- 「哪些是通用浏览器」：60s 一次 `queryIntentActivities(example.com)`，其余全靠缓存；
- 同一条链接反复复制：0 次查询；
- 「规则该不该让给系统链接」那一步（`prefersSystemLink`）和真正建跳转那一步都会调 `createJump`，
  但第二次全命中缓存，不会多打一次 binder。

所以查询次数已经到底了，这轮没有加缓存。真正有问题的是缓存的**时效判定**：

| 问题 | 为什么算问题 | 怎么修 |
|---|---|---|
| `genericWebPackages` / `queryHandlerPackages` 用 `System.currentTimeMillis()` 做 TTL，且写成裸的 `now - stampedAt < TTL` | 墙钟被用户改时间或 NTP 回拨后，`now - stampedAt` 是负数，「负数 < TTL」 恒成立，这份缓存就被钉死在旧值上：新装的 App 永远不被看见、换掉的默认浏览器还往老地方送。项目里 `RuleEngine.isInstalled`、断网等待、监控稳定窗口三处早改成 `elapsedRealtime()` + `withinWindow()`，只有这里漏了 | 两处都换成 `SystemClock.elapsedRealtime()` + `withinWindow(now, stampedAt, TTL)`，和其它缓存同源 |

`withinWindow` 里带了 `now >= then` 前置判断，所以「时间往回跳」时这些缓存会老老实实过期重查，
而不是像裸减法那样把过期当成新鲜。

单测 749 → 750（`MonotonicWaitClockTest` 新增「系统链接缓存用单调时钟」，和既有的断网等待、
监控稳定窗口两条守卫并列）。

下一轮查「布局逻辑复杂」：`MainStatusCard` 里 `offset(34.dp, 38.dp)` + `size(136.dp)` 这组
装饰图标的魔法数字，看能不能换成按容器比例定位。

## v1.311 — 复制直达没生效的两个真原因：作用域从来没下发过；系统认不出时我们直接弃权

真机反馈是「不弹岛了（模式闸门生效），但气泡还是没被改」。这轮把 aicr 4.14.0 和
HyperEnhance 0.1.71 摆在一起对，查出两处硬伤：

**一、`staticScope=false` 让 `scope.list` 成了一纸空文。**
libxposed 的行为是：`staticScope=false` = 作用域由模块运行时自己声明，框架**不会**照
`META-INF/xposed/scope.list` 下发。所以我们那行 `com.xiaomi.aicr` 从写下那天起就没生效过。
系统框架能用，是因为用户在 LSPosed 里手动勾了「系统框架」；澎湃 AI 引擎没人勾，于是模块
一次都没进过那个进程——探针文件不在、`logcat -s HyperCopy` 全空、`copy_direct_state` 里
连 v1.310 新加的「已进入进程…」都没有，三条证据指向同一件事。HyperEnhance 的
module.prop 写的是 `staticScope=true`，它在同一台机器上能改气泡，正好对上。
改成 true，作用域以 `scope.list` 为准（system + com.xiaomi.aicr）。

**二、`target_code != 0` 时我们直接弃权，而这时候气泡其实还在。**
`pm4.b` 返回 `target_code != 0` 只代表「系统内置清单里没有这个 App」，不代表屏幕上没有气泡——
用户看到的就是那颗「打开链接」。以前这里第一行就 `return original`，等于把「系统不认识的
App」全让给了系统。现在改成：规则命中就用 `f()` 造一个成功结果（`f` 本来就是系统成功路径
在用的方法，它给什么系统就收什么），造不出来才放行。规则没命中仍然原样返回，
不会给每条复制都硬塞气泡。

顺带核对清楚的事（都是反编译实证，不是猜）：
- 气泡确实由 aicr 自己画：`com.xiaomi.ai.bubble.core.bubbleview.view.BubbleView`、
  `CueData` 都在 aicr 的 classes3.dex 里，1490 处引用；
- 气泡文案由 `z79.f(f5c, Continuation)` 拼：先从意图参数 `resolvedPackageName` 取包名，
  再用 `m82.d()` 查应用名、`w40.a(pkg)` 查图标资源 `app_icon_<pkg>`，最后写
  `copy_text_jump_app_package` / `_name` / `_icon_res` / `copy_text_cue_title`。
  也就是说**包名才是气泡的源头**，我们改写 `pm4.b` 的返回值就是在改这个源头；
- 用户看到的那颗「打开链接」不在 aicr 的任何资源里（`aapt2 dump resources` 全表搜过，
  只有「打开网址」），所以它确实不是 aicr 画的——但 aicr 认得的那批 App 走的是另一条路，
  两条路互不干扰。

单测 748 → 749（新增「作用域以 scope.list 为准」；「系统没认出文本时不改写」改成
「系统没认出文本时也要能补一个气泡」，并把「规则没命中仍放行」钉进去）。

下一轮查「反应慢」：本轮已把复制链路（broadcast → 解析 → 冒岛）的缓存逐项核过一遍，
下一轮把剩下的 `createJump` 两次 PackageManager 查询开销量化，再决定要不要动。

## v1.310 — 复制直达：先能看见「模块到底进没进 aicr 进程」，再谈接管

上一版留下的两处欠账先还掉：

- `submit()` 尾部那段三段时限搬进 `armLifetime()`。原来三种情况（单候选 5 秒 / 多候选+岛
  8 秒收成小岛再 5 秒 / 多候选+通知 8 秒）混在发通知的流程里，看不出哪段是「配置」哪段是「流程」；
  现在 submit 只保留一条线，时限单独一处。
- `CopyDirectBridge.resolve()` 那个 `runCatching(...).getOrNull()` 改成 try/catch 并真的 `HyperLog` 出来。
  以前规则引擎一旦抛异常（不是「没命中」），这条链路会安静地返回 null，表现就是
  「同一个链接在 App 里能跳、在系统气泡里永远不生效」——而且一点线索都没有。

然后是本轮的正事：**复制直达在真机上没生效，而现有手段查不出卡在哪一步**。
探针文件不存在、`logcat -s HyperCopy` 全空，只能得出「hook 没在 aicr 里跑过」，
再往下就分不清是「模块没被注入」还是「注入时机不对」还是「类没找到」——这三种的处理办法完全不同。

所以这版把「进没进进程」这件事搬进 App 自己的 prefs，不再依赖会被刷掉的 logcat 和
要 root 才能看的 aicr 缓存目录：

- `onModuleLoaded` 里，只要当前进程名是 `com.xiaomi.aicr` 或它的子进程，就往
  `copy_direct_state` 写一句「已进入进程 X，等 hook 挂载」；
- 挂上之后再写成 `ok:<类名>`；已经 `ok` 的不会被「没找到 / 失败」盖掉（子进程后跑不翻结论）；
- `onPackageLoaded` 之外补一次 `onPackageReady`：那一刻 Application 才刚起来，
  有些厂商类要等这时才可达，`install` 幂等，多问一次不会挂两遍；
- 进程名带 `:后缀` 也认作同一个目标——以前是 `equals`，一个冒号就能让整条链路静默失效；
- `b()` 第一次被系统调到时记一行，这是「装上但没生效」和「压根没装上」之间唯一的分界点。

诊断页那张卡现在能直接读出三种结论，不用再敲任何命令：
空 → 模块没进 aicr；「已进入进程…」→ 进了但没挂上；`ok:pm4` → 挂上了。

单测 746 → 748（新增「包加载之外还有一次挂载机会」「进没进 aicr 进程能从 App 侧看见」，
并把「只认目标包」那条改成断言 `isTargetProcess`——旧断言钉的是已被替换的写法）。

下一轮查「反应慢」：沿「复制 → 广播 → 解析 → 冒岛」找固定开销，
重点看 `createJump` 那两次 PackageManager 查询在什么频率上真会打到。

## v1.309 — 权限清单核完没新问题；顺手堵上「切回超级岛还在改系统气泡」

这轮先按预告查「要求多余权限」，逐条对 Manifest 问「哪行代码在用」，**没查出多余项**：

- `INTERNET`、`POST_NOTIFICATIONS`、`RECEIVE_SMS`、`RECEIVE_BOOT_COMPLETED` 各有明确调用方；
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` 是 Shizuku 剪贴板监控那条前台服务的必需项，
  服务确实会 `startForeground(..., FOREGROUND_SERVICE_TYPE_SPECIAL_USE)`；
- `QUERY_ALL_PACKAGES` 挡不住——规则目标可以是任意 App，`<queries>` 写不出「全部」；
- 四个签名级自定权限（清空/同步触发/WRITE_CLIPBOARD/INJECT_TEXT）在发送端和注册端成对出现，
  `CLEAR_CLIPBOARD` 这类不是「声明了没人用」。

所以按规矩不硬凑，接着处理一处已经查实的前后逻辑冲突：

**hook 装进 aicr 进程就常驻，跟 App 侧选了什么模式无关。** 用户从「小米复制直达」切回超级岛之后，
系统气泡照样被改写成规则目标，于是同一个复制动作出现两套 UI：系统气泡说「在 A 中打开」，
我们自己的岛说「在 B 中打开」，两边的 App 还可能不一样。真机上已经能看到症状。

修法是在 `rewrite()` 的最前面加一道闸门 `rewriteRequested(module)`：读 App 写下来的
`jump_notification_mode`（缓存 3 秒，和规则快照同一个节奏，一次复制最多一次跨进程读），
不是 `miui_direct` 就直接 `return original`，一个字都不改。读不到时按「不是」处理——
宁可这次不接管，也不要在用户选了别的模式时抢系统气泡。模式变化时探针记一行，
不变化就闭嘴，免得每次复制都刷。

单测 745 → 746（新增一条源码守卫：闸门必须在、必须读 `KEY_JUMP_NOTIFICATION_MODE`）。

下一轮查「反应慢」：沿着「复制 → 广播 → 解析 → 冒岛」这条链找固定的跨进程/重编译开销，
重点看 `createJump` 的两次 PackageManager 查询在什么频率上真的会打到。
另有两处已知欠账留档：`submit()` 后半段偏长，`CopyDirectBridge.resolve()` 里的嵌套 `runCatching`
会把真实异常吞成「没命中」——这两处要等动 aicr 侧代码时一起收，现在改会盖住正在查的注入问题。

## v1.308 — 「复制之后做什么」收成一个纯函数

这轮查「代码质量低」，只动一处：`submit()` 开头那三段并排的 if。

原来是：`configured == MiuiDirect` 就 return；`postMode == None` 就直接跳；剩下的才发通知。
三条出路夹在一段流程里，加一种模式就得从头读一遍才能确认不会漏；更难看的是上一版才刚从这里
删掉那句 `CopyDirectStatus.isActive()`——「复制直达绝不发通知」这条规矩，居然藏在一个跨进程读写
的条件后面，读不到就降级发岛，真机上直接变成系统气泡和我们自己的岛同时冒出来。

现在压成 `JumpDelivery { Silent, Launch, Notify }` + 纯函数 `jumpDelivery(configured)`：
MiuiDirect → Silent，None → Launch，其余 → Notify。`submit()` 只剩按结果分派，一行一个出口。
`jumpNotificationPostMode` 保持原样——它管的是「真要发的时候按哪个渠道发」，和这里各管一段。

新增 `JumpDeliveryTest` 四条：五档模式各自的去处、以及「静默档不参与算渠道」这条边界
（这两个函数一混，就会退回成刚才那个故障）。

单测 741 → 745（+4，全绿）。

下一轮查「要求多余权限」：对着 Manifest 把声明的权限逐个问「哪行代码在用」，
重点看 `QUERY_ALL_PACKAGES`、`WRITE_SECURE_SETTINGS` 这类当年为了某个功能加的、后来功能换了写法的。
代码质量那摊还有两处留着：`submit()` 整体仍然偏长（后半段的时限/收缩逻辑），
`CopyDirectBridge.resolve()` 里嵌套的 `runCatching` 会把真实异常吞成「没命中」——
等回到这一类时一起收。

## v1.307 — 复制直达：不再双弹、能看见 hook 到底挂没挂

真机反馈三件事：气泡图标没变、超级岛同时冒出来、点了跳的是系统选的 App。这一版先解决
「看得见」和「不打架」两件，图标另算。

**一、选了复制直达就永不发岛。** 以前 `submit()` 里要先问一句 `CopyDirectStatus.isActive()`，
活着才安静、否则降级发岛。这个判断从根上就错：它靠跨进程读一个 prefs 键，读不到等于没装——
而它读不到的场景恰恰最多（作用域没勾、系统换了类名、App 进程连不上 LSPosed 服务）。
结果就是系统气泡和我们的岛同时出现。现在这一档无条件 return，hook 挂了等于「少改一次跳转」，
不该变成两套 UI 打架。`CopyDirectStatus` 保留，只给诊断页看。

**二、hook 每一步都留痕（`CopyDirectProbe`）。** 之前它在 aicr 进程里几乎不说话：常规日志受
设置里的日志级别管，现场基本是关的；状态又只写进跨进程 prefs，写不进去也没人知道。这台机器
实测 `hypercopy_settings.xml` 里根本没有 `copy_direct_state` 这个键，`action_copy_direct_icon`
目录也不存在——但「没装上」和「装上了但写不进 prefs」在外部看是一样的。所以新增探针，两处留痕：
`Log.w`（`logcat -s HyperCopy` 不受日志级别影响）+ aicr 自己的
`externalCacheDir/hypercopy_probe.log`（`/sdcard/Android/data/com.xiaomi.aicr/cache/hypercopy_probe.log`，
有 root 就能 cat，日志缓冲区刷掉了它还在）。埋点覆盖：开始找类 / 没找到 / 已挂上 / 挂失败，
以及每次入口调用（`target_code`、没有 recognitionText、没有规则快照、规则没命中、改写成功）。

**三、诊断页加一行「小米复制直达」。** 直接显示 hook 写回来的原文：`ok:<类名>` 是挂上了，
`未找到 …` / `hook 失败 …` 是没挂上，空则是连状态都没写回来（多半作用域没勾或那个进程没注入）。
这个模式没有自己的通知也没有自己的界面，失败时「一切如常」，不显示就只能靠猜。

单测 739 → 741（`CopyDirectHookSourceTest` 加两条：探针必须留痕、`submit` 里不许再出现
`CopyDirectStatus`）。全绿。

下一轮查「代码质量低」：`PendingJumpCoordinator.submit()` 太长、`postNotification` 的 mode
靠外部重读拼出来、`CopyDirectBridge.resolve()` 的 `runCatching` 嵌套可能吞错。

## v1.306 — 删掉只写不读的「复制直达心跳」

这轮查「无用代码」。上一版预告点的是 `CopyDirectStatus.lastRewrittenAt`——它读 prefs 里一个
时间戳，而那个时间戳是 hook 每次改写成功时写进去的，全项目没有任何地方读它。

代价不只是「多一个方法」：`writeAlive()` 是每次改写成功都跑一次
`getRemotePreferences(...).edit().putLong(...).commit()`。这是跨进程写盘，`commit()` 还是同步落盘。
也就是说每次复制触发的改写，都要为一颗没人看的心跳多付一次同步写。删。

一起删的是整条链：`Config.KEY_COPY_DIRECT_ALIVE`、`CopyDirectHook.writeAlive()` 及其调用、
`CopyDirectStatus.lastRewrittenAt()`。`KEY_COPY_DIRECT_STATE` 留着——它被 `isActive()` 读，
是「hook 活着没有」的唯一判据，降级路径全靠它。

**有意保留**：`Config.KEY_RULES_SNAPSHOT_AT` 同样只写不读，但它只在规则快照内容变化时才写一次
（低频，不是每次复制），而且它是 hook 侧唯一能回答「快照是不是旧的」的东西，下一轮补诊断页就要用它。
留着并在注释里写明用途，好过删掉再加回来。

核过没问题的：`CopyDirectHook` 的 `TARGET_PACKAGE`（`targetPackage()` 用它认包名）、
`MAX_SCAN_NAME_LENGTH` / `SCAN_BUDGET_MILLIS`（dex 扫描的两个上限）、`HANDLER_TAG` 都还有引用；
`CopyDirectBridge.Decision.packageName` 被 `rewrite()` 的 `Log.i("copy direct -> ...")` 用着，
不是纯装饰。

单测 739 → 739（纯删除，没有新增用例；739 全绿）。

下一轮查「代码质量低」：`PendingJumpCoordinator` 里 `submit()` 那几个分支（无候选 / 单候选 /
多候选 / 复制直达）已经长到一屏放不下，`postNotification` 的 mode 参数是靠外部重读拼出来的，
准备看能不能把「谁发通知、发哪种」收成一个返回决策的函数；顺带看 `CopyDirectBridge.resolve()`
里那串 `runCatching` 嵌套有没有把真实错误吞掉。诊断页显示复制直达状态那件事记在待办里，
等轮到「功能欠缺」再做。

## v1.305 — 规则页组间间距回到统一刻度

这轮查「UI 不统一」。上一版预告点的是规则页分组块的裸 `10.dp`（v1.302 就发现、当时故意没动），
以及要不要给「小米复制直达（气泡）」加一句脚注。

`10.dp` 改了：它是规则页里「组」这张卡片的上边距，只在 `groupIndex > 0` 时生效，等于卡片之间的
竖向间隔。全 App 的卡片间隔是 `SpacingMd`(12dp)——首页、记录页、应用列表、云规则页都是它，
诊断页那 4dp 是紧凑流水账、走 `SpacingXs`，不算例外。也就是说只有规则页是 10，从首页滑到规则页
会觉得卡与卡忽然挤了一点。改成 `SpacingMd`，代码注释写明理由。

脚注没加。这个模式的失败态是「退回超级岛」，用户不会卡在「设了但它没反应」上：hook 没挂上时
岛照样弹、点了照样跳，只是走了另一条路。而设置页每个选项都加一句「需先做某前置」，这一张卡
很快就会变成说明书的堆砌。真要提示，更适合放在诊断页（那里已经在显示 hook 装载结果），
留给下一类「功能欠缺」一起做。

新增 `CardGapScaleTest` 两条：规则页组间间隔必须写成 `SpacingMd`（钉住句式，防止又变回裸数字）；
`ui/pages` 下不再出现裸 `10.dp`。737 → 739。

下一轮查「无用代码」：上一版新增的 `CopyDirectStatus.lastRewrittenAt` 目前没有任何调用方
（只写进 prefs，没有读的地方），要么接到诊断页、要么删掉；顺带扫一遍 `CopyDirectHook` 里
为了兜底留下的几个未被引用的常量和 `CopyDirectBridge` 的 `Decision.packageName` 是否真被用到。

## v1.304 — 复制直达与「发通知」两条路径对齐

这轮查「前后逻辑冲突」，看的是上一版新加的 `MiuiDirect` 和既有几处判断有没有互相打架。

一是「半路重发」。`collapseToSmallIsland` 和 `expand` 各自重新读了一次
`readJumpNotificationModeSetting()`：用户在大岛还挂着的时候切到复制直达，之后到点收成小岛、
或者点小岛想展开，拿到的就是 `MiuiDirect` 这个没有渠道的模式——`postNotification` 第一行
`channelId(mode) ?: return` 直接返回，表现成「点了没反应，计时也不重排」，岛就停在那儿直到过期。
现在收成一个纯函数 `jumpNotificationPostMode(configured)`：真要发通知时，复制直达一律按超级岛走，
三处调用（提交、收小岛、展开）共用，不再各写一遍 if。

二是「绕过超级岛限制」开关。它原来只在「跳转提醒=超级岛」或验证码岛开着时出现。可复制直达的
降级路径就是发岛（hook 没挂上时按超级岛发），而系统会拦第三方焦点通知的机器上，那条降级岛一样会被
拦——恰恰是最需要这个开关的时候它被藏起来了。现在复制直达模式也显示它，注释写明理由。

顺带核过：`effectiveJumpNotificationMode` 的降级（非小米机器上 `MiuiDirect → Normal`）与
`jumpNotificationModeLabel` 共用同一张文案表，首页权限卡显示的仍是「普通通知」，没有出现
「设置说直达、首页说岛」这种错位；记录页落库用的是跳转结果与目标包，不落提醒方式，不受影响。

测试：`CopyDirectModeTest` 加两条（发通知时直达按超级岛发、其它模式原样不动）；
`IslandBypassVisibilityTest` 加一条（复制直达模式下开关可见）。734 → 737。

下一轮查「UI 不统一」：`RuleListSections` 分组块间距那个裸 `10.dp` 到底该不该并入
`SpacingMd`（v1.302 留着没动），以及设置页里新出现的「小米复制直达（气泡）」是否需要一句
「需在 LSPosed 里勾选澎湃AI引擎」的脚注。

## v1.303 — 原生「复制直达」：把系统气泡的目标换成规则命中的 App

用户要的是截图里那种效果：复制一条网盘链接，系统自己弹出「在夸克网盘中打开」。
这条路和超级岛完全无关——气泡由 `com.xiaomi.aicr`（澎湃AI引擎）产出，模块只要在那个进程里
把「打开哪个 App」换掉。

先把真实契约摸清（反编译 4.14.0）：处理器类 `pm4` 实现 `w55`，入口是
`Bundle b(Context, Bundle)`，入参 Bundle 的 `in` 是一段 JSON（`{tag, recognitionText}`），
返回 `{target_code, target_out}`；`target_code == 0` 表示系统已经算出一个可用结果。所以接管
不需要改它那 23 个 tag 分支，也不用碰 `wu8` 里那堆图标常量——等 `b()` 跑完，用同类的
`Bundle f(title, desc, iconUri, Intent)` 造一份新的返回即可。

改动：

- `scope.list` 与 `arrays.xml` 同时加上 `com.xiaomi.aicr`。**用户要在 LSPosed 里手动勾选它**，
  模块侧无法代劳；入口 `HookEntry.onPackageLoaded` 只对这一个包生效，其它包一律不管。
- 新增 `CopyDirectHook`：按静态常量 `TAG == GetCopyDirectDataHandler` 认类（先试已知混淆名，
  认不到再限时 3 秒扫短名类并逐个核对 TAG），hook 入口方法。所有失败路径都是「原样放行」：
  系统没认出文本（`target_code != 0`）、快照没同步、规则没命中、改写异常，一律返回原结果，
  绝不凭空造一个气泡。
- 新增 `CopyDirectBridge`：用**同一份** `resolveRuleCandidates` 匹配，避免自己再写一套
  匹配逻辑和 App 侧漂移。标题按系统口径生成「在 X 中打开」，图标不用系统那套只能取自家 drawable
  的 `g()`，改为把目标 App 图标写进它 `externalCacheDir/action_copy_direct_icon/`、再用它自己的
  `HceFileProvider` authority 生成 URI（和系统那条路径完全同构），写不出来就退回系统图标。
- 规则怎么过去：新增 `RuleSnapshotSync`，把启用规则 `rulesToJson` 后写进 hook 侧共享 prefs
  （`KEY_RULES_SNAPSHOT`，内容没变不重写），App 启动与每次规则落盘时同步一次。不让 App 现算
  再递结果，是因为气泡只活几秒、等不起一次冷启动。
- 新模式 `MiuiDirect`（存值 `miui_direct`），设置页在支持超级岛的机器上出现「小米复制直达（气泡）」。
  非小米机器由 `effectiveJumpNotificationMode` 降级成普通通知，避免「选了之后复制完一片安静」。
- 降级兜底：进入这个模式后模块自己一条通知都不发，所以 `PendingJumpCoordinator` 先读 hook 写回的
  状态（`KEY_COPY_DIRECT_STATE`，形如 `ok:<类名>`），没挂着就当场按超级岛发，不会因为用户漏勾
  一个作用域而彻底静默。渠道表里这个模式没有渠道（气泡归系统）。

测试：新增 `CopyDirectModeTest`（4 条：存值读回、与超级岛/普通不同值、不支持机型降级、支持机型保持）；
新增 `CopyDirectHookSourceTest`（7 条源文件守卫：作用域含 aicr、入口只认目标包、`target_code != 0`
不改写、异常原样放行、走同一份规则引擎、图标目录与 authority、hook 侧不读规则文件）。
顺手更新两处守门测试：作用域从「只有 system」改成「必须同时含 system 与 aicr」且不再出现 android；
渠道测试改为「不提醒与复制直达都没有渠道」。722 → 734。

**还没验证的**：真机效果（需要用户在 LSPosed 里勾上澎湃AI引擎并重启）。5.0 之后的版本若改了
处理器类结构，`install` 会在 prefs 里写明 `未找到 ...` 或 `hook 失败: ...`，届时看诊断页即可。

下一轮查「前后逻辑冲突」：设置页这个新模式与「绕过超级岛限制」开关的联动（目前那个开关只认
超级岛与验证码岛）、记录页里这个模式的落库文案，以及 `effectiveJumpNotificationMode` 的降级
在首页权限卡上的显示是否一致。

## v1.302 — 规则行引导线的几何收成四个具名常量

这轮查「布局逻辑复杂」。上一版预告点的是 `RuleRows` 引导线里那串裸数字、`RuleListSections`
的分组块间距 10dp，以及 v1.294 把 `navigationBarsPadding()` 挂在传给 content 的 Modifier 上
是否仍只落在滚动容器。

`navigationBarsPadding()` 那一条核过是干净的：全仓只有 `SecondaryPageScaffold` 一处调用，
九个二级页拿到的 Modifier 都交给 `LazyColumn` 或滚动 `Column`（`RuleEditorPage`、
`SystemLinkAppDetailPage` 走 `.then(scrollModifier)`），没有挂到不可滚动的 `Box` 上。

真正改的是引导线。`RuleTocRow` 的 `drawBehind` 里原本是 `5.dp`、`8.dp`、`2.dp`、`1.dp`、
`size.height - 16.dp` 五个裸数字，彼此有依赖却看不出关系：线要画在「上一级缩进起点右移
5dp」，宽度 2dp，上下各让 8dp（所以高度减的是 16），圆角 1dp。改缩进步长 `TocRowIndentStep`
时很容易只改一处，线就跑到文字左边或者压到行外。现在收成 `TocGuideInset`、`TocGuideWidth`、
`TocGuideCorner`、`TocGuideVerticalInset` 四个常量，KDoc 写明「四个要一起动」以及上下留白
为什么是两倍。绘制结果与改前逐像素一致。

分组块那 10dp 没动：它既不是 `SpacingSm` 也不是 `SpacingMd`，但改成 12dp 会实打实改变观感，
不在「顺手」的范围内，留给 UI 统一那类再定。

新增 `RuleGuideGeometryTest` 两条：四个常量在位；`drawBehind` 块里不再出现裸 dp 数字。

下一轮查「功能欠缺」：网盘分享链接的深链解析（百度 `surl` 提取、123 网盘 scheme 改写、蓝奏域名族）
目前规则库里一条都没有；另外邮件验证码的「复制到剪贴板 / 自动填入」两个开关与短信侧共用同一个
prefs 键，脚注里没说清。

## v1.301 — 上岛文字先清洗；岛参数补息屏标题与 3072 字节守卫

对照 HyperEnhance（另一个 HyperOS 超级岛模块）的做法，先把岛这一层能独立验证的部分收紧。

岛上的文字原来是原样拼进 `miui.focus.param` 的。规则名、跳转标题都是用户自己编辑的，
粘贴进来一段带换行、制表、零宽字符或 `\u202E` 方向覆盖符的文本，岛就会按字面排成两行、
宽度错位、甚至整段反着显示。新增 `island/IslandText`：空白折成一个半角空格并去首尾，
控制字符、孤立代理项、方向控制符、零宽空格/BOM 一律剔除，按**码点**截断（emoji 不会被
切成半个）。`MiuiIslandParam` 的六个文案字段全部先过它，标题 20 码点、正文 90 码点。

参数整体加 3072 字节上限：系统对超限的 `miui.focus.param` 是整段丢弃，通知还在、岛没了，
看起来像模块坏了。超限时把三处正文压到 12 码点重拼一次，并记一条日志。

顺带补 `aodTitle`（息屏那行字），取应用名，不再让系统拿整段正文去凑。

`MiuiDevice.supportsFocusNotification()` 改成先读系统属性 `persist.sys.feature.island`——
这台机器到底带不带超级岛，系统自己最清楚；读不到或不认识才回到原来的厂商/MIUI 版本判断。
同一个版本号的机型出厂没带这个特性的情况存在，只看厂商名会误判成「支持」。

新增 `IslandTextTest` 六条、`IslandParamHardeningTest` 三条（`org.json` 在单测里是桩，
参数本身只能守源文件）。

## v1.300 — 时间格式化器按「格式 @ 语言」缓存，不再每行都重建

这轮按顺序查「要求多余权限」：源码清单 7 条系统权限、4 条 signature 自定义权限一条没动，
重跑了 `:app:processDebugMainManifest` 看合并清单，仍是 11 条源码权限 + androidx 的
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` + Shizuku 的 `API_V23`，`ACCESS_NETWORK_STATE` 依旧被
`tools:node="remove"` 压住，没有新依赖带进新权限。这一类连着查了五轮都干净，本轮无新问题，顺延看「反应慢」。

反应慢这边看的是记录页滚动：`AppTimeText` 是界面时间格式化的唯一出口，但它每次都
`SimpleDateFormat(pattern, Locale.getDefault())` 新建一个再格式化。构造 `SimpleDateFormat` 要解析一遍
pattern、再按当前语言建一份符号表，比真正格式化这一下贵得多；记录页最多 100 行，滚动时每绑一行就要
格式化一次时间，这份构造纯属重复劳动。

改成按线程一份 `pattern@语言` 的缓存（`ThreadLocal` + `getOrPut`）。`SimpleDateFormat` 本身不能跨线程共用，
`format` 会动它内部的 `Calendar`，所以缓存必须按线程分；键里带上语言标记，系统语言变了会重建，不会拿旧语言的
符号表继续显示。四种格式的函数签名和输出形状都没动。

新增 `AppTimeTextCacheTest` 三条：四种格式的输出形状不变；换系统语言后仍能正常出结果；源文件里
`SimpleDateFormat(` 只剩缓存工厂一处新建、键里确实带 `toLanguageTag()`。
（第一条断言一开始跑红：`SimpleDateFormat(` 在文件头的注释里也出现了一次，改成剔掉注释行再数。）

## v1.299 — 「进程退出了没」这个探针收成一个口子

这轮查「代码质量低」，看的是 xmsf 临时断网那段（`MiuiXmsfNetworkBlocker`）。

`Process.exitValue()` 在进程还活着时抛 `IllegalThreadStateException`，代码里就拿这点当探针。问题是
同一个问题问了三遍、还一正一反：收尾里写 `runCatching { process.exitValue(); false }.getOrDefault(true)`
（抛了 = 还活着），等就绪里写 `runCatching { process.exitValue(); true }.getOrDefault(false)`
（抛了 = 还没退出），等退出里又是后一种写法。

读的时候得先在脑子里替它取反：`getOrDefault(true)` 到底是「默认认为成功」还是「默认认为还在跑」？
收尾那行尤其像写反了——看起来像「异常就当它活着、强杀」，其实是唯一正确的行为。这种「异常当布尔」
加上两套极性的写法，是那种改一下就会悄悄改错的代码。

改法是抽一个私有 `hasExited(process)`（`runCatching { exitValue(); true }.getOrDefault(false)`，KDoc 里
把异常当探针这件事写明），三处统一问「退出了没」：收尾 `if (!hasExited(process))`、等就绪
`if (hasExited(process)) return false`、等退出 `if (hasExited(process)) return true`。行为一字未改，
取退出码那行（`getOrDefault(-1)`）保留原样。

新增 `ProcessExitProbeTest` 两条：`hasExited` 只有一份声明且读的是 `exitValue()`、代码里不再出现
`getOrDefault(true)` 这种取反写法；三处判断都走 `hasExited(process)`，`process.exitValue()` 全文件
只剩探针和取退出码两处。

## v1.298 — 拖拽位移的公式收起一份，顺手删掉只有单测在调的 `offsetFor`

这轮查「无用代码」。常规扫法（顶层函数、`const`、形参、字符串、资源、枚举值）这轮都没捞出东西，
扫到「只被测试引用」的那一类时露出一处：`RuleDragState.offsetFor`。生产代码里没人调它——
列表渲染走的是 `RuleListSections.ruleCardItems`，那里自己写了一遍
`if (draggingRuleId == rule.id) dragTotalOffsetY - dragMovedPx else 0f`，
和 `offsetFor` 的函数体一字不差。

这比「一行没人用的代码」更麻烦：单测测的是 `offsetFor`，真机跑的是页面里那一份。哪天公式要改
（比如加上卡片间距的一半做吸附），改页面那行、单测照样绿——测的不是在跑的代码。

改法是把公式提到顶层 `dragOffsetY(draggingRuleId, ruleId, totalOffsetY, movedPx)`，页面那行改成调它，
`RuleDragState.offsetFor` 直接删。`RuleDragStateTest` 的九处断言改走同一个函数（`offsetOf` 私有小帮手），
断言值一位没动。

新增 `DragOffsetSingleSourceTest` 三条：`RuleDragState` 里不许再出现 `fun offsetFor(`；页面那行必须调
共享的 `dragOffsetY(`、不许内联减法；主源码里 `dragTotalOffsetY - dragMovedPx` 出现次数必须是 0。
`DragStepPerItemTest` 里那条「拖拽位移要减掉已让位卡片的总高」也从「有没有内联减法」改成
「是不是调了共享函数」。

## v1.297 — 取码进度卡里「结论时间」那行回到文字列上

这轮查「UI 不统一」，从邮箱详情页的行对齐开始。

一张卡里，带图标的行标题从卡片左边 54dp 起（32dp 图标槽 + 8dp），不带图标就从 14dp 起。
进度卡里四行有图标，「结论时间」那行没有——它只是接着上一行补充一句「这个结论是几点下的」。
上一轮把它判成「续行，可接受」，可实际排出来是：同一张卡里三行文字左边缘在一条竖线上，
中间那一行整块往左顶了 40dp，看起来像另一张卡的行塞了进来。

它确实不该配图标：给它一个时钟或计时器，跟上面那行的状态、下面那行的「下一轮检查」抢意思，
反而更乱。所以做法是只占位置不画图标——新增 `SettingsIconGap`（32dp 的 `Spacer`，宽度直接引用
`SettingsIconSlotWidth`，跟真图标槽同一份定义），续行拿它当 `leading` 传进去，文字就回到同一列。

新增 `MailStatusRowAlignTest` 三条：占位只占宽度不画图标（且宽度来源是那个常量）；「结论时间」
这行确实传了 `SettingsIconGap`；进度卡里每一条 `SettingsRow` 都得有图标或占位，下次再加行不会
又漏出一个左移的。顺手把 `MailCardTextTest` 里按第一个 `}` 切块的写法改掉——占位那行自带一对
大括号（lambda），会被当成行尾，切出来的块里只剩半行参数。

## v1.296 — 总开关关着时 QQ 邮箱卡头不再说「已接入」

这轮查「前后逻辑冲突」，盯的是邮箱页同一屏上的几种状态是不是同一个口径。

页面最上面那张卡（总开关）写着「邮箱验证码：已关闭」，往下第三张卡（QQ 邮箱）的卡头却还是
「已接入」——v1.276 那次只让它跟着「配置通不通」走（`qqMailConnected`：通知使用权 + 邮件通知
没被关，或 IMAP 地址授权码齐），没看总开关。关着的时候整条链路都不跑：通知监听在第一行就 return，
闹钟也早就撤了，这一行仍然亮着绿色的「已接入」，一屏两句话说两件事，用户不知道该信哪个。

这一行本来就是整张卡的状态汇总位（当年把它从写死的「已接入」改成按配置判断，就是同一个理由），
所以三态化：总开关关着 → 「已暂停」；开着且配置通 → 「已接入」；开着但没配通 → 「未完成」。
配色跟着一起改——绿色只留给「配通了并且在跑」，暂停时配置再齐也只是橙色。

新增 `MailQqPausedStateTest` 三条：形参在、三态各接一边且「已暂停」排在「已接入」之前
（否则关着也会先命中已接入）；配色要同时满足总开关开着且 connected；调用点显式把
`info.enabled` 传进去、两条语言都有「已暂停」这条文案。

## v1.295 — 「其他邮箱」三行说清没授权时一条也收不到

这轮查「功能欠缺」，接上一轮预告的第一条：`MailOthersCard`。

网易、Gmail、Outlook 这三家只走通知监听这条路，没有 IMAP 兜底——或者更准确地说，IMAP 那条路
只给 QQ 邮箱做过，别的邮箱得靠自己的通知。可这三行的摘要一直写死一句「走同一条通知监听，
不用另外填账号」：通知使用权没给的时候，监听根本收不到任何通知，这三家一条码也取不到，而摘要
还在替它们打保票。用户从这一页读完往上一翻，QQ 那张卡明明写着「未授权，授权之前读不到任何
邮件通知」，同一屏两句话互相打脸。

改法是让这三行跟着通知使用权改口：给过了还是原来那句，没给就换成「通知使用权还没给，这三家
现在一条也收不到」。状态从 `readMailCodeInfo` 现成读到的 `notificationGranted` 传进去，
不额外查系统。

新增 `MailOthersAccessSummaryTest` 三条：形参在、两种文案各接一边；调用点必须把
`info.notificationGranted` 显式传进来（不许默认 true）；两条新文案中英文都在、后果说清楚、
英文串里没有裸单引号。

## v1.294 — 九个二级页不再把最后一行压在导航条底下

这轮查「布局逻辑复杂」。上一轮把日志级别同步挪走之后，页面布局这块还剩一个两套写法的问题：
底部安全区。

tab 页那层 `AppScreen` 是 `Scaffold(contentWindowInsets = WindowInsets.navigationBars)`，
整块内容先按导航栏让开，列表再叠一层 `DockInset`。而二级页这套 `SecondaryPageScaffold` 只吃
`WindowInsets.statusBars`，底部就让不出来；六个二级页各写一句 `calculateBottomPadding() + 16.dp`，
另两个（规则编辑、App 链接详情）干脆只用 `Modifier.padding(paddingValues)`，底部同样没有让位。

targetSdk 已是 36，Android 15 起窗口被强制边到边、`fitsSystemWindows` 不再生效，所以这里的
「没让位」是真露在导航栏底下：三键导航时导航条高 48dp，最后一行只离屏幕底 16dp，剩下 32dp
被压在导航条后面，列表滚到底也翻不出来。手势导航只是把症状藏住了（触控条区域小）。

改法是把让位收进脚手架本身：交给 content 的那个 Modifier 变成
`nestedScroll(...)` + `navigationBarsPadding()`，页面照原样挂在根容器上就一起生效，
不用九个页面各记一遍，也不用再动各页那 16dp 的留白。

新增 `SecondaryPageNavBarInsetTest` 两条：脚手架交出去的 Modifier 必须带
`navigationBarsPadding()` 且排在 `nestedScroll` 之后（否则滚动事件收不到）；全仓只许这一处
出现这个调用，页面自己再加一层就会变红。

## v1.293 — 拨日志级别那一下不再等跨进程写盘

这轮先按顺序查「要求多余权限」，第五遍复核没有新发现（7 条系统权限、4 条自定义权限的调用点
全在，本轮改动也没引进任何新权限），按规矩顺延到「反应慢」。

找到的是 `SettingsRepository.persistLogLevel`：它写本地 prefs、刷新内存级别之后，紧接着同步调
`syncLogLevelToLsposed`。那里面是 `getRemotePreferences` + `commit` 两次跨进程 binder——而
这个方法就挂在设置页「日志级别」开关的 `onCheckedChange` 里，跑在主线程上。LSPosed 的 remote prefs
是跨进程的，卡几十毫秒很常见，用户看到的就是拨一下开关顿一下。

同步给 hook 侧本来没有时效要求（它只要在下一次打日志前写到就够了），所以整段丢到 `AppIoScope`
上跑。顺手加了一把 `Mutex`：挪走之后连点两次开关会并发写同一份 remote prefs，后发的那次如果先落，
hook 就停在旧级别上——串行一下，写入顺序跟用户操作顺序一致。

新增 `LogLevelSyncTest` 两条：`persistLogLevel` 里第一次出现 `syncLogLevelToLsposed(` 必须在
`AppIoScope.launch` 之后；推送要带 `withLock`。

## v1.292 — 后台顺手活儿抛异常不再把整个 App 带走

这轮查「代码质量低」，盯的是异常与失败路径有没有被处理成「本该如此」。找到的是
`data/AppIoScope.kt`：它的 KDoc 写着「改成协程后可以用 runCatching/CoroutineExceptionHandler
统一接住」，但实际声明里只有 `SupervisorJob() + Dispatchers.IO`，一个异常处理器都没装。

后果不是纸面问题。这个 scope 上挂的都是「发出去就不管」的活儿：

- `ClipboardTextHandler` 里的重定向解析（`OneRedirectResolver.resolve` → `rule.parseIntent`）；
- `PendingJumpCoordinator` 的「目标接不了链接，只拉起 App」；
- `App` 启动时的 `TriggerIndexSync.sync`、`RuleEditorPage` 的试跳转；
- `MailCodePollReceiver` 收到闹钟后的 `MailCodePoller.pollNow`。

它们没有 `await`、没有外层 catch。协程里漏出来的异常会交给线程的
`setDefaultUncaughtExceptionHandler`，而 Android 对任何线程都是同一套处理——直接
`FATAL EXCEPTION` 杀进程。也就是说某条跳转顺手路径上抛一次，用户眼前正在用的界面就闪退，
而这类失败本来就只该「少一个功能」。

修法是给这个 scope 的上下文补上 `CoroutineExceptionHandler`：记一条 `W` 级日志（默认日志级别
就放行，导出日志里能看到），`CancellationException` 不算失败、不记。不吞掉也不重抛——这些活儿
没人等结果，抛上去只有闪退一个结局。

新增 `AppIoScopeHandlerTest` 三条，守住「上下文里真的装了处理器」「处理器里真的记日志」
「取消不算失败」。

## v1.291 — 删掉「按分组整组换包名」这条永远走不通的路

这轮查「无用代码」，重点看历史上分几次拆出来的状态持有者有没有留下断线。找出的是规则页
弹窗状态里一个字段：

- `RuleListDialogState.pickingGroupId` 只有两个写入点，都在写 `null`——`openPackagePicker()`
  里清一次、`dismissPackagePicker()` 里再清一次，没有任何入口能把它设成某个分组 id；
- 于是 `RuleListDialogsHost` 里 `val groupId = state.pickingGroupId` 恒为 null，
  `onPackageReplaced(groupId, …)` 传出去的第一个实参永远是 null；
- 再往下，`if (groupId != null) repository.replacePackageByGroup(...)` 这个分支永远进不去，
  而它是 `RuleRepository.replacePackageByGroup` 唯一的调用方——整条「按分组整组换包名」
  的路从来没被走过（换包名实际一直是走 `replaceTargetPackage(ids, …)`）。

留着它的代价是误导读代码的人：会以为弹窗里存在「改某个分组的跳转应用」这个能力，进而找不到
入口在哪。删法连着四处一起收：字段本身、`onPackageReplaced` 的 `groupId` 形参、
`RulesPageDialogHosts` 里那个空分支、以及 `RuleRepository.replacePackageByGroup`。

`DeadCodeGuardTest` 加了一条守住：`pickingGroupId`（定义与读取）、`replacePackageByGroup`
都不许再出现。

## v1.290 — 顶部两张开关卡换上图标，标题回到同一条竖线

这轮查「UI 不统一」，看的是邮箱详情页里各行的文字竖线。

`SettingsRow` 给图标留了 32dp 的槽、再加 8dp 间距，所以带图标行的标题从卡片左边缘 54dp 起；
不带图标的行只有 14dp 的卡片内边距。这一页的 QQ 卡、取码进度卡、自定义客户端卡都是带图标的多行卡，
偏偏最上面那两张单开关卡（总开关、图片码识别）用的是不带图标的 `SwitchRow`：

- 一屏之内出现两条文字竖线，标题列在第二张卡下面突然往右跳 40dp；
- 这两张卡是这一页最先看到、也最常点的东西，跳一下尤其显眼；
- 上一版（v1.288）刚把图片码开关独立成卡，等于把这个现象从「夹在 QQ 卡最后一行」变成了
  「页面最上面连续两张缩进不一样的卡」。

改法：两张卡都换成带图标的 `SwitchAction`——总开关用 `MiuixIcons.Email`，图片码用
`MiuixIcons.Scan`（正是它 v1.288 之前那一行用的图标，不算新引入）。`SwitchRow` 留给「卡片内部的
二级开关」那种场合（导出中心、系统链接开关），这一页不再用它。

新增 `MailPageIconColumnTest` 两条：这一页不许再出现不带图标的 `SwitchRow(`；`MailSwitchCard`
和 `MailOcrCard` 都必须走 `SwitchAction` 且真的传了 `icon =`。原 `MailOcrPlacementTest` 里那条
「用统一开关行」的断言同步改成 `SwitchAction`。

## v1.289 — 页脚不再承诺「每 15 分钟查一次」

这轮查「前后逻辑冲突」，盯的是界面怎么描述后台行为。邮箱页脚那句「IMAP 只在通知取不到时兜底，
每 15 分钟查一次，亮屏和回到 App 时补查」是 v1.84 最早那一版节奏留下的说法——可
`MailPollPolicy` 早就不是固定 15 分钟了：

- 白天确实是 15 分钟起，但连着 3 轮没收到新邮件就翻倍退避，最多退到 1 小时；
- 夜里（23 点到次日 7 点）直接按小时；
- 亮屏和回到 App 的补查也不是每次必跑，冷却时间随空查轮数从 2 分钟涨到 15 分钟。

也就是说，用户照页脚掐表等码，等了二十分钟没动静就会以为功能坏了，而它其实是按设计退避了。
页脚讲的是「它会多久查一次」，这一句错了，后面「授权码只存在本机」那些对的话也跟着不可信。

改法是让页脚说真话，不报具体秒表：

- 中文：「…IMAP 只在通知取不到时兜底，白天 15 分钟一轮，连着几轮没收到新邮件就慢慢放到
  1 小时；夜里按小时；亮屏和回到 App 时补查。…」
- 英文同步改成 `15 minutes apart during the day, easing to an hour when the inbox stays
  quiet, hourly overnight`。

新增 `MailFootnoteCadenceTest` 两条：中英两边都不许再出现「每 15 分钟」/`every 15 minutes`
这种绝对说法；得有夜间按小时、空收放慢两档；顺带守一下英文串不许有裸单引号。

## v1.288 — 图片码开关挪出 QQ 邮箱那张卡

这轮查「功能欠缺」。顺手核的是邮箱链路里「功能明明有、用户却够不着」的地方，找着了
「识别图片验证码」这个开关：

- 它排在 QQ 邮箱那张卡的最后一行，所以整张卡归在「QQ 邮箱」这个分组标题下面；
- 它紧上一行的注释还写着「图片码只走 IMAP 这条路：通知里没有图片可认」——但这句是错的，
  通知监听那条路（`MailCodeNotificationListener.tryImageThenPoll`）明确会去读通知里的
  `EXTRA_PICTURE` / `android.bigPicture` 再跑 OCR；IMAP 收的图片邮件只是另一条来源。

后果是实打实的：只靠通知监听、没配 IMAP 的用户（网易、Gmail、Outlook 都是这一档）打开这一
页，会觉得这个开关属于 QQ 那一组、跟自己无关，于是通知里那张带码的图永远认不出来——而它本来
正是给这批人准备的。

改法：开关从 `MailQqCard` 里摘出来，单独成一张 `MailOcrCard`，位置在总开关下面、QQ 分组之前；
`MailQqCard` 相应去掉 `ocrEnabled` / `onToggleOcr` 两个形参，那条错注释一并删掉。文案没动，仍然
用原来的标题和说明——错的从来不是文案，是它站的位置。

新增 `MailOcrPlacementTest` 三条：QQ 卡里不许再出现图片码那一行与那两个形参；`MailOcrCard` 必须
用统一的开关行、文案走资源；页面上这张卡只有一处、且排在 QQ 分组之前、开关改动仍然落盘。

## v1.287 — 云规则出错时那张卡不再比列表低一截

这轮查「布局逻辑复杂」。云规则分区里有三种内容：加载中、出错、列表。三者都是同一个 Column
里的子内容，顶栏先把 `topContentPadding` 用掉了，子内容只该再留常规间距——列表那支写的是
`top = SpacingXs`，出错那支却是 `top = topContentPadding + 4.dp`，等于把这份内边距又加了一遍：

- 单独打开云规则页（`PagePadding` = 12dp）时，错误卡比列表低 12dp；
- 嵌在规则页里（调用方传 4dp）时低 4dp，同一屏上下切一下就跳一下；
- 这个参数名叫 `topContentPadding`，看着像是「得传」，其实传了就错，属于把内边距语义
  摊在三处各写一遍。

改法：`CloudRulesError` 去掉 `topContentPadding` 形参，顶部间距跟列表那支一样用 `SpacingXs`，
调用点同步去掉那个实参。`bottomContentPadding` 保留——列表也用它，那是页面底部的安全区，
不是顶栏吃掉的量。

新增 `CloudErrorPaddingTest` 两条：错误态函数体里不许再出现 `topContentPadding`、顶部间距
必须是 `SpacingXs`；以及列表那支仍是 `SpacingXs`（两处必须同一个值，否则对齐失去基准）。

## v1.286 — 「目标 App 没装」这条说明别把每次复制拖慢

这轮先查「要求多余权限」第四遍，没有新发现：源码清单 11 条权限各自都有真实调用点，
v1.281 在详情页新加的开关只是走已有的 `POST_NOTIFICATIONS` 申请（`notificationPermissionNeeded`
先判后申），没有带出新的权限；`QUERY_ALL_PACKAGES` 这一轮把 18 处包管理器查询逐个过了一遍，
全都指向任意包名（规则目标、邮件附加包名、诊断「装没装」、图标与名称），没有一处能换成
「只查桌面应用」的窄查询。既然这一类没有新东西，按八类顺序接「反应慢」。

`firstMissingTargetMatch` 是「候选为空、输入又像链接」时补的那条「目标 App 没装」说明，
以前它先问「这个包装了没有」、再算正则：

- 规则库里带包名的规则八九十条，一条都不匹配也照样挨个问 PackageManager；
- `isInstalled` 虽有 60 秒缓存，缓存一过期，一次复制就要跨进程问几十次，
  而这条路径产出只是一句说明，最不该慢在这里。

顺序换成「内存里的正则先过，命中了才问装没装」，和 `resolveRuleCandidates` 里
`matches → isInstalled` 的顺序一致。判定条件没变（两个条件都要成立），只是把便宜的放前面。

`RuleMissingTargetOrderTest` 一条源文件守卫：切出这个函数体、剔掉注释行后，
`compiled.matches(text)` 必须出现在 `isInstalled(` 之前。

## v1.285 — 「立即检查」的两条失败路径不再装作跑完了

这轮查「代码质量低」。上一版给手动检查补了异常日志，但界面这一头仍然是糊的：

- 收信真抛了异常时走的是 `getOrDefault(MailPollResult.Ran)`——把「压根没跑」当成
  「跑完了」。页面跟着刷新，读到的还是上一轮的状态和上次检查时间，用户看到的是转个圈、
  一切照旧，和「跑完但没新码」一模一样，日志却只有会看 logcat 的人才知道。
- 撞上正在跑的那一轮时最多等 15 秒；等满 15 秒还没收工，这一支以前一路静默，
  同样是一次「点了没反应」。

改法：`getOrDefault(Ran)` 换 `getOrNull()`（null = 抛了），等完再看一次 `isBusy` 判断
是不是等超时了；两者都交给新的 `manualCheckNoteRes(result, stillRunning)` 决定要不要在
那一行补话，`checkSkippedNoteRes` 继续只管「开关关着 / 账号没配齐」两种。

新增两条文案（中英同步）：`mail_code_check_failed`「检查没跑起来，原因已记进日志」、
`mail_code_check_still_running`「上一轮还在收信，稍后再看」。

`MailCheckSkippedNoteTest` 加两条：四种结局的提示映射（含「在跑但等到了」不补话），
以及页面上不许再出现 `getOrDefault(MailPollResult.Ran)` 这种写法、提示必须走 `manualCheckNoteRes`。

## v1.284 — 三个没人读的形参

这轮查「无用代码」。`mail/`、`mailcode/` 两个域这轮先扫了一遍：零引用符号 0、死形参 0、
未引用字符串 0（`app_name`/`xposed_description` 在清单里用），前几轮动过的地方没有留下尸体。
把扫描放宽到全仓，找出三个同一个毛病的形参：调用方认真填了值，函数体里一次都没读，
编译器又不会为此报警。

- `HeadlessWebViewResolver.Preload.continueLaunch(context: Context, …)`：`Preload` 自己就
  持有 `context`（`launchResolved` 用的就是它），这个同名形参在函数体里没出现过一次。
  删掉，调用点改成具名传参。
- `RulesPageTopBars(rules: List<RuleConfig>, …)`：这一层只有排序/批量浮动条和分类胶囊，
  规则列表只在形参里出现过；调用点那行 `rules = rules` 一起删。
- `AppScreen(onColorModeChange: …)`：主题早在独立页面（`ThemeSettingsActivity`）里改，
  这个回调从抽 `AppScreen` 起就没被调过，`MainActivity` 还一直传着它。

`DeadCodeGuardTest` 加一条，三个签名一起守。

## v1.283 — 设置列表那行摘要不再替别的邮箱下结论

这轮查「UI 不统一」。邮箱验证码的摘要行写着「已开启 · QQ 邮箱已接入，其余邮箱待开发」，
而 v1.276 已经确认网易、Gmail、Outlook 的通知本来就能被同一条通知监听接到，详情页那行也
改成了「走同一条通知监听，不用另外填账号」。同一件事在两个页面说成两种状态：列表说还在
开发，详情页说已经能用。

「QQ 邮箱已接入」这半句也是替用户下结论：设置列表读不到通知使用权和 AppOps，用户还没填
地址授权码、或 QQ 邮箱自己的通知被关掉时，这半句就是假的；而详情页那张卡是算过一遍才写
「已接入」的。摘要现在只说开关本身在做什么，和关闭时那条一个句式：

- 已开启 · 从邮件通知和收件箱里取验证码
- 已关闭。开启后从邮件通知和收件箱里取验证码

`MailSettingsSummaryTest` 三条：开启时那条不再出现「待开发」/「in progress」、不再替用户
断言「已接入」/「supported」、开与关两条讲的是同一件事（从哪取码）。

## v1.282 — 详情页关掉开关后，设置列表那张卡跟着变

这轮查「前后逻辑冲突」。上一版把总开关也放进了详情页，等于同一条键有了两个写入口：
设置列表那张卡、详情页顶上那张卡。设置页的开关状态来自 `AppSettingsState`，它只在构造时
和整包导入之后重读一遍；详情页是另一个 Activity，改的是同一份 prefs。于是从详情页把开关
关掉、退回主界面，列表那张卡还亮着、摘要还写「已开启」，两个页面各说一套。

主界面 resume 时补读这一条：`AppSettingsState.syncMailCodeEnabled()` 只读 `mail_code_enabled`
一个键，不动其余二十来项。不整体 `reload()` 是因为这条路上别的东西没被改过，没必要顺手把
所有开关重读一遍。首页那两行提醒本来就按 `mailCodeEnabled` 过滤，且首页自己有 resume 刷新，
不受影响。

`MailSwitchSyncTest` 三条：这个入口只读一条键且写回同一个状态、resume 分支确实调了它、
详情页确实还是另一个写入口（哪天不是了，这段同步就可以删）。

## v1.281 — 邮箱验证码详情页补上总开关

这轮查「功能欠缺」。详情页原来只讲「配置齐不齐」：QQ 邮箱卡按「通知使用权 + 通知没被关」
或「地址 + 授权码」判一条通道通不通，通了就写「已接入」；至于功能到底在不在跑，只有「下一轮
检查」那行小字里藏一句「关着的时候不会自动检查」。而总开关在上一层设置页的卡片里，点位不是
总在这条路上——从首页「授权码失效」那条提醒点进来，直接落在这个详情页，页面上没有任何入口
能把功能打开。更别扭的是「立即检查」没跑起来时的提示写着「先在上面打开」，这一页上并没有
「上面」。

现在页面第一张卡就是总开关（复用设置页那套开关行），开关关着时一行字说清「通知监听和定时
收信都没在跑，下面只是配置情况」；打开时顺手要一次通知权限（这条功能的出口就是通知和超级岛）。

两处的「写盘 + 排/撤闹钟」抽成 `mail/MailCodeSwitch.kt` 里的 `setMailCodeEnabled`：关掉直接
`cancel`、打开清退避，设置页与详情页都只调这一个函数，不要再各写一遍。通知权限仍留在各自的
入口里申请（一个是 composable、一个是 Activity，launcher 不同）。

`MailCodeSwitchTest` 三条：副作用只在那个函数里、两处入口都调它且不再直接碰 `MailCodePoller`
的撤闹钟、详情页把开关摆在 QQ 卡之前。

## v1.280 — 分组行删掉只给缩进用的层级参数

这轮回到「布局逻辑复杂」。分组视图的行（`GroupCellRow`）带着一个 `tier: Int` 形参，是当年
「按优先级层级右移」留下的：层级越深，`tierIndent` 越大，行左内边距和左侧引导线一起往里收。
后来缩进整体取消（包名本来就长，右移 26dp 只会更早被截断，顺序交给编号），两个调用点都写死
`tierIndent = 0`，`tier` 就再也没人读了 —— 函数体里一次都没用过它，`RuleListSections` 还得
把 `cell.tier` 取出来传进去。

现在把形参和实参一起删掉，KDoc 里那句「缩进、点线不会漂移」也改成实际还在生效的「展开子行、
编号起算、开关口径」。`RuleTocRow` 自己的 `tierIndent` 保留：新建规则的预览行仍然用它缩进。

`DeadCodeGuardTest` 加一条守卫：`GroupCellRow` 签名里不许再出现 `tier: Int`。

## v1.279 — 每轮轮询不再把闹钟排两遍

按预告先查了「要求多余权限」，逐条复核后没有新问题：源码清单 11 条 `uses-permission` 全有真实
调用点（`INTERNET`=IMAP/云规则/更新检查、`QUERY_ALL_PACKAGES`=应用名单/图标/`resolveActivity`/
邮件来源名、`POST_NOTIFICATIONS` 四处申请入口都先判后申、`FOREGROUND_SERVICE`+`SPECIAL_USE`
配了 `specialUse` 类型与 subtype 属性、`RECEIVE_SMS` 由 `SmsCodeReceiver` 消费、
`RECEIVE_BOOT_COMPLETED` 由 `BootReceiver` 消费），4 条 signature 自定义权限收发两端都在用，
全仓也没有 `setExact`／`newWakeLock`／震动／Wi-Fi 扫描这类需要额外权限的 API。于是按顺序
顺延到「反应慢」。

`MailCodePoller.pollNow` 每轮会 `schedule(app)` 两次：开跑前排一次（防「收信途中被系统收掉，
就再没有下一轮闹钟」），`finally` 里又排一次。第二次纯属重复——`setAndAllowWhileIdle` 是一次
闹钟 IPC，加上 `schedule` 内部还要读四项 prefs，结果只是把刚设好的时间往后推几秒。现在用一个
`armed` 局部变量记住「这一轮已经排过了」，`finally` 只在本轮没排过时补一次（也就是开关关着／
账号没配齐这两条提前返回的路，那时 `schedule` 会走 `cancel` 把旧闹钟撤掉，语义不变）。

间隔起点从「收工时刻」变成「开跑时刻」，相差的就是一次收信耗时；15 分钟的间隔里几秒钟可以忽略，
换来的是每轮少一次闹钟 IPC 与一遍 prefs 读。

`MailPollStructureTest` 补三条断言钉住这个形状：`armed = true` 要在、`finally` 必须是
`if (!armed) schedule(app)`、`pollNow` 里 `schedule(app)` 只能出现两次。

## v1.278 — 手动检查抛异常不再静默：至少留一条日志

邮箱页「立即检查」按下去走的是 `runCatching { MailCodePoller.pollNow(...) }.getOrDefault(Ran)`。
异常一旦真抛出来，`getOrDefault` 把它扮成「跑完了」：转圈照常结束、状态卡照常刷新、
没有任何提示——和「跑了但没收到新验证码」完全一样，日志里也一片空白。

同一份逻辑的另一条路（`requestPoll` 的补查）写的是 `runCatching{}.onFailure { HyperLog.d(...) }`，
两条路的错误处理不一致，而静默的那条恰好是用户主动点的那个按钮。

现在补上 `.onFailure { HyperLog.d(TAG, "manual mail poll failed", it) }`。行为不变——界面照旧
不弹提示（这一轮到底跑没跑、取没取到码由状态卡说），只是失败终于能在日志里查到。

`MailCheckSkippedNoteTest` 加一条守卫：`MailCodePage.kt` 里 `pollNow` 那处 `runCatching` 后面
必须挂 `onFailure`，防止以后又退回成静默 `getOrDefault`。

## v1.277 — 补查入口的那个 manual 参数，谁也没传过 true

`MailCodePoller.requestPoll(context, manual = false)` 的 `manual` 只有一个用途：为 true 时跳过
「息屏不查」和「冷却没到不查」这两道闸。可四个调用点（亮屏、回前台、两条通知路径）全是
默认值，页面上那个「立即检查」在 v1.274 之后直接调 `pollNow` 拿去向，根本不经过这里。
留在签名里有两个坏处：读代码的人会以为存在一条「手动跳过冷却」的路（其实不存在）；KDoc 还
写着「用户点了『立即检查』」，而那条路早就不走这里了。

现在把参数和 `if (!manual)` 那层一起删掉，函数体摊平，KDoc 改成「顺势补查」，并写明手动检查
走 `pollNow`、要能绕开这两道闸。行为不变：原默认值就是 false，走的一直是这两道闸。

`DeadCodeGuardTest` 加一条守门：`MailCodePoller.kt` 里不许再出现 `manual: Boolean` 与 `if (!manual)`。

## v1.276 — 邮箱页三处文案各说各的

同一屏里讲同一件事的三处，说法互相打架：

- 「其他邮箱」三行（网易 / Gmail / Outlook）的副标题是「待开发」，可这三家本来就在
  `MailPackages.BUILT_IN` 里，通知监听一开就能取到码；紧下面那张「内置名单」卡还明写着
  包含它们。同一屏一边说支持、一边说没做。
- 「立即检查」那一行的副标题借的是页脚 `mail_code_footnote` 整段说明，等于同一屏把同一段话
  说两遍；而且这一行的副标题该讲「点下去做什么」，不是讲整条链路怎么工作。
- 进度卡第二行只交代结论时间，标题却把上一行尾部已经写着的结论原样抄了一遍——同一个状态词
  连着出现两行。

改：其他邮箱副标题改成「走同一条通知监听，不用另外填账号」（英文 `Handled by the same
notification listener, with no account to fill in here`）；「立即检查」行补自己的副标题
`mail_code_check_summary`（「立刻跑一轮 IMAP 收信」）；第二行标题换成 `mail_code_progress_status_at`
（「结论时间」），结论只在上一行说一次。`mail_code_status_pending`（「待开发」）已无引用，两个
`strings.xml` 里一并删掉。

## v1.275 — 「未配置」和「换了账号」这两条路的结论时间口径对不上

邮箱状态是一对值：结论和出结论的时间。页面上那行补充说明只在「有时间、又不正常」时出现，
所以时间写不写、写成什么，直接决定它显不显示。

三处不一致：

- 轮询发现地址/授权码没填齐，写 `persistMailStatus(NONE)`——默认参数把当时的时间也写进去了，
  于是页面上多出一行「未配置 · 刚刚」，看着像真跑过一轮才得出这个结论；而用户自己清空地址或
  授权码时写的是 `NONE, 0L`，同一种情况不长这一行。
- 换授权码会把结论归零（上一轮「授权失败」不该带进新一轮），换地址却不清。换到另一个邮箱，
  卡片上照样挂着上一个账号的「授权失败」和它的时间，等下一轮检查才改。
- 两处写盘归零了，但页面上的 `info` 没跟着归零，要等离开再回来（或点一次检查）才看得见变化。

现在统一：未配置一律写 `NONE, 0L`；换地址和换授权码一样归零；两处都把 `info.status/statusAt`
一起改，写盘和界面同一步生效。

## v1.274 — 「立即检查」没开跑时不再什么都不说

邮箱详情页那一行「立即检查一次」，点下去有三种情况其实什么都没干：总开关关着、地址或授权码没填齐、
定时闹钟或通知监听刚刚已经开了一轮。这三种以前在界面上和「跑完了但没新码」一模一样——
转圈闪一下、状态卡不动、上次检查时间也不动，用户只能反复点。

根子在于 `MailCodePoller.pollNow` 返回 `Unit`：三个提前 `return` 和「跑完」对调用方没有区别，
界面也只能 `checking = true → false` 了事。现在改成返回 `MailPollResult`（Ran / SkippedBusy /
SkippedOff / SkippedNoAccount），界面按去向分三种处理：

- 撞上正在跑的那一轮：不算失败，等它收工（每 300ms 看一次，最多 15 秒）再重新读状态，
  这样看到的至少是这一轮之后的结果，而不是上一轮留下的旧值；
- 开关关着 / 账号没配齐：在按钮那一行的副标题里补一句具体原因，不再退回那句长说明；
- 真跑起来了：照旧由状态卡自己变，不多说一句。

## v1.273 — 拖拽的几何和「清零」散在页面里，加一个字段就要补三处

排序拖拽一共四个数：谁在被拖、手指走了多远、已经让出去多高、每张卡量到的高度。
前三个都是页面里的 `remember`，而「清零」要在三个地方各抄一遍——拖拽开始、拖拽结束、
退出排序态。v1.266 加 `dragMovedPx` 时正是靠人工记住去补这三处；漏一处就是下一轮拖拽
一上手先偏出去一段，而且只在特定操作顺序下才看得到。

更要紧的是这段换算以前只能靠扫源码断言（`DragStepPerItemTest` 里那些 `page.contains(...)`）：
阈值取邻居高度、累计已让位高度、往上拖时 `movedPx` 要减——真算错了测试也看不出来。

改成 `RuleDragState`（`ui/pages/rules/RuleDragState.kt`）：三个数归它，`begin` 复用 `reset`，
清零只剩一处；换位循环也搬进去，列表顺序、行高、换位动作都以参数传进来，于是这段几何
脱离 Compose 可测。页面只留 `neighborRuleId` 和 `dragRule` 两个薄壳。逻辑逐行照搬，
另外补了一条「步长为 0 就直接停」的护栏——以前兜底步长恒为正碰不到，但换成一个 0 就会原地死循环。

## v1.272 — 全机每条通知都要先过一遍「这是不是邮箱」，开关关着也照做

`MailCodeNotificationListener.onNotificationPosted` 是整机每一条通知都会走进来的入口。
它的第一句是 `MailPackages.labelFor(this, posted.packageName)`，而那个函数自己会建一个
`SettingsRepository`、读一次「追加包名」、把字符串按七种分隔符切开去重——做完这一整套，
才轮到下面那句「功能总开关关着就尽早返回」。

也就是说，没有用邮箱验证码的人，每来一条通知（微信、短信、天气、外卖……）都要白读一次设置、
白切一遍字符串。`labelFor` 只在这一处被调用，等于这份开销完全是为了后面那个 `return` 服务。

改成：进来先建设置仓库、先读总开关，关着就一个键读完全返回；开着就把已经读到的追加包名
作为参数传给 `labelFor`，它不再自己去抓设置（`extraRaw: String?` 形参），设置只读一次。
判定口径没变——内置名单照旧直接给中文名，追加名单里没有就返回 null。

## v1.271 — `pollNow` 里塞了整段收信箱处理，最深处十几层缩进

`MailCodePoller.pollNow` 名义上是「跑一轮」：判开关、判账号、先排下一轮、发一次 IMAP、按结果写状态。
实际它还包括了 `Messages` 那一支的全部处理——按新鲜度筛、逐封派发、记过期留痕、推游标、
写 UIDVALIDITY、记状态、打日志，一百来行整个嵌在 `try` + `when` 两层里，再往里还有
`if/forEach/if`，最深处缩进到十几层。想找「游标在哪写回」得一路数格子。

把这支搬成 `handleMessages(app, settings, outcome)`，`pollNow` 里只留一行调用。逻辑逐行照搬，
没有顺手改行为：派发顺序、`maxUid` 的取大、`cursorReset` 的无条件写回、UIDVALIDITY 写在游标之后，
都还是原样。「空查连击」仍在 `pollNow` 里更新，因为它要看 `outcome` 整体。

## v1.270 — 邮箱验证码页头写着「已接入」，下面几行说没授权

邮箱验证码页的第一张卡是 QQ 邮箱的状态汇总，可它这一行是写死的：

```kotlin
summary = stringResource(R.string.mail_code_qq_ready),          // 「已接入 · 通知监听优先…」
trailing = { SettingsStatus(stringResource(R.string.mail_code_status_ready)) }  // 「已接入」
```

一句 summary、一句尾部状态，两处都在说「已接入」，而这个结论根本没看状态。一台什么都没配的机器上，
卡片第一行说已接入，往下第二行说通知使用权没给、第四行说地址没填、第五行说授权码没填——
整页的意义就是把「哪一个邮箱到了哪一步」说清楚，头一行先给了个反的结论。

改成按实际通道算：通知监听这条要「拿到通知使用权」且「QQ 邮箱自己的通知没被关」两条同时成立才算通，
IMAP 那条只看地址和授权码齐不齐，两条通一条就算接入。通不了的时候尾部换成「未完成」并按警告色显示；
summary 里那个「已接入 · 」前缀也去掉，那句话本来就只是说明两条通道的先后，不复述状态。

## v1.269 — 邮件「有没有码」两套口径：OCR 该跑的不跑、该跳的不跳

邮件这条链路上同一件事判了两次，用的却不是同一套规则：

- 派发（`SmsCodeDispatcher.handle`）用用户配的关键词和自定义正则提取；
- OCR 之前那句「正文已经能取到码就别再认图」直接调 `SmsCodeExtractor.extract(base)`，
  走的是内置默认词表。

用户一旦改过关键词或正则，两边就会互相打脸。把关键词换成「校验码」：正文里明明有码，
默认词表认不出来，照样去跑一遍 OCR（慢，还可能把图上的字错当成码）。反过来自定义正则比默认更严：
默认词表从正文捞出一个「像码」的东西就跳过 OCR，派发侧按严格正则取不到，这封邮件彻底白跑。
通知侧那条图片识别也一样，图片上的码只按内置词表找，用户加的词不算数。

收成一个 `MailCodeRules`：关键词和正则取一次，判断「正文有没有码」和识别图上码都走它，
和派发侧同源。`mail/` 目录下不再允许自己拼 `SmsCodeExtractor.extract(...)` 的参数。

## v1.268 — 导入备份后邮箱轮询不启动：闹钟没人排

邮箱验证码的兜底通道不是读值就生效的：`MailCodePoller` 排的是一个单次闹钟，每轮查完再排下一轮，
开关关着或账号没配齐时 `schedule` 会自己撤掉。所以「prefs 里写着开、账号也在」并不等于它在跑。

导入整包备份走的是 `SettingsRepository.importSettings`，只往 SharedPreferences 写字；之后的
`applyDerivedSettings` 负责把「写值不够」的设置按当前值重放一遍——桌面图标、日志级别、
监听的推送、监听服务的重建——偏偏漏了这一个闹钟。结果是从备份里恢复过来的邮箱账号看着一切正常，
设置页开关也是开的，但系统里没有闹钟排着，要等到下次冷启动 `App.onCreate` 调一次 `schedule`
才会有第一次检查。

补上第四项重放，顺手把 KDoc 里「三项」改成四项。闹钟重排是幂等的：开着的按当前退避档位排下一次，
关着或账号不齐的直接 cancel，不会留下空转的定时器。

## v1.267 — 两个二级页把页头的滚动连接丢了，大标题永远收不起来

`SecondaryPageScaffold` 的内容 lambda 有两个参数：`paddingValues` 和一个 `Modifier`，
后者是 `Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)`——页头的大标题靠它
跟着内容一起收。八个调用点里六个都把它传进了 `LazyColumn` / `verticalScroll`，只有两处
写成 `{ paddingValues, _ ->` 直接扔掉：

- 规则编辑页：`Column(... .padding(PagePadding).verticalScroll(rememberScrollState()))`，
  字段最多、要滚最长的一页，大标题始终摊着，白占一屏顶上那块。
- 主题设置页：`LazyColumn(modifier = Modifier.fillMaxSize())`，页面自己写死了 modifier，
  外壳给的连接根本没地方接。

改法：编辑页把 `scrollModifier` 接到 `verticalScroll` **之前**（挂在内侧收不到滚动事件）；
主题页加一个 `modifier` 形参转给 `LazyColumn`，`ThemeSettingsActivity` 把 scaffold 的
modifier 传进去。另加一条守卫，按调用点扫「有没有把第二参扔掉」。

## v1.266 — 拖拽时卡片跟手指分家：步长按被拖那张算，邻居却各不一样高

排序时的位移是这么算的：

```kotlin
dragOffsetY = dragTotalOffsetY - dragMovedSteps * draggedItemStepPx
```

`draggedItemStepPx` 是**被拖那张卡**的实测高度（v1.260 起按规则 id 取），可列表里让位的邻居
高度并不相同——有命中次数的多一行「命中 N 次」。拖过一张更高的卡片时，列表按
「邻居高度 + 间距」往下让，位移却只减了自己的高度：卡片先被手指顶开一截，越过阈值又突然
归位，来回抖。

改成累计「已让位卡片」的真实高度：阈值取邻居那张的高度，越过之后把它的高度累进
`dragMovedPx`，位移一律算 `dragTotalOffsetY - dragMovedPx`。跨过多少张、每张多高都算进去了，
被拖的卡片就贴在手指底下走。

## v1.265 — 拖拽时高度回填每帧都写一次，列表跟着重组一遍

规则卡片的 `onGloballyPositioned` 回调里直接写 `ruleItemHeights[ruleId] = heightPx`。问题是
这个回调**每一轮布局都会来一次**，卡片没变高没变矮，同样的值也照写一遍；而
`SnapshotStateMap` 的写入不看值是否相等，写下去就把这张表标脏。

平时没人读它，还看不出来；一进拖拽就露馅了——排序时组合里要读这张表拿步长：

```kotlin
draggedItemStepPx = draggingRuleId?.let { id -> ruleItemHeights[id]?.takeIf { it > 0f } } ?: fallback
```

于是形成「布局 → 写表 → 表变脏 → 重组 → 再布局 → 再写表」的循环。拖多久就转多久，
手上的感觉就是拖一条规则时列表发飘、跟不上手指。

改成就比一下旧值：只有真变了才写。同一份布局多量几次也不再产生任何快照写入。

## v1.264 — 「通知能不能发」有两条一模一样的实现和两份一模一样的测试

`PendingJumpCoordinator` 里挂着一个纯转发：

```kotlin
internal fun shouldPostJumpNotification(
    permissionGranted: Boolean,
    notificationsEnabled: Boolean,
    channelImportance: Int?,
): Boolean = io.github.hypercopy.notify.canDeliverNotification(
    permissionGranted = permissionGranted,
    notificationsEnabled = notificationsEnabled,
    channelImportance = channelImportance,
)
```

三个参数同名同序、直接全量转发，判断条件本身在 `notify/NotificationDelivery.kt` 的
`canDeliverNotification` 里，那里已经被 `AppNotificationChannels` 用了。`DeadCodeGuardTest`
的 KDoc 里写着这种「只是包一层」的转发不许再长回来（`jumpNotificationModeFromValue` 就是上一例），
这一处是漏网的。

代价不是多三十行：以后要给「能不能发」加一条判断（免打扰、专注模式、渠道被限流），
改名字的时候有一半概率只改到其中一处，另一处的调用方继续按旧语义发岛。
测试也是重影的——`JumpNotificationAvailabilityTest` 五条断言和 `NotificationDeliveryTest`
五条同构，等于同一个规则写了两遍。

删掉 `shouldPostJumpNotification`，`canPostJumpNotification` 直接调 `canDeliverNotification`；
删掉那份重复的单测文件；`DeadCodeGuardTest` 加一条：`PendingJumpCoordinator.kt` 里不许再出现
`shouldPostJumpNotification`。

## v1.263 — 一个只有它自己的单测在调用的属性

`CodeMissSummary` 上挂着一个派生属性：

```kotlin
data class CodeMissSummary(val total: Int, val imageMiss: Int) {
    val hasMiss: Boolean get() = total > 0
}
```

首页「错过 N 条」那段判断写的是 `missSummary.total <= 0 -> ""`、`missSummary.imageMiss > 0 -> 图片码`，
从来没有读过 `hasMiss`。全仓引用它的只有 `CodeMissSummaryTest` 里三行 `assertFalse/assertTrue`——
也就是说这条查询存在的唯一理由，是它自己有个测试。

留着这种属性的代价不是几行代码，而是读代码的人会以为「有没有错过」这件事在别处还有一套语义
（比如以后真出现「有记录但不算错过」的定义，就得同时维护 total 和 hasMiss 两套判断）。

删掉，`CodeMissSummary` 退回纯数据类；单测里那三行改成直接断总数
（前两条本来就已经在上面断言了 `total == 0`，那两行是重复；最后一条改成 `total > 0`）。
`DeadCodeGuardTest` 加一条守门：`EventLogRepository.kt` 里不许再出现 `val hasMiss`。

## v1.262 — 两个选择器弹窗各画一遍加载占位，还有一个会永远转圈

「选跳转应用」和「选直达界面」这两个弹窗，列表读出来之前都是就地画一个圈：

```kotlin
if (apps.isEmpty()) {
    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
```

同一段代码抄了两份，`200.dp` 也是就地的一个数。整页加载态早就有 `LoadingPage` 一处收口，
`LoadingStateUnifiedTest` 里至今还写着「对话框里的局部加载」是例外——这条例外现在也可以撤了。

`PackagePickerDialog` 那份还多一个隐患：它拿 `apps.isEmpty()` 当「还没读完」。真读到空列表时
（受限用户、极简系统里 `queryIntentActivities` 什么都返回不了），`apps.isEmpty()` 永远为真，
弹窗就一直转圈，没有任何出口。旁边的选界面弹窗用的是独立的 `loaded`，两边的判定口径不一样。

修法：`LoadingPage.kt` 新增 `DialogLoadingPlaceholder()`（整宽 + [DialogLoadingPlaceholderHeight]
+ 居中的圈），两个弹窗都改用它；高度收进 `AppDimens` 的 `DialogLoadingPlaceholderHeight = 200.dp`；
`PackagePickerDialog` 补 `loaded` 状态，占位条件从 `apps.isEmpty()` 改成 `!loaded`，和选界面那个一致。

`LoadingStateUnifiedTest` 补两条：两个选择器弹窗不许再手写 `200.dp` / `CircularProgressIndicator`，
必须调 `DialogLoadingPlaceholder()`；`PackagePickerDialog` 不许再拿 `apps.isEmpty()` 判加载
（只看代码行，注释不算）。

## v1.261 — 组标题写着「首选 云取」，实际打开的是百度

规则页分组视图里，每张分组卡的标题会写一句「首选 云取」这类话，来源是第一优先级层的候选：

```kotlin
val firstTierCells = cells.filter { it.tier == 1 }
val listedApps = firstTierCells.take(2).joinToString("、") { it.label }
```

但「第一层」和「会生效」是两件事。首选那条规则被停用之后，`RuleEngine` 那边不会用它，
实际打开的是第二层的 App——而标题照样写着「首选 云取」。用户看着标题点进去，跳到百度，
回来才发现那个名字旁边的行其实挂着「已停用」。

修法：新增 `effectiveFirstTier(cells)`（`ui/pages/rules/RulesPageHelpers.kt`），
只取第一层里**还有启用规则**的那些格子；标题的候选清单、`effectivePackage`（标题左侧图标）、
以及「只有一个候选就不重复点名」的判断统一走它。整层都停用时返回空列表，标题只报分组名和
候选数，不替用户点名。

`GroupHeaderFirstEnabledTest` 四条：停用的首选不算首选；同层混着启用/停用时只取启用的；
同一 App 多条规则里有一条启用就算这层还活着；`RuleListSections` 必须走
`effectiveFirstTier(cells)`，不许再直接拿 `cells.filter { it.tier == 1 }`。

## v1.260 — 排序拖拽的步长，用的是「最后被量到的那张卡」的高度

详情列表排序态下拖卡片，位移换算成移动几行是这样算的：

```kotlin
val step = ruleItemStepPx.takeIf { it > 0f } ?: fallbackRuleItemStepPx
val targetSteps = floor(dragTotalOffsetY / step)
```

而 `ruleItemStepPx` 是整页唯一一个变量，每条卡片在 `onGloballyPositioned` 里都往上写一次
`高度 + 卡片间距`。于是这个「步长」实际等于**这一帧最后被量到的那张卡**的高度——它既不是
被拖的那张，也不是平均值。详情列表的卡片高度并不齐：有命中次数的规则多一行「命中 N 次」，
比没有的高出整整一行。拖着一条高卡往上走，手指移过两行、列表只挪一行；反过来拖矮卡则一次
跳两行。

改法：按规则 id 各存各自测到的高度（`mutableStateMapOf<String, Float>`），
`onItemHeightMeasured` 带上 `rule.id`，`dragRule` 取 `ruleItemHeights[ruleId]`，
拖拽中的位移也用被拖那条的步长（`draggedItemStepPx`）。没量到（刚进页面就拖）时仍用 84dp 兜底。

顺带一处隐性耦合：卡片间距写了两份——`LazyColumn` 用 `Arrangement.spacedBy(SpacingMd)`，
拖拽换算里另抄了个 `12.dp.toPx()`。今天两个数相等，改了 token 就会悄悄错位。
现在两处都走 `SpacingMd`。

`DragStepPerItemTest` 三条：不许再有全页共用的 `ruleItemStepPx`、拖拽要按 `ruleItemHeights[ruleId]` 取；
间距只认 `SpacingMd`（`12.dp.toPx()` 不许出现，列表那边也得还在 `spacedBy(SpacingMd)`）；
回填要带 `rule.id`、位移只减 `draggedItemStepPx`。

## v1.259 — 优先级的层级缩进把标题挤成三四个字

`PriorityDialog`（规则页点「首选应用」出来的那个框）里每一层候选都比上一层右移 26dp：
`RuleTocRow` 的 `start = (TocRowBaseIndent + tierIndent * TocRowIndentStep).dp`，
base 4、step 26，深到第三级就是 82dp。而这个弹窗的内容区在 360dp 屏上约 284dp，
一行里除了这 82dp，还要放编号、右侧「设为第一」（约 56dp）和行尾开关（约 52dp）——
标题只剩三四个字的宽度，App 名稍微长一点就是「夸克网…」。

层级这件事其实已经有两条线索在讲：「第 N 优先级」小标题、以及行左侧那根引导线。
缩进只是第三条辅助，为此花掉 82dp 不值得。把每级步进从 26dp 收到 16dp：
三级合计 52dp，标题多留 30dp（约两个字），层级照旧看得出来。
整个 `src/main` 里只有这个弹窗传非 0 的 `tierIndent`（分组视图那边都是 0），改动只落在这一处。

顺手把这里叠着的两段 KDoc 合一——上一段注释写在常量上面，实际谁也没挂上，
`RuleTocRow` 的说明现在贴在函数自己头上。

`TocRowIndentBudgetTest` 两条：最深层（base + 3×step）不许超过 52dp、每级不小于 8dp；
缩进和引导线必须共用同一组常量（`tierIndent * TocRowIndentStep` /
`(tierIndent - 1) * TocRowIndentStep`），别再一次写死字面量让线和文字走散。

## v1.258 — 「移动分组」弹窗里的分类胶囊和列表高度都是另写的一套

这个弹窗是规则页多选之后「移到别的分组」的入口，里面有上下两级：上面一排分类胶囊、下面一列分组。
两处都跟 App 里其它地方不一样：

- 上面那排胶囊是就地手搓的：`clip(RoundedCornerShape(ChipCornerRadius))` + 主色底 + `vertical = 6.dp`，
  合计 30dp 高，选中态是**主色填充**。而全 App 唯一的胶囊组件 `CategoryChip`（分类菜单栏、规则快筛
  都用它）是 32dp、选中态是**中性底**。同一个「一排可点的分类」在两处相差 2dp 高、两种配色，
  而且改一处不会同步到另一处。
- 下面那个分组的 `LazyColumn` 写死 `heightIn(max = 260.dp)`。另外四个弹窗里的同类列表
  （选应用、选 Activity、分组管理、优先级）走的都是 `DialogListMaxHeight`(320dp)，只有这里少了 60dp，
  用户在同一个 App 里选分组能看到的条数比选应用少。

改法：胶囊换成语义相同的 `CategoryChip`（顺带删掉随之不用的 `Box`、`ChipCornerRadius`、`dp` 导入）；
列表高度换成 `DialogListMaxHeight`。行为不变——点胶囊换分类时依旧把二级选择清空。

`DialogListHeightTest` 两条：整个 `src/main` 里不许再出现 `heightIn(max = <数字>`；
「移动分组」弹窗那一段必须走 `CategoryChip` 与 `DialogListMaxHeight`。

## v1.257 — 清剪贴板那条快路其实每次都走成超时：回执投到了正在等它的那条线程上

「跳完清剪贴板」在 LSPosed 模式下是发一条有序广播，system_server 里的模块比对内容后清空，
回执用 `resultCode` 带回来。代码里是这么写的：

```kotlin
sendOrderedBroadcast(intent, Config.PERMISSION_CLEAR_CLIPBOARD, receiver, clearHandler, ...)
latch.await(LSPOSED_TIMEOUT_MILLIS /* 500ms */, TimeUnit.MILLISECONDS)
```

`scheduler` 参数传的是 `clearHandler`——而这段代码本身就跑在 `clearHandler` 上（点岛之后
`launchAfterClear` 从主线程把它 `post` 过来）。于是那条回执被排进一条正卡在 `await` 里的队列，
永远轮不到执行，每次都等满 500ms 超时。后果有三个：

- 点岛按钮到目标应用真正起来之间，固定白等半秒；
- 日志里永远是「LSPosed clipboard clear did not complete」，看日志会以为模块没生效；
- 既然判成失败，就还会退到 App 侧再清一遍（`clearByApp`），多一次读剪贴板的 IPC。

（直接从复制事件跳、不走通知时 `launchAfterClear` 是在 logcat 读取线程上同步跑的，那条线程
不是 `clearHandler`，回执收得到——所以这个毛病只在「点岛/点通知跳转」这条路上出现，而这条路
正是用户最常走的那条。）

修法是把回执投到别的 looper：`scheduler` 传 `null`，系统就投到主线程。`onReceive` 里只有一次
赋值和一次 `countDown()`，放主线程不占时间；等待仍然留在 `clearHandler` 上，界面不受影响。

`ClipboardClearSchedulerTest` 两条：广播调用段（去掉注释行后）不许出现 `clearHandler`；
`work` 仍要 `post` 到 `clearHandler`、非主线程调用仍直接跑。

## v1.256 — 权限复核（第二轮）没有可删的；顺手把服务绑定回调里的 binder 挪出主线程

先把权限这条线重新过了一遍：合并后的清单是 12 条（源码 11 条 + 自定义 4 条，去掉上一轮按名删除的
`ACCESS_NETWORK_STATE` 之后），逐条对到调用方上——

- `INTERNET`：云端规则、IMAP、更新检查；
- `QUERY_ALL_PACKAGES`：规则目标包名/图标/装没装，都是「用户随手填的任意包名」，`<queries>` 那种
  按 intent 声明覆盖不到；
- `POST_NOTIFICATIONS`：跳转岛、验证码、监听状态三条链路；
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`：`ClipboardMonitorForegroundService`
  真的走 `startForeground(..., TYPE_SPECIAL_USE)`；
- `RECEIVE_SMS`：`SmsCodeReceiver`；
- `RECEIVE_BOOT_COMPLETED`：`BootReceiver` 重排邮件闹钟 + 重挂监听；
- 自定义那 4 条（`CLEAR_CLIPBOARD` / `SYNC_TRIGGERS` / `WRITE_CLIPBOARD` / `INJECT_TEXT`）都是
  hook 侧 `registerReceiver(..., requiredPermission)` 要校验的发送方权限，模块自己也得持有；
- 依赖带进来的两条：`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`（androidx core 的
  `registerReceiver` 兼容层自带）、`moe.shizuku.manager.permission.API_V23`（Shizuku 库）。

结论是没有多余的一条——这一轮不动清单。按八类顺序接到「反应慢」，找到一处：

`App.onServiceBind` 里同步日志级别是这么写的：`SettingsRepository(this).syncLogLevelToLsposed(service)`。
进到里面是 `service.getRemotePreferences(...).edit().putInt(...).commit()`——取 remote prefs 一次
binder、`commit()` 再落一次盘，而这个回调就在主线程上，冷启动时正好压在最敏感的那一段。日志级别
晚几十毫秒同步给 hook 没有任何影响（下一次打日志前写完就够了），改成：

```kotlin
AppIoScope.launch {
    runCatching { SettingsRepository(this@App).syncLogLevelToLsposed(service) }
        .onFailure { HyperLog.d(HyperLog.TAG, "sync log level to lsposed failed", it) }
}
```

`listeners.forEach` 仍留在主线程同步执行——UI 那一侧要在拿到服务后立刻刷新状态。

`ColdStartOffMainTest` 补第 3 条：`onServiceBind` 里 `syncLogLevelToLsposed` 必须出现在
`AppIoScope.launch` 之后的块里，主线程那一段不许直接调它。

## v1.255 — 代码质量低（第九轮）：把「没命中」那一段从 handle() 里请出来

`ClipboardTextHandler.handle()` 一直是这个文件里最长的一只：设置快照、App 名单、候选解析、
规则 vs 系统链接、三分支动作全在一层里，其中「一条规则都没命中」那一段还自己带着三层嵌套：

```kotlin
if (resolved == null) {
    if (submitSystemLink(...)) return
    if (looksLikeUrl(input)) {
        val missing = firstMissingTargetMatch(...)
        if (missing != null) { record(NoMatch, target_missing); return }
        record(NoMatch, no_match)
    }
    return
}
```

四个出口、三条 record、两个 `return`，读的时候得先数清哪条路会写到记录里。现在收成一句
`recordNoMatch(appContext, input, rules, settings, source)` + `return`，具体判断搬进新函数
`recordNoMatch()`，并用「提前返回」把嵌套从三层压到一层：

- 交系统链接成功 → 返回；
- 不像链接 → 返回（普通文字不该刷记录）；
- 目标 App 没装 → 记 `target_missing` 并返回；
- 剩下才是普通「未识别链接」。

行为一模一样，只是「为什么没跳」这件事终于有个名字，以后改文案或加一种未命中原因只动一个函数。

顺手删掉一条悬挂的 KDoc：文件顶部还留着「候选上限：岛上最多两个按钮，候选页列出三条封顶」，
它原本属于一个早被 `Config.MAX_JUMP_CHOICES` 取代的本地常量，注释孤零零挂在两个常量之间，
读起来像下面那个 `SETTINGS_TTL_MILLIS` 的说明（其实不是）。

`MissingTargetRecordTest` 里那条守卫也跟着搬到新函数上（判的还是「先查目标装没装、再记普通未命中」），
另加 `NoMatchSingleSourceTest` 2 条：两处未命中记录必须都在 `recordNoMatch` 里，`handle` 不许再
自己查一遍 `firstMissingTargetMatch`。

## v1.254 — 无用代码（第八轮）：五条早就不用的 import

这轮把源码当成「引用图」过了一遍：904 个函数声明里只有一个名字只出现一次——`onModuleLoaded`，
那是 Xposed 框架回调，必须留；`Config` 的每个键都还有读或写；Java 侧字段也都有引用。真正的死
东西在 import 上，一共五条：

- `RuleRows.kt` 的 `sp`：v1.250 把目录行标题宽度改成一个 `weight` 之后，这个文件里再没有
  `12.sp` 这种写法，`dp` 还在用（11 处）。
- `AppDock.kt` 的 `dp`：dock 的尺寸全部走常量了，文件里没有一处 `xx.dp`。
- `AppScreen.kt` 的 `width`：`Modifier.width(...)` 在这个文件里已经没了（宽度改成 `weight`）。
- `SettingsPageSections.kt` 的 `Composable`：这个文件只剩参数转发和分节调用，没有再声明
  composable，`@Composable` 一处都没有。
- `SettingsPageSections.kt` 的 `JumpNotificationMode`：跳转通知模式已经改成传字符串/枚举值，
  文件里不再出现这个类型名。

这些不影响行为，但会让「某个符号到底谁在用」变模糊——尤其是 `dp`/`sp`/`width` 这类常见名，
读代码时得先确认一遍才知道是漏删还是刚加。删掉后新增 `UnusedImportTest` 守门：取每条 import
的最后一段符号名，在整份文件里按词边界数一次，只出现一次（就是 import 那一行）就算没用；
属性委托的 `getValue`/`setValue` 是隐式调用，按约定放行。

## v1.253 — UI 不统一（第七轮）：同一个「保存」，一处是主色一处是默认色

弹窗里的「主操作」在这项目里其实已经定了规矩：确认类按钮用
`ButtonDefaults.textButtonColorsPrimary()`，危险类（删除、清空）用 `StatusColors.Danger`，
取消永远不上色。分组管理弹窗的「保存」就是主色。

但邮箱页和设置页共用的那个单输入框弹窗 `SmsCodeTextDialog`（关键词、正则、分组名都走它，5 个
调用点）里，「保存」是默认色。同样一句「保存」，在分组重命名里一眼能看出是主操作，在这里和
「取消」长得一模一样——用户得读文字才知道点哪个。

改法只动这一处：给 `SmsCodeTextDialog` 的「保存」补上主色，导入 `ButtonDefaults`。

- `ui/components/SmsCodeDialogs.kt`：`保存` 按钮加 `colors = ButtonDefaults.textButtonColorsPrimary()`。
- 新增 `DialogPrimaryActionTest`：按 `TextButton(` 切块扫各弹窗文件，「保存 / 确认」类按钮必须带
  `colors =`（至于是主色还是危险色由业务定），另加一条钉住这个弹窗的保存按钮走主色。

## v1.252 — 前后逻辑冲突（第六轮）：「有没有新版本」和「跳过过哪一版」两把尺子

上一轮给更新提示加了「跳过此版本」，记的是 `result.release.version` 这个原始字符串，弹窗前
直接比字符串相等；而同一个弹窗要不要出现，前半句「有没有新版本」是交给
`UpdateRepository.compareVersions` 按数字段比的——它会把 `v` 前缀去掉、把缺的段补 0，所以
`v1.252` 和 `1.252`、`v1.252` 和 `v1.252.0` 都被当成同一版。

两把尺子放在同一条链路上就出问题：用户点了「跳过此版本」，跳过记录是 `v1.252`；GitHub 那边
tag 改成 `1.252`（少个 v，正常会发生在手写 tag、或按别的规范重发时），数字段比较仍判「已经
是最新」；但只要 tag 补成 `v1.252.0` 这类写法，数字上仍然等于已经装着的版本、或者等于跳过
记录里的版本，字符串却已经不等——用户明明跳过的那一版，又原样弹了一次，跳过等于没记。

改法是把「这是哪一版」收成一份实现：新增 `data/update/VersionCompare.kt`，`compareVersionStrings`
按数字段比，`isSameVersion` 判是否同一版（空串不等于任何版本——没跳过时一定要弹）。更新检查
和弹窗前的跳过判断都调它，`UpdateRepository` 里私有那份删掉。

- 新增 `data/update/VersionCompare.kt`（`compareVersionStrings` / `isSameVersion`）。
- `UpdateRepository`：判更新改调 `compareVersionStrings`，删私有 `compareVersions` / `versionParts`。
- `AppScreen`：跳过判断由 `release.version != skipped` 改成 `!isSameVersion(release.version, skipped)`。
- `UpdateSkipVersionTest`：原断言允许两种写法，收紧成必须走 `isSameVersion`、且不许再出现直接比字符串。

## v1.251 — 功能欠缺（第五轮）：更新提示只有「关闭」，没有「跳过此版本」

设置里「自动检查更新」是默认开着的，每次冷启动都会拉一次 GitHub Release。发现新版本就弹一个
只有「关闭 / 打开」的对话框——问题在「关闭」的语义：它只管这一次。用户不想升（比如在等正式
版、或者当前版本用得好好的），下次冷启动同一个版本还会再弹一次，再关，再弹。唯一能止住的办法
是把「自动检查更新」整个关掉，代价是从此真的不知道有没有新版本。

也就是说：现在只有「每次都问」和「永远不问」两档，缺了中间那档——「这个版本别再问了，出了新
的再说」。

修法是给弹窗补一档「跳过此版本」，记在 `skipped_update_version` 里：检查到新版本时先比一次，
版本号相同就不弹；GitHub 那边真出了新版本，字符串变了，提示自然重新出现。所以这个键不需要存
时间、也不会过期。跳过后给一句 toast 说明「不再提示这个版本」，否则用户分不清它和「关闭」的
区别。

- `Config`：新增 `KEY_SKIPPED_UPDATE_VERSION`。
- `SettingsRepository`：`readSkippedUpdateVersion()` / `persistSkippedUpdateVersion()`，
  按版本号字符串存，空串表示没跳过。
- `AppScreen`：弹窗前比一次跳过记录，`UpdateDialogState` 带上 `version`；弹窗按钮从一行改成
  「关闭 / 打开」一行 + 整行的「跳过此版本」。原来的按钮行和 8dp 间距没动。
- 文案两语言各加两条（`update_skip_version` / `update_skipped`）；跳过记录跟着整包备份一起
  导出导入（prefs 是全量遍历的，不需要额外改）。

## v1.250 — 布局逻辑复杂（第一轮）：目录行的标题宽度有两套互斥算法

`RuleTocRow` 是规则页复用最多的行（分组视图的行、合并行的子行、编辑页、创建弹窗都用它）。
标题的宽度以前分两种情况算，两条完全不同的路：

- 没有右侧标签（「冲突」这类）：`Modifier.weight(1f, fill = false)`，吃满剩余宽度。
- 有右侧标签：`Modifier.widthIn(max = 180.dp)`，再加一个 `Spacer(weight(1f))` 把标签顶到右边。

第二条路的 180dp 是个和真实可用宽度无关的常数。它只保证「标签一定能挤进来」，代价是名字长
一点就在 180dp 处被省略号截断，而它和标签之间还空着一大片——Spacer 拿走了剩下的全部宽度。
窄屏上可用宽度本来就不足 180dp，这个常数看不出来；折叠屏展开（580dp）时一行能用的宽度接近
500dp，标题却还卡在 180dp，「淘宝短链·分享链」这类名字照样截断。

改法是把两套合成一套：标题和状态标签一起放进一个 `weight(1f)` 的容器占满剩余宽度，标题在
容器里保持 `weight(1f, fill = false)`——名字短就紧跟状态标签，名字长就按这一行真正的可用
宽度截断；右侧标签是这个容器的兄弟节点，容器占满了，它自然落在最右边。`Spacer` 和
`TocRowTitleReservedWidth` 一起删掉，`Spacer`/`widthIn` 的导入也一并清掉。

- `RuleRows.kt`：标题行改成「编号 + weight 容器（标题 + 状态标签 + 展开箭头）+ 右侧标签」。
- `RuleTitleWidthTest` 跟着改：钉住「不许再出现 widthIn / 预留宽度常量 / 拿 Spacer 顶位置」，
  另加一条「整份文件不再保留预留宽度常量」。

## v1.249 — 反应慢（第一轮）：拉起透明 Activity 的 fork 压在唯一的 logcat 读取线程上

Shizuku 模式下剪贴板是靠 `logcat -T … ClipboardService:E` 读出来的，全进程只有一条读取线程
（`ShizukuLogcatClipboardDetector.readLoop`）。每读到一行命中日志，它就在**这条线程上**调
`ClipboardFocusRequester.request()`，而那个函数里是同步的 `ShizukuProcess.start(...)` +
`waitFor(3s)`：先 `dumpsys window` 取前台包（WMS 全量 dump，比 `am start` 贵得多），再
`am start` 拉起透明 Activity。几百毫秒到一秒多都算正常。

后果是这条线程在 fork 期间完全不读 logcat。用户连着复制第二条链接时，那行日志只是躺在管道
里，要等第一条的 fork 返回才被读到——再叠上它自己那一次 fork，岛要隔一两秒才弹。用户感受就是
「第二条复制了没反应」，再多复制几次还可能因为跨过了 800ms 防抖窗口而连弹两下。

改法：`request()` 只留「要不要发」这一句判断（读一次单调时钟，必须在事件发生时判，否则短时间
连按会把队列塞满、逐个 fork），真正拉起挪进单线程队列 `launchExecutor`，读取线程立刻回去读
下一行；队列是单线程的，多次请求仍然按顺序执行，不会并发 fork。`pendingToken` 因为改在拉起线程
写、透明 Activity 线程读，补了 `@Volatile`。

- `ClipboardFocusRequester`：`request` 拆出 `startFloatingActivity`，经 `launchExecutor` 派发。
- 新增 `ClipboardLaunchOffReaderTest`（3 条）：`request` 里不许直接 `startByShizuku`/`startActivity`、
  防抖必须判在派发之前、拉起实现仍只有 `startFloatingActivity` 一处。

## v1.248 — 要求多余权限（第一轮）：依赖替我们要了一条网络状态权限

这轮把「源码清单」和「装出来的合并清单」对了一遍，对不上：源码里 11 条 uses-permission，
合并后的 `AndroidManifest.xml` 是 12 条。多出来的是 `android.permission.ACCESS_NETWORK_STATE`，
合并报告里写得很清楚——来自 `com.google.android.datatransport:transport-backend-cct`
（ML Kit 的遥测链路，再由 `androidx.profileinstaller` 带进来）。

本模块没有一处读网络状态：云规则和 IMAP 只发请求不判网，图片验证码用的是随包分发的本地模型。
留着的唯一效果是装出来的 APK 权限列表上多一行、审核的人以为要联网探测——对一个 LSPosed
模块，这种「多要一条」的代价比普通应用大。所以按名删掉：`tools:node="remove"`。

另一条 `moe.shizuku.manager.permission.API_V23` 是 Shizuku API 自己必要的签名权限，用来向
Shizuku 管理器申请授权，删了 Shizuku 模式就废，保留。

- `AndroidManifest.xml` 加 `xmlns:tools`，用 `tools:node="remove"` 挡掉 `ACCESS_NETWORK_STATE`。
- `ManifestPermissionAuditTest` 补 1 条：这条 remove 指令不许被删（否则依赖一升级又悄悄跑回来）。

## v1.247 — 代码质量低（第八轮）：两处编译器提醒了很久的写法

这一轮先把编译告警拉出来当线索（`--rerun-tasks` 能看到完整 `w:` 列表），剩下没修的基本都是
minSdk 33 下绕不开的（`overridePendingTransition`、`unsafeCheckOpNoThrow` 是刻意用字面量），
真正该动的是两处。

一是 `ClipboardTextHandler.buildAlternatives` 里那个 `when (rule.actionMode)` 的 `else -> null`。
WebView 那一档在前面已经 `continue` 掉了，分支其实写全了，编译器也直说「else 是多余的」。
留着的代价是：以后 `RuleActionMode` 再加一档，编译器不会提醒，新规则会静默落进 `else`、
当成「没有跳转意图」，只表现为「这条候选莫名其妙不见了」。去掉 `else` 之后，少一档就编译不过。

二是 `MainActivity.receiveSharedRules` 取分享文件用的是 `intent.getParcelableExtra(Intent.EXTRA_STREAM)`。
泛型版靠调用点猜类型，真取到别的东西就是运行期 `ClassCastException`；API 33 起有带 `Class` 的重载，
本项目 minSdk 就是 33，没有理由再用旧的。

- 删 `ClipboardTextHandler.kt` 多余的 `else -> null`，补注释说明为什么不留兜底。
- `MainActivity.kt` 改用 `getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)`。
- 新增 `StaleApiGuardTest`（2 条）：候选 `when` 不许再出现 `else -> null`、分享文件不许用不带 `Class` 的重载。

## v1.246 — 无用代码（第七轮）：两个从来没被读过的符号

这一轮把 `app/src/main` 全量过了一遍交叉引用：资源、字符串、顶层函数、常量、类都算了引用次数，
真正没人读的只剩两处。

一是 `RuleRepository` 顶上的 `YUNGET_PACKAGE = "com.yunget.app"`。云取这个包名在 `RuleGroup` 里有
自己的私有常量，网盘类排序、磁力组归属都调那边那份；`RuleRepository` 这份从写进来那天起就没人读过，
纯粹是搬家时留下的影子，还容易让人误以为规则库里也有「云取特殊处理」。

二是 `SettingsBackupFlow` 的构造参数 `repository: SettingsRepository`。这个类从多轮拆分出来以后，
读设置的部分都走 `context` 直接拿，整个文件里再没出现过 `repository` 一次。代价不只是多一个字段：
`SettingsPage` 为了传它，专门 `remember { SettingsRepository(applicationContext) }` 建了个实例，
而这个实例也只喂给这里——一起删掉，页面少一次对象创建。

- 删 `data/rules/RuleRepository.kt` 的 `YUNGET_PACKAGE`。
- 删 `SettingsBackupFlow` 的 `repository` 参数与 `SettingsRepository` 导入；`SettingsPage` 去掉那个只为传参而建的
  `settingsRepository` 与 `remember(settingsRepository)` 的 key。
- `DeadCodeGuardTest` 补 2 条：这两处不许再长回来。

## v1.245 — UI 不统一（第六轮）：弹窗里那对按钮的间距只剩一种

弹窗底部「取消 / 确认」这对按钮是三拨写的。规则类的几处（导入、清空、冲突处理、规则集浏览）
用 `Arrangement.spacedBy(SpacingSm)`，也就是 8dp；输入框弹窗（关键词、正则、分组名）和更新提示
却在两颗等宽按钮中间塞 `Spacer(Modifier.width(20.dp))`。同一个动作、同样是两颗半宽按钮，
一处挤在一起、一处拉开一大块，并排截两张图就是两套界面。

现在两处 20dp 的间隔都改成和其余弹窗一样的 `spacedBy(SpacingSm)`，顺带清掉因此不再用的
`Spacer` / `width` / `dp` 导入。8dp 是 App 里已有的那一档 `SpacingSm`，不新增常数。

- 改 `ui/components/SmsCodeDialogs.kt`、`ui/framework/AppScreen.kt`（更新提示弹窗）。
- 新增 `DialogButtonGapTest`（2 条：界面层不许再出现 20dp 的裸间隔顶按钮、这两处必须 spacedBy(SpacingSm)）。

## v1.244 — 前后逻辑冲突（第五轮）：判「已装」和判「重了」用同一套口径

云端列表判「这条已经装过」用的是「包名 + 名字主干」——从规则包导入的同一条规则名字常带括号备注
（云端叫「115分享链接」，本地那份叫「115分享链接（云取）」），剥掉括号比得上。但下载落盘时
`RuleTransfer.indexOfSameRule` 只比**全名** + 包名 + 正则，带备注的那条必然对不上，于是走「新增」分支。

两边口径一错，后果是：卡片上已经打着绿色的勾（已安装），用户顺手点一下那个勾（按钮一直可点，
本意是「重新拉一遍内容」），本地就多出一份一模一样的规则。同一个链接会同时命中两条规则，
候选页多出一条重复目标，而用户完全看不出它是怎么来的。

现在 `indexOfSameRule` 在全名对不上时再按「包名 + 名字主干 + 匹配正则」兜一层；正则必须一起比，
免得把「名字主干一样、正则不同」的两条真规则错并成一条。名字主干的实现从界面层挪到
`RuleTransfer.ruleNameKey`，云端列表的「已安装」判定改为调它——两处共用一份，改口径不会再各改各的。

- 改 `data/rules/RuleTransfer.kt`（新增 `ruleNameKey`、`indexOfSameRule` 加一层兜底）、
  `ui/pages/rules/CloudRulesInstall.kt`（删掉自带的 `nameKeyOf`，改调共用实现）。
- 新增 `RuleNameKeyMatchTest`（3 条：带备注的同一条要认成一条、同名不同正则不许并、主干忽略括号与空格大小写）。

## v1.243 — 功能欠缺（第四轮）：云端失败提示说人话

云端规则加载失败时，错误卡和下载失败的 toast 都是拿 `CloudRuleException.message` 当文案，而那个
message 就是枚举的 `name`——中文界面上直接蹦「NetworkError」「ParseFailed」。用户既不明白发生了什么，
也无从判断该检查网络还是该等一会儿。现在五类错误各给一句中文（网络没通 / 云端内容解析失败 /
下载没成功 / 加载失败），中英两套都补齐，认不出的异常兜底成「加载失败」。

另补一处无声分支：列表里已经有内容时下拉或按钮刷新，失败不会画错误卡（那张卡只给空列表用），
界面上还挂着上一份数据，看着像刷新成功了。现在这种情况下用 toast 说一句同样的原因。

- 新增 `ui/pages/rules/CloudRuleErrorText.kt`（`cloudRuleErrorTextRes`）。
- 新增 `CloudRuleErrorTextTest`（3 条：五类映射、兜底、界面层不许再用 `CloudRuleException.message`）。

## v1.242 — 布局逻辑复杂（第三轮）：包名格两抄变一处

规则编辑页里「目标包名」这一格原来写了两份：链接类分支一份、非链接类分支一份，两份只差
`labelRes` 用「必填」还是「选填」；而「非链接 + 直接打开某个 App」那层里又把同一格抄了第二遍，
所以实际是三份一样的 `PackageNameField`，被 `if (category == Link)` 与 `if (openMode == DirectApp)`
两层嵌套包着。现在只剩一份，`CategoryOpenModeSelector` 只在非链接类时先出现，必填与否交给纯函数
`targetPackageLabelRes(category, openMode)`。界面顺序与文案不变。

- 新增 `TargetPackageLabelTest`（2 条）。

## v1.241

- 整页加载态收成一处：新增 `ui/components/LoadingPage.kt`（`LoadingPage` 与带「加载中」字样的 `LoadingPageWithDefaultLabel`，和 `EmptyPage` 同一角色）。原来六个页面各写一份进度圈——记录页 `Box` + `padding(top)`、应用列表 `align(Center)`、系统链接详情页多套一层 `Column`、云端规则页多一句话，进不同页面的「正在读」都不一样。六处全部改调统一组件，顺手清掉因此无用的 `CircularProgressIndicator`/`Box`/`Alignment` 导入。
- 对话框里的局部加载（`AppActivityPickerDialog`/`PackagePickerDialog`）与按钮内的小号进度圈保持原样：它们不是整页态。
- 新增 `LoadingStateUnifiedTest` 2 条守卫：`ui/pages/**` 不许再出现 `CircularProgressIndicator()`；原先那六处必须调 `LoadingPage`。

## v1.240

- 本轮核对「权限/暴露面」，两处预设疑点都不是问题：首页只在自己是 Shizuku 模式、且用户刚切过模式时才 `waitForAvailable` + `requestIfNeeded`，root 那条同样只在用户切模式时 fork 一次 `su`；`ClipboardClearAfterJump.planClipboardClear` 按模式选通道，root 模式下不会走 Shizuku。
- 新增 `ManifestExportSurfaceTest` 2 条守卫：对外可见的组件只能是那七个（桌面入口 + 别名、ShizukuProvider、透明中转页、hook 回传的剪贴板接收器、系统短信/开机广播），其余一律 `exported="false"`。理由：这个模块带 Shizuku/root 能力，任何一个组件被顺手标成导出都是给全机应用开新入口。

## v1.239

- 两个接收器不再裸起线程：`SmsCodeFillReceiver`（点验证码通知的「填入」/通知本体）原来一次点击就 `Thread { … }.start()`，建线程的时间正好摊在「用户点完在等结果」这段里；`MailCodePollReceiver` 每次闹钟响也起一个新线程，而 IMAP 那一步要跑好几秒。两处统一改走 `AppIoScope`，`goAsync()` 的牌仍在 `finally` 里还。
- 新增 `ReceiverBackgroundDispatchTest` 2 条守卫：这两个接收器不许再出现裸 `Thread {`、必须 `goAsync()` 且 `pending.finish()` 在 finally 里。
- 本轮另外两个预设疑点核对后判定不是问题，未改动：`HyperLog.d` 的字符串拼接在剪贴板工作线程上，量级是纳秒；`buildAlternatives` 只搬运包名，标签与图标由渲染侧经 `PackageLabelCache`/`AppIconCache` 取，没有重复取同一个包。

## v1.238

- 修一处读写口径不一致：「WebView 解析一跳」只对链接类规则有意义，编辑页原本只在保存时把非链接类落回「直接打开」，而读取侧（`ruleConfigFromJson`）照原样采纳。于是规则包 / 备份导入 / 老数据里带「文本类 + WebView 解析」时，运行时真的拿 WebView 去加载一段普通文字，编辑页打开却显示「直接打开」——看到的行为和实际的不是一回事。新增 `normalizedActionMode(category, actionMode)`，读取与保存共用；`RuleConfig.kt` 的 `ruleConfigFromJson` 改成块体以便先取分类。
- 新增 `ActionModeNormalizeTest` 4 条：链接类保留 WebView 解析、三类非链接一律落回直接打开、链接类其它模式不受影响、读写两侧必须调同一个函数。
- 顺带核对首页「监控就绪」副标题与设置页监听模式的判定（`isMonitorActive`/`statusSubtitleRes`），口径一致，未改动。

## v1.237

- 命中规则但目标 App 没装时不再静默：`resolveRuleCandidates` 对未安装的包是直接跳过的（退让链需要这个行为），于是用户复制后什么都没发生、记录里也只有一条「未识别链接」，分不清是规则写错还是 App 被卸了。新增 `RuleEngine.firstMissingTargetMatch(text, rules, packageManager)`，`ClipboardTextHandler` 只在候选为空、系统链接也没接走、且输入像链接时查一次，命中就记一条「目标 App 未安装：规则名 → App 名」（新增中英文案 `event_detail_target_missing`）。不改变任何跳转决策。
- 新增 `MissingTargetRecordTest` 2 条：没有 PackageManager 时不误报；记录顺序在「未识别链接」之前。
- 说明：验证码通知单一 id 的取舍本轮评估后不动——`postedCode` 已经把「撤错通知」挡掉了，改成按来源分 id 只会让同一场景冒出两条通知。

## v1.236

- 作用域声明纠错：`res/values/arrays.xml` 的 `xposed_scope` 一直写着 `android`（那是「一个叫 android 的 App」，并不存在），而模块 hook 的 `com.android.server.clipboard.ClipboardService` 跑在 system_server 里、`META-INF/xposed/scope.list` 写的是 `system`。两处对不上：新式管理器按 scope.list 走没问题，只读 meta-data 的老式路径会拿到一个不存在的包名。现改为 `system`，两份声明一致。
- 新增 `XposedScopeConsistencyTest` 2 条守卫：两处作用域必须相等，且必须是 `system`。
- 本轮死代码全量扫描（未使用 private/internal 函数、常量、类型、Java 成员、字符串、drawable/xml/array）结果为空，未做删减。

## v1.235

- 日志标签收成一处：`HyperLog.TAG`。原来 33 个文件各自 `private const val TAG = "HyperCopy"`，另有十来处直接把字面量塞进 `HyperLog.d("HyperCopy", …)`；本地声明全删、改成 `import io.github.hypercopy.HyperLog.TAG`（调用点一个字没动），四个伴生 `TAG` 与 `SystemLinkRepository` 的小写 `tag` 改为引用统一常量，对外名字与值都不变。
- 新增 `LogTagSingleSourceTest` 2 条守卫：除 `HyperLog.kt` 外不许再出现这份字面量（User-Agent、导出文件 `exportedBy`、注释白名单除外）。

## v1.234

- 冷启动主线程收口：`App.onCreate` 里的 IMAP 兜底闹钟（`MailCodePoller.schedule` 内含一次到 AlarmManagerService 的 binder 调用）挪进已有的 `AppIoScope.launch`，与触发索引同步同一批后台跑；失败只记一条日志。
- 分享进来的规则文件不再每次 `new` 一个裸线程，改走 `AppIoScope`：连着打开几个文件时以前是几个线程同时读、谁后回来谁覆盖。
- 新增 `ColdStartOffMainTest` 2 条守卫（闹钟必须在后台块里、`MainActivity` 不许出现裸 `thread {`）。

## v1.233

- UI 不统一（第二轮）：规则行上的状态标签（已停用 / 部分停用 / 部分选中）是 `RuleRows.kt` 里的私有实现，尺寸全是裸值——`11.sp` 字号是全 App 唯一一处不走 `AppDimens` 的，圆角 6dp、内边距 6/1dp 同样写死。提到 `ui/components/RowStateTag.kt`，尺寸收进 `AppDimens`（`StateTagFontSize` / `StateTagCornerRadius` / `StateTagPadding*`），两套规则行调同一个组件。
- 顺带把记录行注释里「最多两行」改对：`HISTORY_LINE_LIMIT` 是 3。
- 新增 `RowStateTagSingleSourceTest`（3 条）。

## v1.232

- 前后逻辑冲突（第三轮）：编辑页的「测试跳转」自己拼 `Intent(ACTION_MAIN).setComponent(...)`，真实跳转走 `RuleTarget.toIntent`（ACTION_VIEW）。同一个被钉住的界面两个 action，测试能开、真复制不跳（或反过来）时用户判断不了问题出在哪。抽出 `launchIntentFor(packageName, component, action, pm)`，「只有组件」「只有包名」「toIntent 无模板」三处都走它。
- 新增 `LaunchIntentSingleSourceTest`（3 条）。

## v1.231

- 要求多余权限（第二轮）：不看清单，看「什么时候去要」。四处 `SDK_INT >= TIRAMISU` 在 minSdk=33 下恒真，全部清掉；跳转提醒方式、短信验证码开关两处在已授权时仍然发起申请（白跑一次授权回调），统一收进 `requestNotificationPermissionIfNeeded`；新增 `PermissionRequests.kt` 作为唯一判断点。
- 顺带补一处漏的：打开「邮箱验证码」总开关时以前不申请通知权限，而它的主要出口就是通知和超级岛；短信那条一直在申请，两边不对称。
- 新增 `PermissionRequestGuardTest`（4 条）。

## v1.230

- 功能欠缺（第二轮）：剪贴板监听重建连败、彻底停掉时，以前只写一条活动记录。首页顶卡看的是「权限 + 模块连着」，照样显示绿色「工作中」，用户不翻记录就完全不知道监听已经死了。现在放弃重建那一刻补一条通知（新渠道「监听状态提醒」，id 1203，与跳转/短信码/邮箱授权三条错开），通知被关掉时仍保留活动记录。
- 新增 `MonitorStopNotice`、`MonitorStopNoticeTest`（3 条）。

## v1.229

- 布局逻辑复杂（第二轮）：首页窄屏的状态卡以前用 `aspectRatio(1f)` 凑正方形，高度跟着屏幕宽度走——折叠屏展开到 580dp 时会长到 270dp 高，而同排两张数字格只剩一半高度、字号放大时反而装不下。改成窄屏「状态卡独占一行 + 两张数字格并排」，三张卡统一用 `StatCardHeight`，与宽屏同一套规则。
- 新增 `HomeStatusLayoutTest`（2 条），守住「不许再用宽度换高度」和三卡同高。

## v1.228

- 代码质量低（第二轮）：`ClipboardTextHandler` 里「解析式」和「直接跳」两条分支把「剥跟踪参数 → 算目标包 → 同 App 不跳 → 记命中 → 提交」整套流程各写了一遍，合并成 `submitIntentJump`，以后改其中一步不会再漏掉另一条路。
- 新增 `IntentJumpSinglePathTest`（2 条），`SameAppSkipRecordTest` 按新结构收紧为精确计数。

## v1.227

- 查「无用代码」第二轮：`mail/` 与 `island/` 两个目录逐个符号核过（函数、常量、私有方法、`onNotificationPosted` 之类的框架回调都在用），没有僵尸代码；drawable/color/dimen/style/array 也没有孤儿。真正的死代码在通知权限这条链上：`minSdk = 33`，但三处还留着围着 `SDK_INT` 打转的判断。
- `AppNotificationChannels.canDeliver` 与 `PendingJumpCoordinator.canPostJumpNotification` 里 `SDK_INT < TIRAMISU || checkSelfPermission(...)`：左边恒假，读起来像「低版本默认放行」，实际永远走右边。直接写成 `checkSelfPermission`。
- `PendingJumpCoordinator.createChannel` 的 `if (SDK_INT < O) return`：O = 26，永远不成立，删除；随带清掉不再使用的 `android.os.Build` 导入。
- 新增 `NoDeadSdkCheckTest`：这两个文件里不许再出现 `SDK_INT`，权限判断必须是 `POST_NOTIFICATIONS`。

## v1.226

- 查「前后逻辑冲突」第二轮：三张记录表的保留口径。事件表和跳转表都是 3 天 + 100 条，代码里一致；但事件表还有一条 `MAX_SMS_CODES = 30`，它是个**硬上限**——一天收三十几条验证码时，最早的码会先于 3 天期限被删。而记录页底部写着「只保留最近 3 天、最多 100 条」，代码注释写的是「验证码单独留 30 条保底，总量超上限时才动它」。同一件事三处说法，用户看到码没了只会以为丢数据。
- 本轮统一到实现（保留 30 条上限是对的：不留它，几十条码会把「命中/未命中/跳过」这些排查用的记录整段挤没），把注释改成直说「这是硬上限、不是只保底」，并把记录页说明改成「最近 3 天、最多 100 条（其中验证码最多 30 条）」。
- 新增 `RetentionTextGuardTest`：中英文说明都必须同时写清 3 天 / 100 / 验证码 30，口径改了文案不跟上就会被测出来。

## v1.225

- 查「代码质量低」：`ClipboardTextHandler.handle` 的三个分支（解析式 / 直接跳 / WebView 解析）把「命中记录」和「同 App 不跳」两句 `record(...)` 各抄了一遍，一共六处。抄的过程中已经抄歪了——WebView 那一支的「跳过」少了 `HyperLog` 日志，排查时只有它没痕迹。
- 抽出 `recordIgnoredSameApp(context, source, target)` 与 `recordMatched(context, rule, target)` 两个 helper，三个分支都改成调用；跳过路径现在三条一致地带日志。
- 新增 `SameAppSkipRecordTest`：`event_detail_ignored` / `event_detail_matched` 在文件里各只许出现一次（在 helper 内），三个分支必须走 helper。

## v1.224

- 查「布局逻辑复杂」：规则列表的目录行 `RuleTocRow` 里，标题宽度被写死成 `widthIn(max = 180.dp)`。规则名一长就截成「淘宝短链 · 分享链…」，而那一行右边其实还空着几十 dp——因为负责把右侧标签顶到边上的 `Spacer(weight(1f))` 无条件存在，把剩余宽度分走了一半。
- 改成按内容判定：没有右侧标签时标题 `weight(1f, fill = false)` 吃满剩余宽度，真放不下才省略号；只有真要写「冲突」这类标签时才收紧到具名常量 `TocRowTitleReservedWidth`（180dp），Spacer 也跟着只在有标签时出现。
- 新增 `RuleTitleWidthTest` 钉住「不许再出现写死的 180dp」。

## v1.223

- 查「反应慢」：断网会话的就绪/退出等待（`MiuiXmsfNetworkBlocker`）用的是墙钟截止时间。用户改时间或 NTP 回调一次，等待循环就可能被拉到几秒，而这段等待正好卡在发通知之前——岛迟迟不出，用户只当没反应。改用 `SystemClock.elapsedRealtime()`。
- 同一类问题顺手收掉一处：Shizuku 监控的「稳定运行 30 秒才清零重试次数」窗口也走墙钟，时间往回跳会算成没撑住，退避级别一直不清零，下次崩溃要等更久才恢复。同样改单调时钟。
- 新增 `MonotonicWaitClockTest` 钉住这两处不再回退。

## v1.222

- 修「App 名单」和「同 App 不跳」叠加时的口径冲突：来源取不到时，hook 链路送的是 `unknown`（非空，白名单会挡），Shizuku 链路是空串（旧代码 `isBlank()` 直接放行），同一个「来源不明」换个监听方式结论相反——**白名单在 Shizuku 监听下等于没设**。
- 名单判定抽成 `clipboard/handling/AppListPolicy.kt` 的 `shouldSkipByAppList`：黑名单仍是「名单内的才挡」，白名单改为「不在名单里、或不知道来源，都不处理」；未知工作模式一律不挡（宁可不管，也别让功能整体失效）。
- 白名单拦下但来源不明时，活动记录里的「App 名单 · 」不再留空，补「来源未知」文案（中英）。

## v1.221

- 自查「功能欠缺」：重点翻超级岛/通知上的操作口径。三条候选线索里两条已具备——候选多于两条时可以点正文进候选页挑（`choicePendingIntent`），验证码注入失败时通知仍留着「填入」按钮、再点一次等于在 App 前台重试；真正缺的是第三处。
- 缺的那处：岛/通知到点自己收走（单候选 5s、多候选 8s 再收成小岛 5s），用户一下都没点时**一步记录都不留**。这一层以前只写一行日志，记录页里既看不到「这条链接其实命中过淘宝」，也没有任何再跳一次的入口——体感就是「复制了没反应」，而且无从查证。
- 补上：`expire()` 落一条 `JumpResult.EXPIRED = "expired"` 的跳转记录（走 `notificationHandler`，不占主线程），记录页显示为「未处理（岛已收起）」，并且**给重试按钮**——过期不是失败，只是当时没手，从记录页点一次等于把链接重新推一遍。
- 同时把「从 jump 取链接」抽成 `linkOf(jump)`，`recordJump` 与 `expire` 共用，避免两处各写一遍 `when (jump)`。
- 取舍说明：这会让「命中但没点」也进记录（记录上限仍是 3 天/100 条滚动），换来可追溯 + 可重试；若觉得吵，可以改成只记最近若干条或加设置项关掉。
- 补 `JumpExpiredRecordTest`（3 条）：expire 要记 `EXPIRED` 且不在主线程、要带链接；`expired` 有链接才给重试（`failed` + `target_rejects` 仍不给）；文案中英两版都在。
- 单测 532 → 535。

## v1.220

- 自查「反应慢」：沿第一次复制后的冷路径走了一遍（hook 广播 → `ClipboardTextReceiver` → `ClipboardTextHandler` → 规则判定 → 通知/岛）。绝大多数热点此前已收口并逐项复核无问题：设置 1s TTL 缓存、`readRules` 三层缓存（stat 500ms / 进程内实例 / 写盘未落时读内存）、使用次数排序结果按规则实例缓存、`cachedRegex` LRU 256、`RuleTarget.isInstalled` 60s、系统链接 `genericWebPackages` 与 handler 查询都有 TTL、`AppIconCache` 96px LruCache、`HyperLog.d` 先判级别再拼串。
- 找到并修掉一处真会拖慢冷启动首条的手活：`ClipboardEventProbe.record` 在 `onReceive` 里、`goAsync` 之前执行，等于在广播主线程上打开一个 SharedPreferences 文件（冷启动时是实打实的读盘），而这只是「记一笔最近收到什么」。
- 顺手把每条广播新建线程换成进程内单线程执行器。以前 `Thread(...).start()` 每条广播建一个线程；而入口限流是按来源算的，两条不同来源的广播会真的并发跑进 `ClipboardTextHandler`——那里的「上一条文本」「按使用次数排好的规则」都是普通字段，并发下既可能重复弹一条通知，也让规则重排白算两遍。单线程执行器让线程只建一次、处理天然串行。
- 补 `ClipboardReceiverWorkerTest`（2 条）：必须用单线程执行器且不再每条广播新建 `Thread`；探针记录必须出现在 `worker.execute` 之后（即不在广播主线程）。
- 单测 530 → 532。

## v1.219

- 自查「代码质量低」：挑调用链最长的一处（提交 → 确认 → 启动 → 回落）逐行看。`PendingJumpCoordinator` 里 `confirm()` 和 `launch()` 各自写了一份几乎相同的 `when (jump)`（Intent / WebView / 系统链接三分支，同样的 `launchAfterClipboardClear` + `recordJump` 回调），两份已经走偏：直接跳那条会先查「目标 App 在这个用户下装没装」，点通知那条不查，同一个系统链接换个入口行为就不一样。
- 抽出唯一分发点 `dispatchJump(context, jump, clearClipboardAfterJump, sourceText, userId, preload)`：两条入口只负责算 `userId`（点击路径还要把 `entry.preload` 传进去复用已解析的 WebView）和决定用哪份原文，三分支逻辑只留一份，系统链接分支的两路都带上「先查是否已装」。
- 行为差异说明：点通知走系统链接时现在也会先判「该用户下是否已装」，未装直接算没打开，不再白起一次特权调用；其余路径行为不变。
- 补 `JumpDispatchSingleEntryTest`（3 条）：`when (jump)` 只允许分发与记录两处、`confirm` 里不得再自己分发、`launchAfterClipboardClear` 的调用点只允许分发函数里的两处。同时把 `NoTriggerTextFallbackTest` 里那条按换行排版匹配调用点的断言改成按实参位次判断（重构后调用点排版变了，原断言会因为排版格式而不是语义失败）。
- 单测 527 → 530。

## v1.218

- 自查「无用代码」：从入口（`App`、`MainActivity`、各 Receiver、hook）反向清点。678 条字符串 **0 条未引用**；39 个 `Config.KEY_*` 全部有引用；`SettingsRepository` 的 92 个方法里查出的 4 个「未被外部调用」都是内部互调（`readJumpNotificationMode`/`mergeKeywords`/`applyDesktopIconComponent`/`desktopIconComponent`），不算死代码；没有未引用的顶层常量与类。
- 真正清掉两处：
  - `UiStrings.jumpNotificationModeFromValue`——只是 `JumpNotificationMode.from` 的一层转发，调用方全都直接用 `from`，从未被调用，连同它的 import 一起删除。
  - `HeadlessWebViewResolver` 与 `RuleBrowserPage` 里的 `shouldOverrideUrlLoading(view: WebView, url: String)` 覆盖。这是 API 24 就弃用的字符串重载，框架在 API 24+ 只回调 `WebResourceRequest` 版，本模块 `minSdk = 33`，这两个方法永远不会被执行；`HeadlessWebViewResolver` 里那处还挂着 `@Deprecated("Deprecated in Java")` 压警告，属于自我维持的死分支。
- 补 `DeadCodeGuardTest`（2 条）：`UiStrings` 不得再出现该转发包装；两个页面不得再覆盖字符串重载。
- 单测 525 → 527。

## v1.217

- 自查「UI 不统一」：全量比对了按钮种类（全 App 只有 `TextButton` 一种，无 `Button` 混用）、写剪贴板的圆角/字号来源（都走 `AppDimens`，无裸 `11.sp`/`RoundedCornerShape(50)` 之类）、颜色（只有主题里那 6 个状态色是字面量，页面无硬编码色）、分组标题（统一 `GroupHeader`）。发现一处口径回退：系统链接详情页在「应用取不到」时自己拼了一段灰色小字当空态——没有标题、留白用的是卡片内边距 `CardInnerPadding` 而不是页面留白 `PagePadding`，和记录页/候选页的「标题 + 说明」两行空态不是一套东西。
- 该空态改走 `EmptyPage`：标题用新文案「应用不可用」，说明沿用原有 `rule_system_empty_description`，留白交回 `PagePadding`。中英文案各补一份 `system_link_app_unavailable_title`。
- 补 `EmptyStateUnifiedTest`（3 条）：详情页 `app == null` 那一支必须走 `EmptyPage` 且不得再出现 `body2` 灰色小字；`EmptyPage` 的标题/说明/按钮三档样式与 `PagePadding` 必须固定；新文案中英两版都在。
- 单测 522 → 525。

## v1.216

- 自查「前后逻辑冲突」：把验证码链路（去重窗口 → 写剪贴板 → hook 拦 `setPrimaryClip` → 回流判定）整条推了一遍。逐点核过 `SmsCodeDeduplicator` 的 30s/15min/60s/10min 四窗口、`PrivilegedClipboard.write` 统一带 `hypercopy:sms-code` 标记与敏感标志、hook 侧 `isSelfOriginatedClip` 先于取文本执行、清空路径写空文本因长度检查被拦下，链路自洽，未发现需要改的行为，本轮**不改功能**。
- 补 `ClipboardLabelInvariantTest`（4 条）：`CLIP_LABEL_TEXT`/`CLIP_LABEL_SMS_CODE` 必须以 `hypercopy:` 开头；`CLIP_LABEL_CLEAR` 必须是空串且两处清空都写成「空 label + 空文本」；两处 `newPlainText` 的 label 只能是这三种之一；`sendTextIfNeeded` 里 `isSelfOriginatedClip` 必须出现在 `extractPlainText` 之前。防止以后新增写入点时漏带前缀，把自家写入回流成一次「用户复制」。
- 单测 518 → 522。

## v1.215

- 清单权限逐条对照真实调用点做了一遍审计：`INTERNET`（IMAP 收信）、`QUERY_ALL_PACKAGES`（图标/应用名/`resolveActivity`，Android 11+ 不加就查不到别的应用）、`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`（Shizuku 监听前台服务，`foregroundServiceType="specialUse"` 已在 service 上声明）、`RECEIVE_SMS`（无 system_server 通道时的兜底）、`RECEIVE_BOOT_COMPLETED`（`BootReceiver` 重排 IMAP 轮询与监听），四条自定义 `signature` 权限分别用在「清空剪贴板 / 触发索引同步 / 写剪贴板 / 注入按键」这四对广播的收发两端——hook 在 system_server 里注册时当 broadcastPermission（约束发送方），App 发广播时当 receiverPermission（约束接收方），uid 1000 在 `checkComponentPermission` 里直接放行，所以系统进程收得到、别的应用收不到。**没有发现多余权限**，未改动清单。
- 新增 `ManifestPermissionAuditTest` 3 条把这份结论钉住：uses-permission 集合必须等于当前名单（多一条就失败，逼着加权限时复审）、四条自定义权限必须是 `signature` 级别、四个 `PERMISSION_*` 常量都真的在 `Config` 里定义。以后要加权限，必须同时改测试并写明理由。

## v1.214

- 「超级岛 + Shizuku + 绕过岛限制」那条路每次发通知都要走一遍断网会话：Shizuku 下 fork 一个 `app_process`、轮询等它就绪（超时 1.5 秒）、发完还要等它退出。收成小岛、再展开是同一条通知在换内容，却照样重走一遍——用户正要点那两个按钮，反而被这个会话挡在后面。新增 `shouldStartIslandNetworkBlock(mode, shizukuMode, bypassEnabled, alreadyPosted)`：只在「这条通知第一次上岛」时断网，`Entry` 加 `posted` 标记，收岛/展开只更新通知不再 fork。
- 新增 `MiuiIslandBlockPolicyTest` 5 条：四条件齐备才断网、收岛/展开不断网、非 Shizuku 不断网、没开绕过不断网、非超级岛模式不断网。

## v1.213

- 删掉 `PendingJumpCoordinator.lastTriggerText`（`@Volatile` 全局兜底原文）。v1.210 把「这次触发的原文」透传到 Intent / SystemLink / WebView 三条跳转路之后，它只剩 `launchAfterClipboardClear` 的默认值这一个读者，而这个默认值本身就是当初误清的根因：WebView 那条路解析要等网页，中间再复制一次基准就被换掉。现在 `expectedText` 改成必填参数，`submit` 里那句赋值一并去掉——清空剪贴板的比对基准只有一处来源。
- 同轮核过 `Entry` 上几个只在某一路用到的字段：`preload`（预建解析，确认时 continueLaunch）、`collapsed`（大岛收小岛）、`choices`（多候选）都有读有写，没有留下没人读的分支，未动。
- 新增 `NoTriggerTextFallbackTest` 2 条：协调器里不再出现 `lastTriggerText`、`launchAfterClipboardClear` 的 `expectedText` 不带默认值且每个调用点都显式传原文。

## v1.212

- 记录页里「启动失败」那条只能复制链接，没有别的出路：用户得重新复制、等岛、再点一次，而失败的原因多半是后台不让起 Activity——记录页本身是前台页面，从这里重试根本不受那条限制。新增 `shouldOfferRetry(result, reason, link)`（只对 `failed` + `launch_failed` 且有链接的记录出现按钮）与 `PendingJumpCoordinator.retry(context, link, packageName)`（按系统链接口径构造浏览 Intent，走 `ActivityLaunchStrategy`，照样认分身用户设置）；`JumpHistoryPage` 的 `HistoryRow` 加了尾部插槽，失败行右侧出现「重试」，点击结果落 toast（已重新发起 / 打开目标应用失败）。启动仍走 `AppIoScope`，不压点击回调。
- 新增 `JumpRetryPolicyTest` 4 条：启动失败且有链接才给重试、目标不接这类链接不给、成功与老记录不给、没有链接不给。

## v1.211

- v1.209 加的「跳转失败把链接放回剪贴板」只在后台记了一行日志：App 侧后台写剪贴板本来就可能被系统拒，还原也失败时链接确实没了，用户那边只看到「点了下没反应」。现在还原失败会在主线程补一句提示（「跳转失败，剪贴板已清空」），还原成功不打扰。新增字符串 `toast_jump_failed_clipboard_cleared`（中英各一份）。
- `RestoreClipboardDecisionTest` 追加 2 条：提示文案两种语言都有、提示只挂在还原失败的分支上（还原成功不弹）。

## v1.210

- WebView 类跳转（解析后才跳）清剪贴板时不带原文，靠 `launchAfterClipboardClear` 的默认值去取 `lastTriggerText`；解析要等网页加载，中间用户再复制一次这个可变字段就被改掉——要么该清的没清（比对不上），要么把用户刚复制的那条当成旧的清掉。现在 `submit`/`confirm` 把 `sourceText` 一路透传到 `HeadlessWebViewResolver`（`resolveAndLaunch`/`preload`/`Preload`/`Resolver`），清空前比对的是这次触发的原文；`launch()` 里 Intent / SystemLink 两路也改成显式传原文，不再依赖可变兜底。
- 新增 `WebViewClearTextTest` 3 条：解析器两处清空都带 `expectedText`、两个入口都收了原文、协调器 WebView 入口都传了原文且直接跳转那条路不再读 `lastTriggerText`。

## v1.209

- 「跳转后清空剪贴板」的清理发生在启动之前（Shizuku 那条路本来就要靠「拉起目标应用」那一下顺手清），于是启动失败时剪贴板已经被清成空：用户最需要这条链接的时刻反而什么都没有，记录里还写着「启动失败」。新增 `shouldRestoreClipboardAfterFailure`，在 `launchAfterClipboardClear` 的回调里按结果补一次还原（`AppClipboard.copyVerified`，label 用 `hypercopy:self`，不会回流成一次复制）。
- 新增 `RestoreClipboardDecisionTest` 4 条（清空过且没启动起来才还原、跳成功不还原、本来不清空就无从还原、收尾路径真的接了还原）。

## v1.208

- 规则编译结果只按「规则列表实例」缓存，而「按使用次数排序」（`orderRulesByUsage`）每次都重建一个新列表：每跳一次 `usageVersion` 就变，下一次复制的列表身份必然对不上，于是**整库八九十条正则重新编译一遍**，几十毫秒固定开销正好压在「复制完等岛弹出来」这条路上。新增按规则实例（`IdentityHashMap`）的二级缓存，重排只是换个容器；规则真被改过时是新实例，自然重新编译，不会拿错结果。列表身份那层缓存保留，规则没动时仍然一次都不用查表。
- 新增 `RuleCompileCacheTest` 2 条（重排后复用同一条规则的编译结果、规则改动后重新编译）。

## v1.207

- 验证码链路原来一律照弹通知，不看通知到底能不能出现在用户眼前。系统层面通知被关时（整个 App 的通知关掉，或只关掉「验证码」这条渠道），`notify()` 依旧成功、系统直接把通知丢掉；如果这时又没开「写入剪贴板」、自动填入也失败（没开 Shizuku/root），超级岛同样出不来——用户能看到的只剩活动记录，体感就是「验证码没来」。跳转链路早就按「权限 + 应用开关 + 渠道」三件事判过能不能发（`shouldPostJumpNotification`），验证码这条没跟上。
- 抽出纯函数 `canDeliverNotification` 作为唯一口径（`shouldPostJumpNotification` 改为直接委托，行为不变），新增 `AppNotificationChannels.canDeliver(context, id)`；验证码处理链在「没填进去 + 没按设置写剪贴板 + 通知发不出去」时退一步把码写进剪贴板，这是唯一还能递到用户手里的手段，且复制别的内容就被覆盖。
- 新增 `NotificationDeliveryTest` 6 条（三项全正常/任一不成立、填进去了不兜底、已写过不重复、发得出去不越权写、三条路都断才写）。

## v1.206

- 应用语言切换在 v1.24 就撤掉了（只跟随系统），但整条读取链一直留着：`Config.KEY_APP_LANGUAGE` / `APP_LANGUAGE_*`、`AppLanguage` 枚举与 `appLanguageFromValue`、`SettingsRepository.readAppLanguage()`、以及 `HyperCopyTheme` 里那层按 Locale 重造 `ContextWrapper` 的包装。危害不是多几行：老设备或那个年代导出的备份里若存着 `app_language = en`，界面会被强制包成英文渲染，而设置里已经没有开关能改回来。整条链删掉，界面回到「跟随系统」。
- 导入备份/恢复默认后 `applyDerivedSettings` 顺手清掉残留的 `app_language` 键，免得旧备份反复把死键灌回来。
- 新增 `LanguageOverrideRemovedTest` 3 条守卫（主题不再重建 Context、配置里没有语言键、仓库只保留清理遗留键那一处）。

## v1.205

- 导入规则包 / 下载云端规则覆盖已有条目时，整条原样替换，连 `enabled` 也换掉了：用户手动关掉的规则（跳错了、暂时不想用）在导入一份新规则包后自己又开起来，而导入的本意只是拿新内容。现在覆盖时开关沿用本地那份（`RuleTransfer.keepLocalEnabled`），内容仍按新的覆盖；`importRules`、`countImport`、`mergeRule` 三处共用同一份判定，确认框里「覆盖 N 条 / 没变化 N 条」与点下去的真实结果保持同口径。
- 新增 `ImportKeepEnabledTest` 5 条（本地停用不被打开、本地启用不被包里停用带走、开关一致时原样、只差开关算无变化、内容变化仍计一次覆盖）。

## v1.204

- 删分组的收尾只删了分组表，组内规则的 `groupKey` 原样留着：界面上按「找不到分组就兜底」显示成「其他」，看着没问题，但库里那条 key 仍指向一个不存在的分组——文案承诺的「组内 N 条规则会移到『其他』」只在显示上成立。后患是：该分组日后被重建（恢复备份、重新导入分组表），这些规则会自己跳回那个组；导出规则包也会把这个悬空 key 带走。新增 `detachGroupKey`（纯函数）与 `RuleRepository.detachGroup(groupId)`，删分组接口成功后走 `RuleMutator` 清 key 并回读列表。
- 新增 `GroupDetachTest` 4 条（组内清 key、别的组与未分组不动、空 id 不动、其它字段保持）。

## v1.203

- 规则编辑器的「模板占位符体检」按编辑器里的**原始行数**数取码正则，而保存时会丢掉空白行、一条不剩时补默认 `.*(.+).*`——两边口径不一致，两种误判都会发生：多留一行空的，`${r2}` 明明取不到值也不报警，存进去就是一条拼出缺参数链接的规则；所有行都空着时，体检又不知道会补默认正则，`${r1_1}` 被误报成序号超范围。新增 `effectiveExtractionRegexes(rows, usesExtraction)`，体检和 `RuleConfig` 构造共用同一份结果。
- 新增 `EffectiveExtractionRegexesTest` 5 条（不用提取、丢空白行、补默认、`${r2}` 不漏报、`${r1_1}` 不误报）。

## v1.202

- `ClipboardFocusRequester.request` 的防抖用墙上时钟算差值：系统校时或手动改时间往回跳一次，`now - last` 变成负数，负数小于 800ms 窗口就等于「刚请求过」——之后每一次复制都被吞掉，直到真实时间追上那个旧值（可能几十分钟），表现是复制链接后一直没反应。改用 `SystemClock.elapsedRealtime()`，并把判定抽成纯函数 `shouldRequestNow(now, lastRequestAt, debounceMillis)`：时钟回退、刚重启（单调时钟归零）都放行，只有真的窗口内才吞。
- 同一文件里前台包缓存的时间戳一并换成单调时钟。
- 新增 `ClipboardRequestDebounceTest` 4 条（窗口内吞、过窗口放行、时钟回退放行、从未请求放行）。

## v1.201

- 跳转历史里的链接原来只存 180 字。历史页点一条记录会把 `link` 复制到剪贴板，淘宝/京东那种带 `ut_sk`、`spm` 长跟踪参数的分享链接经常正好切在半截参数上——复制出去的是一个打不开的地址。上限改到 2048（`clipJumpLink`，抽成不碰 Android 的纯函数），正常长度原样返回、不做任何改写。
- 清掉同文件里两处无用代码：`JumpHistoryRepository.clear()` 从来没有调用方；`JumpHistoryEntry.trigger`（`auto`/`confirm`）只写不读，历史页和活动记录页都没有展示过——字段与两处常量一并移除，旧记录里多出来的 `trigger` 键读取时忽略。
- 新增 `JumpHistoryLimitsTest` 3 条（220 字链接不切、超限才裁、上限明显大于老值）。

## v1.200

- IMAP 登录收到 `NO` 时一律当成「授权码坏了」：首页立刻挂上「授权已失效」，还会弹一条让用户去重新生成授权码的提醒。但 QQ 在连接数超限 `[LIMIT]`、邮箱被别的客户端占用 `[INUSE]`、系统忙 `[UNAVAILABLE]` 时同样回 `NO`——一次服务器忙就要用户白折腾一遍授权码。新增纯函数 `isAuthFailureReply(detail)`：只有明确指向凭据的回复（`[AUTHENTICATIONFAILED]`、`Login fail`、`invalid password`、`授权码` 等）才算授权失败，其余按临时失败处理，等下一轮重试。
- 新增 `MailAuthFailureClassifyTest` 5 条（QQ 授权码错误、中文授权码提示、连接数超限、邮箱被占用、空回复）。

## v1.199

- 验证码通知上「点通知本体只复制」这条路原来不看写入结果：特权写剪贴板失败时（没开 Shizuku/root、appops 拦了后台写）通知照样被撤掉，剪贴板却是空的——用户手里那条码就这么没了，也没有任何提示。同一份通知的「填入」按钮早就按返回值分支（失败留通知 + toast），这里漏了。改为写入成功才撤通知，失败保留通知并提示「复制到剪贴板失败，再点一次试试」。
- 新增 `NotificationCopyGuardTest` 2 条源码守卫（先取写入结果再决定撤不撤；不许再无条件撤）。

## v1.198

- 诊断页「测试」按钮原来在点击回调里同步跑在主线程：读整库规则（磁盘 + JSON 解析）、给「链接」「文本」两档各编译一遍正则、再问一次 PackageManager。规则多时点一下明显卡顿。同卡片里的「交给系统打开」早就挪到 IO 了，这里漏了。改为在 `rememberCoroutineScope` 的协程里用 `withContext(Dispatchers.IO)` 一次算完四档结论再上屏。
- 新增 `RuleTestOffMainTest` 2 条源码守卫（判定必须 `scope.launch` + `Dispatchers.IO`；不许再在点击回调里直接算链接档结论）。

## v1.197

- 规则页合并行的整格开关原来是逐条调用 `setRuleEnabled`：每一条都是一次整库读 + 一次全量序列化写盘 + 一次触发索引同步。网盘类这种一格 9 条的组，点一下开关就写 9 遍盘、让 system_server 重编 9 次触发正则。改成调用批量接口 `setRulesEnabled(ids, enabled)`：一次读、一次写，状态本来就一致的条目直接跳过。
- 新增 `CellToggleBatchTest` 2 条源码守卫（整格开关必须走 `setRulesEnabled`；不许再出现 `cell.rules.forEach { … setRuleEnabled … }`）。

## v1.196

- 剪贴板只有富文本时，hook 侧先从 `href` 里抠出那条链接再转发；抠不到再退回全文第一个非命名空间的网页链接，最后一个链接都没有才按老办法交出整段 HTML。此前注释写着「至少还能从中抽出链接」，实际是整篇 HTML 原样发出去，App 侧取「第一个 http(s) 链接」会拿到 `<html xmlns="http://www.w3.org/1999/xhtml">` 的命名空间，点下去打开一个不存在的页面，顺带每次往广播里塞最多 16 KB 标签。
- 新增 `hook/HookHtmlLink.java`（纯正则、不碰 Android，可 JVM 单测）：`href` 优先、`&amp;` 等基本实体还原、末尾中英文标点裁掉、跳过 `www.w3.org` 命名空间。
- 新增 `HookHtmlLinkTest` 5 条（href 优先于命名空间、实体还原、无 href 时退回全文首个链接、只有命名空间时返回 null、空输入）。

## v1.195

- 热路径上的正则别再每次重新编译：`SmsCodeExtractor.stripSpaces` 每识别一条文本要压两三次空白，`ImapClient` 每封邮件每次轮询要把正文过 7 个正则、每个 Part 的类型参数再编一个、编码词主题再编一个——这些模式都固定，全都提到属性上（参数名那几个用 `ConcurrentHashMap` 缓存，按名字只编一次）。
- `stripSpaces` 从 `private` 放成 `internal`，并补 `SmsCodeStripTest` 3 条：普通空白、零宽字符与全角空格、无空白原样返回，确认提成常量后行为不变。

## v1.194

- 冷启动别再同步读日志：`HyperLog.init` 原来在 `Application.onCreate` 里就把 `hypercopy_log.txt` 整份读进来（上限 240 KB）再按行切一遍，而绝大多数启动根本不会导出日志。现在把读回排到写日志的同一条后台线程的最前面，冷启动不再白等这几毫秒。
- 读回改成异步后会与启动后新打的行抢缓冲：老写法直接 `clear()` 再灌入，会把这期间的新行静默抹掉。新增纯函数 `mergeRestoredLines(stored, current, maxLines)`，旧行在前、新行在后一起裁到上限。
- `HyperLogTailTest` 补 3 条：旧行顺序在前、读回期间的新行不丢、超上限只留尾部。

## v1.193

- 云规则页首屏的顺序反了：网络列表先交给界面，本地簿记（规则库 + 已下载 id / hash / 短信包）随后才补，首帧整屏写着「下载」，几十毫秒后齐刷刷跳成「已安装」，看着像卡了一下，也容易让人以为没装上又点一遍。现在两件事并行取，`installJob.join()` 之后才让列表露面，`loading` 也一起收在最后。
- 新增 `CloudLoadOrderTest` 2 条源码守卫：钉住「并行启动 → 等齐 → 上屏」的顺序，并禁止把簿记刷新挪回 `loading = false` 之后。

## v1.192

- 规则页合并行（一个 App 多条规则）半选时看不出来：行底色只要有一条被勾上就整行铺开，和「整组已选」长得一样，可点击语义是「全选才整组取消，否则补齐」，于是用户点下去想取消，实际又多选了一条。多选态下补一枚「部分选中」标签，判定走新加的纯函数 `isPartiallySelected(selectedCount, total)`，单条规则的格子不挂。
- 新增 `PartialSelectionTest` 3 条：半选成立、全空与全选不成立、单条格子永不成立。

## v1.191

- 特权启动不再冻界面。`RootActivityLauncher` / `ShizukuActivityLauncher` 是同步返回布尔的：里面 fork 一个 shell（`su -c` / Shizuku `sh -c`）再 `waitFor`，超时上限 5 秒。这条路上有两处是从「用户点一下」的回调里直接进的：一是规则编辑器里的「测试跳转」，二是跳转时目标应用不认这类链接、退化成「只把 App 拉起来」的兜底。前者是 Compose 点击回调，后者是岛上/候选页按钮的确认路径——都在主线程，点下去最多僵 5 秒。
- 两处都改成先 `AppIoScope.launch` 再发起启动，结果照旧（`launch` 自己弹 toast 的那句仍在后台线程发，`openTargetAppOnly` 的提示挪回主线程）。
- 新增 `PrivilegedLaunchOffMainTest` 2 条（兜底拉起、规则页测试跳转都必须在后台发起），单测 434 → 436。

## v1.190

- 剪贴板入口的限流改用单调时钟。`BroadcastGate` 判的是「这个来源离上一条过了多久」，却拿 `System.currentTimeMillis()` 算差值；用户把系统时间往回一调，差值变负，`now - last < 1000` 恒成立，这个来源就被一直限流到墙钟追上来为止——那段时间剪贴板监听整个失效，日志里还只说「被限流」，看着像正常的节流。`ClipboardTextHandler` 的去重早就为了这个换成 `elapsedRealtime` 并写了注释，入口这层漏了。
- 顺带给判据加一条边界：只有差值落在 `0..1000` 之内才算「刚来过」。负差值一律按放行处理并重新计时，就算哪天又有人把墙钟传进来，也不会把某个来源永久锁死。
- 新增 `BroadcastGateTest` 2 条（时间往回跳不会把来源锁死、入口限流必须读 `elapsedRealtime`），单测 432 → 434。

## v1.189

- 连着复制两次时，第二次不再被静默丢掉。透明 Activity 在清单里是 `singleTask`：第一次那个还没销毁时又来一次复制，系统不走 `onCreate`，而是把新 Intent 送到 `onNewIntent`——这个方法从来没被重写过。于是第二次的 token 永远没人消费、文本没人读；而这个已经 `handled = true` 的实例就算重新拿到焦点，也会被自己的防重入挡回去。结果就是「复制了，什么都没发生」，日志里连一行都没有。
- 现在重写了 `onNewIntent`：`setIntent()` 换成新那份（不换的话后面读 action/token 还是第一次的），清掉 `handled`，重新校验 token 与 Shizuku 模式；已经在前台就立刻处理，没焦点就等 `onWindowFocusChanged`。动作分发抽成 `dispatchAction()`，两条入口共用一份判断。
- 新增 `ClipboardFloatingReuseTest` 1 条（守 `onNewIntent`、`setIntent(intent)`、`handled = false` 三件事），单测 431 → 432。

## v1.188

- Shizuku 那条「清完再跳」的收尾不再压在主线程上。透明 Activity 清完剪贴板后回调过来时，`clearByApp`（读剪贴板）和 `launch()`（过 binder 起 Activity）都是在主线程上直接跑的；超时那条路更明显——等满 1.2 秒后，清空和启动仍然全在主线程里做。这个文件开头就写着「主线程上不许等」，实现只在入口处挪到了后台，收尾这一段漏了。现在两条路的收尾都交给 `clearHandler`。
- 同一处还补了一次性闸门：回执和超时是两条独立来源，谁先到都可能，原来用一个普通布尔量挡，现在换成 `ClearOnce`（`AtomicBoolean`），并发抢也只有一条能通过，不会出现一次复制跳两遍、历史里记两条。
- 新增 `ClearOnceTest` 2 条（只有第一次能拿到、8 线程并发只有一个赢家），单测 429 → 431。

## v1.187

- 「换一个目标」页不再把新链接的候选摆给旧页面。候选页是带着「这次跳转的 id」开的，但 `peekChoices()` 原来不看这个 id，直接返回当前挂着的那条：页面开着时又复制了一条新链接，岛已经被新的顶掉，这一页显示的是**新链接**的候选，点下去 `confirm` 却拿旧 id 比对成「已过期」——看着有三条候选，点哪条都说过期。现在带上 id 比对（`jumpChoicesMatch`），对不上就返回空，页面落到它本来就有、文案也正好对得上的空态「这条链接的候选已经过期」。
- 带 id 为 0 的旧通知（老版本 PendingIntent、或页面自己兜底问当前那条）仍按放行处理，行为和以前一致，不会把老入口变成死路。
- 新增 `PendingStateTest` 3 条（id 相同、被新链接顶掉、页面没带 id），单测 426 → 429。

## v1.186

- 多选条的动作按钮不再四个挤一行。原来「启用 / 停用 / 批量换应用 / 移动」各占 `weight(1f)` 平分一行，360dp 屏上每个只剩七十多 dp：中文「批量换应用」五个字、英文「App for all」比这还长，结果要么折成两行把按钮撑高、要么被截成「批量换…」。文案本身不能缩——批量条写「批量换应用」正是为了让用户分清「改这一批」和单条卡上的「改应用」。改成一行最多两个（启用/停用一行，换应用/移动一行），每个按钮拿到半屏宽；最后一行只剩一个时用等宽占位补上空位，按钮宽度才和上一行对得上。
- 分行逻辑抽成纯函数 `bulkActionRows()`（`ui/components/BulkActionRows.kt`），新增 `BulkActionRowsTest` 3 条（四个动作切两行、三个动作末行单元素、空列表不产出空行），单测 423 → 426。

## v1.185

- 首页「跳转通知」那一行不再固定绿勾。它原来写死 `ready = true`，于是把跳转通知关成「不提示」时，界面上是绿勾配着「不提示」——读起来像「跳转通知一切正常」，用户回头排查「复制链接怎么没弹提示」正好被这一行骗过去。现在 `None` 走中性色（这是用户自己的选择，不该报警），其余模式仍算就绪；新增 `JumpNotifyTone` 与 `jumpNotifyTone()`，`RequirementRow` 多一个 `neutral` 参数。
- 顺带核了记录清理那条线：`EventLogRepository` 的 3 天窗口在 `record`/`read`/`load` 三处都走同一个 `retainWithinWindow`，`trimToLimits` 的验证码保底只对「条数超限」生效、不会把更早的真实记录一起压掉；`JumpHistoryRepository.read()` 也带同一条 3 天窗口，「未识别」计数与记录页筛选共用 `isCodeMiss()`。这块没找到要改的地方。
- 新增 `JumpNotifyToneTest` 3 条（关掉是中性、普通通知就绪、实况与超级岛就绪），单测 420 → 423。

## v1.184

- 方括号里写的是模板标签时，别再把它当公司名。`【验证码】4821`、`【校验码】771234` 这类模板（v1.183 起能正常取码）会让签名解析把「验证码」本身当成来源：活动记录来源显示「验证码」，通知文案变成「来自 验证码 的验证码已复制」。新增 `looksLikeTemplateTag()` 与 `TEMPLATE_TAG_WORDS`，命中关键词词表里的标签就当作没签名，退回发送方尾号（邮箱仍是「QQ邮箱」）。
- 新增 `SmsCodeExtractorTest` 2 条（模板标签不算公司名、真正的公司签名照旧），单测 418 → 420。

## v1.183

- 模板把关键词包在括号里时，「紧跟关键词」这条最准的规则直接失效：`【验证码】4821，订单号 903412` 里 `】` 挡在中间、`isGap` 不认，于是退回打分，6 位订单号稳压 4 位真码，用户拿到一个能提交但永远不对的数字。现在 `GAP_SEPARATORS` 收进了 `】」』）)]}》>` 这组闭合括号和引号，`验证码（123456）`、`「验证码」：771234` 也一并按紧邻取。
- 关键词表补 `授权码` / `授权代码` / `授權碼` / `授權代碼`：银行、支付类短信常用「授权码」而不用「验证码」，之前整条认不出来。
- 新增 `SmsCodeExtractorTest` 5 条（方括号包住、圆括号包住、引号加冒号、授权码、繁体授权码），单测 413 → 418。

## v1.182

- 英文关键词改成整词匹配。`code` 之前按子串找，`postcode`、`barcode`、`zipcode`、`encode` 里的 `code` 也算命中：一封普通物流邮件「delivered to postcode 200433」里的邮编，会被当成「紧跟在 code 后面」的验证码写进剪贴板、弹上岛、再自动填进输入框。现在左右两边都紧挨着字母就不算这个词真出现过。
- 补 `codes`、`passcode` 两个英文关键词（整词判定会把这两个词里的 `code` 挡掉，不补就漏取）。中文关键词不受影响。
- 新增 `SPLIT_GROUP` 与 `pickSplitAdjacent()`：`Your code is 12 34 56` 这种「两三位一段」的拆法原来靠「去掉全部空白再看一遍」凑过去，英文在那条路上会被黏成一整句、整词判定就失效了，现在直接在原文上认这种分段形状。
- 新增 `SmsCodeExtractorTest` 6 条（邮编不是码、条码不是码、整词 code 仍认、复数 codes 认、passcode 认、中文关键词不受整词限制），单测 407 → 413。

## v1.181

- 填入成功后撤验证码通知改成「只撤挂着的就是这条码的那条」。通知只有一个 id（`1201`），短信和邮件共用：两个站点几秒内各发一条码时，B 填进去了会无脑 `cancel`，把还没用的 A 一起撤掉，用户看着通知消失、手里那条码也没了。现在通知侧记着当前挂的是哪条码，撤之前先比一次，不是这条就留着。
- 新增 `SmsCodeNotifier.cancelAfterFill()` / 纯函数 `shouldCancelPostedNotification()`，`SmsCodeDispatcher` 与 `SmsCodeFillReceiver` 三个撤通知点全部改走新入口。
- 新增 `CodeNotificationCancelTest` 4 条（挂的是同码才撤、挂的是别家码不撤、没有通知在挂不撤、空码不撤），单测 403 → 407。

## v1.180

- 修「导出日志永远是空的」：日志以前只存在内存缓冲里，进程一被系统回收就全没了。而用户发现异常、打开 App 去导日志时，进程往往正是刚被重建过的那个——导出来就是 `# level=2 lines=0`，明明出了问题却什么都没留下。昨天那份「复制链接后收到验证码」的日志就是这么空掉的，只能靠代码复现去猜。
- 缓冲同时落到 `files/hypercopy_log.txt`：每次记日志追加一行，文件超过 240 KB 就从尾部裁一次（只留最后一个完整行之后的内容），启动时读回最近 500 行。所以导出的日志能接上上一次运行，跨重启不再断片。
- 写盘放在单独的守护线程上，复制这条热路径不会因为写文件卡一下；写失败一律吞掉，日志不该把主流程带崩。
- 另外交代一句：`# level=2` 说明日志级别本身是开的（调试级），空文件不是「没开日志」，是「缓冲已经随进程没了」。
- 单测 397 → 403（读回时行数不够全拿走、超出行数只留尾部、空行不占名额、未超长原样返回、裁剪从整行开始不留半行、裁剪不会变多）。

## v1.179

- 修验证码把**链接片段**当成码：`【淘宝】验证码：请查收。详情 https://m.tb.cn/h5Gk9QpLzA2` 这种短信，短链路径本身就是 4~24 位字母数字，形状和验证码一模一样，又正好紧跟在「验证码：」后面，于是被取出来写进剪贴板、弹到岛上，还会自动填进输入框——用户粘进去永远提示错误。复现出来就是 `h5Gk9QpLzA2` 这种东西。
- 提取前先把链接整段收掉（带协议的、`www.` 的、短信里最常见的裸域名 `m.tb.cn/xxx` 三种写法）。链接里唯一真正算码的写法是 `?code=887766` 这类显式参数（邮件按钮就是这么带码的），所以有它就换成 ` code 887766 ` 交给紧邻规则，没有就换成一个空格。
- 顺带保住原有判断：正文里另外写着真码（`验证码 482913，详情见 https://…`）、被空格拆开的码（`验证码 7 9 4 7 0 6，详见 https://…`）照旧认得出来。
- 单测 391 → 397（短链路径不当码、链接里的裸数字不当码、裸域名短链、正文另有真码、拆开的码、英文链接后紧跟）。
- 另外说明这次的两份附件：日志导出是空的（`# level=2 lines=0`），所以没法从日志确认当时那一下走了哪条路；原因是日志只存在内存缓冲里、随进程重启清空，而导出时 App 往往刚被系统重建过。这个「导出永远是空」的问题记在下一轮。

## v1.178

- 修规则编辑器保存时把两个「没有入口的字段」重置了：编辑器保存是当场 `RuleConfig(...)` 新建一条，只带回了 id、分组、层号。构造默认值里 `enabled = true`、`createdAt = 当前时间`，于是——
  - 一条**已停用**的规则，进去改个名字或修个正则再保存，会悄悄变回启用，开始参与匹配和跳转。用户以为自己只是改了措辞。
  - 创建时间被刷成「刚才那一下」。而「重复项清理」正是按创建时间留最早的那条：用户刚改好的那条反而成了最新的，点「停用重复项」时被停掉的是它，不是那条真正老的重复规则。
- 两处都不给任何提示，属于「保存完状态自己变了」这一类，界面上永远看不出来，只能从代码里补。
- 新增 `RuleConfig.withPreservedAuditFields(original)`：编辑时把 `enabled` 与 `createdAt` 原样带回去；新建规则（original 为空）不受影响，照用构造值。
- 单测 387 → 391（停用状态保持、创建时间保持、新建不受影响、其它字段仍取编辑器里的值）。
- 另外交代一下本轮预告的「saveRule / mergeRule 是否一致」：查完确认两套写入的分工是清楚的——`saveRule` 只认 id（编辑器改的就是同一个 id），`mergeRule` 多了内容判重（云端下载可能拿到另一份 id），重复保存也有「仍要保存」确认，没有该改的地方。真正漏的是上面这两个字段。

## v1.177

- 修规则页合并行的「停在半路」状态看不见：同一个 App 有多条规则时列表折成一行，这一行的开关只看「有没有一条是启用的」。三条里停了两条，行照旧全亮、一枚标记都没有，和三条全开长得一模一样——要展开才知道有两条其实不干活。用户以为自己一直在用三条规则，实际只有一条在跑。
- 「是否只有部分停用」收进纯函数 `isPartiallyDisabled(enabledCount, total)`：单条、全开、全停都不算，混合才算；单条规则永远不会冒出「部分」。
- 行上补一枚「部分停用」小标签，和原有那枚「已停用」共用同一份样式（抽成 `RuleStateTag`），两种状态不会长得不一样。
- 新文案 `rule_tag_partial_disabled`（部分停用 / Partly off），中英都补。
- 单测 382 → 387（全开、全停、混合两种、单条、空行）。
- 另外交代一下本轮预告的「多选态与逐条操作是否一致」：查完确认这块已经站得住——批量启用/停用、批量换应用、移动到分组三个动作都会清空选择并给回执，快筛在多选态下刻意让「启用/停用」两档失效（避免刚停用的行当场消失、批量动作落到看不见的规则上），判重也早就收进了 `RuleDuplicates` 一份。真正缺的只是上面这个「部分停用」的可见性。

## v1.176

- 修诊断页「通用测试」的链接档测的不是跑的那条路：它用的是仓库里另写的一个简化版（取第一条「启用 + 命中 + 目标已安装」的规则），而真复制走的是 `resolveRuleCandidates`。两处结论有两处会不一样——通用浏览器兜底规则本该给专属 App 让位（淘宝短链只给淘宝），解析型规则提取不到捕获组时本该当没命中、继续往下退让；简化版这两条都算「命中」。用户照着诊断结论去查，查的是另一条路。
- 链接档改调 `resolveRuleCandidates(..., limit = 1)`，并把「哪些包算通用浏览器」用运行时同一份 `SystemLinkHandler.isGenericWebPackage` 传进去，浏览器让位和提取失败退让都不用再各判一次。
- 顺手删掉那个只被测试引用的 `findRule`：留着就是第二个真相来源，早晚再漂一次。缓存测试改用同一函数（`limit = 1` 取第一条），断言一条没少。
- 新增源码守卫 `RuleTestPathSourceTest`：诊断页链接档必须调 `resolveRuleCandidates`、不许再出现 `findRule(`，并且必须把浏览器判定传进去。
- 单测 380 → 382。
- 另外交代一下上轮预告的「诊断页链路结论和首页对不对得上」：查完确认不成立——诊断页那张卡说的是「规则链路（排序、洗参数、正则编译）」正常，本来就不宣称端到端可用；首页新增的「模块未连接」也不与之冲突。所以这轮落到同一块区域内真正会误导人的地方。

## v1.175

- 修首页顶卡的绿灯说错了事：Shizuku 模式下「工作中 / 模块服务已连接」只看 Shizuku 有没有授权，完全不看模块自己连没连上。可读剪贴板的不是 Shizuku，是 system 进程里的 hook——模块没在 LSPosed 里启用、或作用域被撤掉时，授权照样在，顶卡照样全绿，实际一个字都不会被处理。root 模式一直是「模块连着 + 有授权」两个都要求，只有 Shizuku 这条路少了一个前提。
- 判定收进 `isMonitorActive(permissionGranted, moduleConnected)`，两种模式共用一个口径：授权与模块连接缺一不可。
- 权限要求卡里「模块连接」这一行原来只在 root 模式显示，Shizuku 模式整行都不出现，用户就算注意到红灯也找不到是哪一环断了。现在两种模式都摆这一行，点一下直接进 LSPosed 管理界面。
- 未激活时的副标题原来一律写「模块服务未连接」：模块明明连着、只是没给授权时这句话就是错的，人会跑去 LSPosed 里翻半天。改成 `statusSubtitleRes` 按真实原因说：模块没连上就说模块，模块连着就说权限不足。
- 单测 373 → 380（判定真值表四条、未激活时副标题指缺项、电池告警优先于「已连接」、没在跑时电池不抢话）。
- 另外交代一下上轮预告的「权限被中途收回」：查完确认这条链路上没有值得改的地方——授权被撤后 `ShizukuPermission.isGranted()` 立刻为假，首页 ON_RESUME 会重读，通知里的状态也由监听器自己翻；真正对不上的不是权限，而是上面这个「模块没连上」的前提，所以这轮改在这里。

## v1.174

- 修「超级岛」这件事两处判定不一样：验证码那侧会先问 `MiuiDevice.supportsFocusNotification()`，跳转这侧从来不问。于是在非小米机型（或刷了非 MIUI 的包）上，设置里照样能选「超级岛」，首页还写着「跳转确认：超级岛」，实际那套 `miui.focus.*` 参数被系统整段忽略，用户拿到的只是一条顶着常驻标记的普通通知——设置看着生效了，岛永远不出现。
- 判定收进一个纯函数 `effectiveJumpNotificationMode(mode, islandSupported)`：不支持就把「超级岛」当「实时通知」走。仓库的类型化读法 `readJumpNotificationModeSetting()` 直接套这一层，渠道选择、岛参数、断网绕过、三段时限因此全部按同一套走，不用在每个使用点各判一次。
- 设置页的提醒方式下拉在不支持的机型上不再出现「超级岛」这一项（和验证码岛那条开关同一个口径：按机型隐藏）。显示名仍然走全量列表，历史存下的值不会在界面上被说成「不提醒」。
- 首页和设置页原来各自用 `jumpNotificationModeFromValue(readJumpNotificationMode())` 自己转一次枚举，绕过降级；现在统一读 `readJumpNotificationModeSetting()`，界面显示和实际行为不会再分叉。
- 单测 370 → 373（不支持的机器上降级、支持的机器上照旧、其余三种方式不受机型影响）。
- 另外交代一下上轮预告的「设置改完首页会不会停在旧状态」：查完确认不会——首页在 Pager 里，离开即销毁重组，回来时 `LaunchedEffect` 会重新读一遍状态；从系统设置、邮箱页返回还有 `ON_RESUME` 兜着。这条方向没有值得改的东西。

## v1.173

- 修「邮箱验证码悄悄停了」：IMAP 授权码失效（改过 QQ 密码、网页上重新生成过授权码）后，后台每一轮都在失败，一封码也收不到。原来告知用户的唯一手段是失败状态翻转时发的那一条通知——通知被关掉、或「邮箱验证码」那条渠道被单独关掉，这件事就彻底没有出口，界面上别处也没有痕迹，用户只会觉得「最近怎么没验证码了」，翻遍设置也找不到原因。
- 现在首页会直接摆一行「邮箱验证码：授权失败 / 授权失败，请重新生成授权码」，点一下进邮箱验证码页去换授权码。用的是邮箱页同一份状态（`readMailStatus`）和同一组文案，不另算一遍。
- 只报授权失败这一种：网络失败下一轮会自动重试、状态会自己回到 ok，摆一行只会让人以为要手动去修。
- 顺手收掉首页对两个总开关的重复读取：短信/邮箱开关同一次快照里各读一遍，后面几处直接用，不再反复查 prefs。
- 单测 366 → 370（开着才提醒、没开不提醒、网络失败不提醒、正常与未配置都不提醒）。
- 另外交代一下上轮预告的「验证码侧没有通知前置判断」：查完确认那条担忧不成立——码在发通知之前就已经进了剪贴板和活动记录，通知发不出去时码不会丢，因此没动发送端；真正会丢的只有「授权失效」这件事件本身，所以这轮改在那里。

## v1.172

- 修首页「通知权限」那一行答错了问题：它只问应用级总开关，可发送端是按渠道判的——用户把「跳转提醒」那条渠道单独调成「关闭」，总开关仍是「已授权」，首页照旧打勾，通知一条也出不来，用户只能反复开关总开关、越试越糊涂。
- 现在这一行答的是「提醒真能弹出来吗」：应用级开关之外，再看当前设置下真会用到的那几条渠道（跳转提醒按所选方式对应的那条、短信验证码、邮箱验证码），有一条被关就把那条渠道的名字写出来，并给出「已授权，但「××」这条渠道被关闭」。
- 只查真会用的：提醒方式选「不提醒」时不拿跳转渠道报假警；短信/邮箱开关关着时同理。渠道一次都没建过（`getNotificationChannel` 返回空）按默认重要性算，不算被关；渠道只是被静音（低重要性）仍会落在通知栏，也不算被关。
- 渠道显示名走 `AppNotificationChannels.nameRes`，和系统设置里看到的名字是同一份，免得首页自己再写一套中文名。
- 单测 360 → 366（用到的渠道按顺序给出、全关时不查渠道、关掉的那条被认出、未建渠道不算关、正常渠道不算关、静音不算关）。

## v1.171

- 修诊断页「系统链接」测的不是你以为的那份设置：这一栏显示「可交 user N」、点下去也真会往那个用户空间发链接，但它读的是**分身检测**的用户号，而复制链接时真正决定交给哪个用户的是「系统链接」自己的设置（`SystemLinkHandler` 读 `systemLinkUserId`）。两个设置填得不一样时，诊断页测出来的结论和实际行为对不上——诊断本来就是拿来排查的，测错了比不测更误导。
- 修法是让 `DiagnosticsConfig` 读同一个键；顺手在那一行写清「为什么必须是这个键」，这类复制上一行改一半的写法最容易再犯。
- 新增一条守源码的单测：诊断配置里的 `systemLinkUserId` 必须来自 `readSystemLinkUserId()`，不许再出现 `readClonedAppUserId()`——读错了界面不会报错，只能靠测试盯。
- 单测 359 → 360。

## v1.170

- 修「绕过超级岛限制」这个开关只在跳转岛时露面：它其实同时管着验证码岛——`SmsCodeNotifier` 发岛通知前也读这一项。于是只用验证码岛、跳转提醒保持默认「无」的人，在会拦第三方焦点通知的机器上既看不到岛，也在设置里找不到这个开关，只能以为功能坏了。现在只要验证码岛真的会走（短信开关开着、写剪贴板关着、验证码岛开），这一行就露出来；仍然是 Shizuku 模式才显示，因为它要靠断网跑 app_process。
- 显示条件从「两处各写一遍」收成一个纯函数 `shouldShowIslandBypassSwitch`，判断口径写在注释里，和 `SmsCodeDispatcher` 决定要不要走岛的条件对齐。
- 单测 355 → 359（跳转岛在 Shizuku 下显示、只开验证码岛也显示、三种不提醒方式下都不显示、LSPosed 模式下一律不显示）。

## v1.169

- 通知渠道只在「真发第一条通知」时才建：刚把跳转提醒从「无」切成「超级岛」的人，转头去系统设置里想单独调这条提醒，列表里根本没有它，只看到上一次用过的那个旧渠道——看起来像切换没生效。现在选中哪种方式就把对应渠道建出来，系统列表里看到的就是当前正在用的那条。
- 渠道映射原来是「按字符串比，剩下的全当实时通知」：`none`、空串、写错的值都会落到实时渠道上，等于给「不提醒」也建渠道、还可能往里发通知。现在改成按提醒方式的枚举穷举，四种取值必须各自写在代码里，漏一种编译就过不去。
- 修「刚关掉提醒又冒出一条通知」：岛挂着的这几秒里把提醒改成「无」，收岛/展开这两个定时回调会按新方式重发一遍——原来会发成一条普通通知。现在没有渠道就什么都不发，已经挂着的那条交给过期定时器收走。
- 顺手修渠道登记的一处误判：拿不到 `NotificationManager` 时它仍把渠道记成「已创建」，这个进程里再也不会重试，现在拿不到就不记。
- 单测 352 → 355（补上提醒方式与渠道的对应关系：四种方式各归各的渠道、不提醒没有渠道、四种渠道互不重复也不与验证码/前台服务撞车）。

## v1.168

- 修一处「单测守着一份实现、线上跑着另一份」：删规则后清理命中计数，仓库里那个纯函数 [pruneUsageCounts] 有 3 条单测钉着，但生产代码从来没调过它——`retainOnly` 里另写了一个 while 循环在做同一件事。测试全绿等于没验证线上那段代码，改坏真实现也不会红。现在 `retainOnly` 直接调那个纯函数，剪枝口径只剩一份。
- 顺带交代影响面：这个口径错了的后果是诊断页「历史命中」里混进已删除规则的计数，以及「同层按频率排序」被不存在的规则占位——界面看着正常，错得没有报错。
- 全仓扫了一遍同类问题：main 源里只被单测引用的顶层函数只有这一个，其余纯函数都有真实调用方。单测 352 → 352（这次是把已有测试接到线上实现，没有新增用例）。

## v1.167

- 取码正则没有捕获组时，保存前就拦下：`.*`、`https?://.*` 这类写法编译得过、看着也像正经正则，但产不出 `r1` 这类参数键，引擎会直接当「没命中」——规则在列表上还是绿色「启用」，复制链接却永远没反应。现在提示一句「用括号圈出要带过去的那一段」再让用户改。
- 判定口径和引擎对齐：只要多条取码正则里有一条带捕获组就能取到参数，只有全部都没组才算问题；前瞻 `(?=…)` 不算捕获组，命名组 `(?<id>…)` 算。
- 和「正则写不通」分开报：编译错误说第几条、错在括号还是转义；这一条说的是写通了但取不到值，属于两种不同的改法。
- 单测 348 → 352（捕获组计数、多模式取其一、空串放行）。

## v1.166

- 「先用无头 WebView 解析一跳」的规则以前整类不给候选：命中的那条之外，同一条链接还能去哪个 App，候选其实已经算出来了，却在调起岛之前被丢掉——岛上只有一个按钮，候选页也是空的。现在这条路径和直接发 Intent 的规则一样带候选。
- 顺带补上同类规则进不了候选的原因：候选构造只认「直接发 Intent」和「直接打开」，遇到走 WebView 解析的规则一律跳过。现在它按「解析后再跳」的形式占一个候选位。
- 候选条数上限原来在两个文件里各写一份 `3`，只靠一句注释提醒「改一处记得改另一处」。收进 `Config.MAX_JUMP_CHOICES`，解析和界面截断共用同一个数。
- 单测 348 → 348（改动在写文件、发通知这一层，没有新增纯函数）。

## v1.165

- 活动记录补上「启动失败」：跳转历史那边一直记着结果和失败原因（跳转失败 · 系统拒绝了启动请求），而活动记录只有一条「命中规则」——同一次失败，一张表是红的、另一张是绿的。现在启动失败同时写进活动记录，带「规则名 → 目标应用」，两张表对同一件事给出同一个结论。
- `EventKind.LaunchFailed` 以前只出现在标签和配色映射里，全项目没有任何一处产出它，属于「界面上永远看不到的那一档」。现在它有了真实来源。
- 记事件与记跳转历史放在同一个后台任务里，失败也各自兜住，不会因为一张表写不进去影响另一张。
- 单测 348 → 348（改的是落库时机，没有新增纯函数）。

## v1.164

- 修超级岛/通知「展开后换了句话」：展开态的正文一直写死成「点击“跳转”以进入应用」，而多候选时按钮上写的是应用名（淘宝、Edge），展开看到的那句等于在教用户点一个不存在的按钮。现在展开态直接用这条通知自己的正文（规则名 · 共 N 个目标）。
- 修单目标通知「点正文没反应」：多候选时点正文会打开候选页，收成小岛时点正文会重新展开，唯独只有一个目标时正文没有点击目标——常驻通知点上去毫无反应，和右边那个按钮做的是同一件事却两种结果。现在点正文直接跳。
- 「收成小岛就不挂按钮」这个判断原来在实现里又写了一遍，而 `JumpNotificationContent.showActions` 这个字段只有单测在读。现在实现改成读它，同一件事只剩一处定义，单测锁的行为和线上行为对上了。
- 单测 348 → 348（这一版改的是通知组装，没有新增纯函数）。

## v1.163

- 图标语义全过了一遍。底栏三个入口里，「首页」用的是备份图标（一个纸箱）、「规则」用的是录音图标；设置页里「隐藏桌面图标」也用录音、「剥追踪参数」用删除、「使用频率排序」用刷新、「关于」用社区、「诊断」用搜索、「邮箱验证码」用转发。这些不是风格差异，是看图标会误解入口的类型，逐个换成对得上的：首页/规则列表、邮件、短信、权限锁、黑名单、筛选、排序、隐藏、最近、信息、解锁、分屏、报告、笔记、扫描。
- 底栏的 `62dp / 7dp / 12dp` 三个裸值收进尺寸令牌（`DockHeight` / `DockVerticalInset` / `DockElevation`），内层标签的圆角改由同一个内侧留白推出，改高度不再要翻两处算法。
- 修一处自相矛盾的长度上限：广播入口闸门写死 8KB，而 hook 与处理侧的上限都是 16KB——8–16KB 的文本被 hook 送出来了、处理侧也愿意收，却在闸门被静默丢掉（只有调试日志留一行）。现在三方共用 `Config.CLIPBOARD_TEXT_MAX_LENGTH`。
- 修「解析不到跳转参数」全程静默：这类规则（先跟一次跳转再拼参数）解析失败时，活动记录里已经写着「命中规则」，实际什么都没打开、也没有任何说明。现在记一条「解析失败 · 规则名」，并退到「交给能打开这条链接的 App」——链接至少能打开，而不是石沉大海。
- 无头 WebView 解析超时（或上一次解析还占着实例）按原链接打开这条兜底路径，以前完全不留痕：活动记录看起来像解析成功。现在补一条记录，能看出这次是按没解析过的短链打开的。
- 单测 343 → 348：入口闸门的四条边界（正好到上限、超一个字符、同来源 1 秒内、来源表淘汰）钉住，长度上限再改错就会红。

## v1.162

- 移除「点链接时弹玻璃菜单」以及整条点击拦截链路。它要求把微信、QQ 这些来源应用逐个勾进 LSPosed 作用域，才能在那个进程里装 hook；为了一个可选功能去动作用域，代价和心智成本都不划算。
- 一起撤掉的还有：模块默认作用域里多出来的十个应用（`scope.list` 回到只有 `system`）、设置页开关、诊断页的「点链接拦截」一行、以及宿主进程侧的 remote prefs 同步。剪贴板那条链路完全没动。
- 也就是说，v1.159 到 v1.161 新增的这些东西全部回退，模块回到「只作用于系统进程」。之后要再做类似的事，得先想清楚怎么不打扰用户的作用域。
- 单测 348 → 343（删掉随功能一起消失的 5 条）。

## v1.161

- 修点击拦截「开了没反应」的根因：模块的默认作用域里只有 `system`（剪贴板 hook 需要），所以除了系统进程，别的应用里根本没有模块代码。现在按参考项目的做法，把微信、QQ、TIM、钉钉、微博、小红书、知乎、酷安、Telegram、Chrome 预置进默认作用域，装上模块就自动勾上，不用手工加。
- 作用域里多了十个应用，等于十个进程会加载模块；所以开关关着的时候不再直接挂 hook，只挂一个配置监听就收工。你在设置里打开开关，已经起来的这些应用会就地补装 hook，不用重启应用。
- 设置项和诊断页的说明跟着改：不再让你「先去 LSPosed 勾一下」，改成「常用应用已预置，个别没生效的再去勾」。老用户升级后作用域是固化的，那一段仍然适用。
- 单测 348 → 348。

## v1.160

- 修 v1.159 的玻璃菜单位置：面板的圆角和模糊层原来设在窗口那一层，结果整块屏幕罩上一层毛玻璃、内容还贴在屏幕顶上。现在窗口只做「全屏透明、点空白关闭」，玻璃是贴底的一张卡片，模糊被圆角裁住。
- 修切开关时的主线程读盘：`读开关 → 立刻同步给宿主进程` 这条路径会在主线程把规则文件读一遍，规则多的配置能明显卡一下；现在丢到后台线程，开关手感不受规则条数影响。
- 诊断页新增「点链接拦截」一行：显示开/关，并写明「没勾进 LSPosed 作用域的应用照旧直接跳转」——这条链路的坑基本都在这里，摊开写省得翻日志。
- 拦截判断里把「非主线程」提前到规则匹配之前，非主线程的跳转不再白白跑一遍正则。
- 单测 348 → 348（这版是修 bug 和补可观测性，没加新逻辑）。

## v1.159

- 新增「点链接时弹玻璃菜单」（设置 → 点链接时弹玻璃菜单，默认关闭）：在应用里点开一条链接时，先弹出一块液态玻璃菜单，让你选用哪个 App 打开、原样交给系统，还是只把链接复制走。
- 玻璃底不是系统窗口模糊：把宿主窗口此刻的画面按 1/3 分辨率重绘一遍再加高斯模糊，铺在面板下面。所以不申请任何额外权限，省电模式下也不会退化成一块死白。
- 候选直接来自现有规则：一条 URL 命中哪条链接规则的触发正则，那条规则的目标应用就进菜单，顺序去重、最多 6 个；一条都不命中就完全不打扰，照旧直接跳转。
- 只在「真手点」的时候拦：非主线程发起的跳转、最近 4 秒内没有触摸事件的跳转、非 http/https、带显式组件的跳转一律放行。程序化跳转是最容易被误拦的一类，宁可漏也不误伤。
- 这条链路跑在来源应用自己的进程里，模块原来只作用于系统进程；要生效得在 LSPosed 里把想拦的应用也勾进作用域，设置项的说明里已写明。
- 菜单里选「复制链接」时按自家剪贴板标记写入，不会反过来再弹一次「发现链接」的岛。
- 单测 343 → 348。

## v1.158

- 云规则「下载全部」不再把你删过的规则装回来：手选删除一条云端规则时把它的 stableId 和名字记进 `cloud_ignored.json`，之后批量下载按名册跳过。自己写的规则（随机 UUID）不记，删了就是删了。
- 云规则列表多一条「已忽略 N 条你删过的规则 · 恢复」：批量下载被跳过时能一眼看出是故意没装、不是漏装；点恢复即清空名册，可以重新下载。名册按分类记，切到「验证码」只说这一分类下被忽略了几条。
- 单条手动点下载会把这条从名册里划掉（你的显式动作优先）；「恢复上次清空」带回来的云规则同样会从名册移除，不会出现「本地装着、云端还说你删过」。
- 批量汇总补一档：全被名册挡掉时说「这 N 条你删过，没有再装回」；混着装的批次在末尾追加「另有 N 条你删过，没有装回」，被挡掉的绝不计入失败数。
- 单测 334 → 343：名册取舍 3 条（只认 cloud_ 前缀、空集合、重复删除去重）、批量过滤 4 条（部分跳过、空名册、全跳过、分类前缀不串）、汇总文案 2 条（全忽略、忽略不影响「已添加 / 已是最新」判定）。

## v1.157

- 修掉「网页类跳转」的记录失真：这类落点（小红书、淘宝短链之类要先解析真实地址的）以前在解析之前就先写一条「跳转成功」，目标没起来、解析超时也照样是绿的。现在等真正启动完再落记录，和 App 跳转、系统链接两个入口同一个口径。
- 同时修掉一处重复启动：网页解析完成前点了确认、解析完成后又触发一次，理论上会把目标应用启动两遍；现在启动一步加了原子守卫，只走一次。
- 跳转记录落库挪到后台线程：不需要清剪贴板时回调是同步的，读整份记录、整份写回、再查一次目标应用显示名，全压在点击回调（主线程）上。现在统一丢给跳转通知的后台线程。

## v1.156

- 跳转模板里写错占位符不再是静默失败：引擎认不出的 `${...}` 会被清成空串，点跳转只会打开一个缺参数的地址，界面上什么都不提示。现在保存规则时会检查模板里「一定取不到值」的占位符并提示——变量名拼错（`${urll}`）报「不认识」，序号越界（只填一条提取正则却写 `${r2}`、只有两组却写 `${r1_3}`）报「取不到内容」。
- 校验只判定确定性问题：提取正则本身编译不过时组数未知，跳过不误报；`input`、`redirectUrl`、`code` 与 `raw:`/`url:`/`urlenc:` 前缀照常认。
- 只提示不拦保存（可选参数本来就可能留空），新增 `templateIssues` 纯函数与 6 条单测，330 → 334。

## v1.155

- 规则页多选后的「启用 / 停用」是三种批量动作里唯一不给回执的一个：点完列表一收，实际改了几条、有没有改（选中的刚好都已经是这个状态）全看不到。现在按实际改动条数提示「已启用 N 条 / 已停用 N 条」，一条没改就说「选中的规则都已经是启用（停用）状态」。
- 规则写盘失败不再静默：统一的改动入口 `mutateRules` 以前只在日志里记一笔，界面回读成旧值，用户只觉得「点了没反应」。现在失败会提示「保存失败」，覆盖启用/停用、改优先级、归组等所有走这个入口的动作。
- 批量启停改走能拿到结果的 `mutateRulesFor`，失败时同样有提示。

## v1.154

- 修掉云规则快速切分类时列表串台：切「链接→文本→验证码」时，先发出的那次请求可能后回来，把当前分类的列表盖掉——界面高亮着「验证码」、列表里却还是链接规则，点安装就装错分类。现在每次加载带请求代号，只有最新那次能改界面状态，过期结果只写缓存。
- 顺带修掉一个会卡住加载圈的状态残留：切到已有缓存的分类时没有复位 loading，之前那次请求的 loading 会一直挂着。
- 批量安装不再在主线程读写规则库：以前十几条规则逐条读整份 `rules.json` 再整份写回，全在主线程跑，批量时能明显掉帧；现在网络与落盘统一走 IO，单条安装的合并也一样。
- 合并逻辑抽成 `installOne`，批量与单条共用一套「变了 / 没变 / 失败」判定，短信包成功数按包算（包已存在、关键词没新增也算装上）。

## v1.153

- 「全部安装」批量下云规则时，最后只有一句「已添加 N 条」，看不出有没有漏：现在分三档说——全部装上就说已添加，全都本来一致就说「这 N 条本来就已经是最新的」，有没装上的报「已添加 N 条，M 条没装上，可再点一次重试」，整批失败单独一句提示。
- 修掉一处误判：本地规则和远端完全一致时 `mergeRule` 返回 false，以前不计进成功数，于是「全部安装」在全部本来就最新时会弹「已添加 0 条」，看着像整批没装上——现在这类计入「已是最新」。
- 批量下载的单条抓取失败（网络断、远端文件坏了）以前完全静默，现在计入失败条数一起汇总；单条安装本来就有的失败提示不变。
- 短信包批量安装也补了失败条数，撤包账本不记失败的包。

## v1.152

- 导入规则包时被跳过的条目，以前只在导入后的 toast 里报一个总数（「其中 N 条被跳过」），是哪几条、为什么（正则写不通、名称和目标都空、同批 id 重复）用户看不到，也没有地方回看。现在确认框会直接把这些原因摆出来，最多 5 行，其余报个余数——点「导入」之前就知道会丢什么。
- 规则页的导入框和设置页的规则包导入走的是同一套确认逻辑，两处都换成了这一个清单，不再各写一份。
- 新增 `ruleSkipPreview` 纯函数与 `RuleSkipPreviewTest` 4 条，锁住「没跳过不铺、没到上限全铺、正好到上限不报余数、超上限前五条加余数」。

## v1.151

- 规则编辑器里匹配正则 / 取码正则写坏（少括号、转义不完整）以前能一路存进规则库：引擎的 `cachedRegex` 编译失败直接返回 null，这条规则永远不命中，而列表上它还是亮的「启用」。现在保存前先编译一遍，写不通就指出是第几条、哪一类，不落盘。
- 校验只看非空项：空正则仍然按原设计用 `.*` 兜底（配「对所有复制生效」的确认框），不会因为留空被拦。
- 新增 `EditorRegexValidationTest` 6 条，覆盖「全对」「留空不算错」「匹配正则第 2 条坏」「取码正则第 3 条坏」「两类都坏时先报匹配正则」「命名组与贪婪通配合法」。

## v1.150

- 邮箱验证码页只告诉你「上次检查是什么时候」，什么时候会再查没人知道——退避之后可能一等就是一小时，用户只能反复点「立即检查」。进度卡现在多一行「下次自动检查」，按 `MailPollPolicy` 同一套规则算出来，界面和闹钟不会各说一套。
- 这一行同时把三种「根本不会自动查」的原因分开说：开关关着、地址/授权码没填齐、还没跑过第一轮。以前这些情况看上去都只是「时间没更新」。
- 关掉邮箱验证码开关时改成直接撤闹钟，不再绕 `schedule()`（那边也会因为开关关着而撤，但读起来像「关掉了还排一轮」）。
- `MailPollPolicy.nextPollAtMillis` 新增两条单测，覆盖白天 15 分钟、夜间整点、退避上限与「没跑过就没有时刻」。

## v1.149

- 活动记录里「只看未识别」筛到空时，原来只有一行灰字，没有任何出口；规则页同样场景是带按钮的。现在补一句「切到「全部」能看到这段时间识别成功的验证码」，并给一颗「全部」按钮，两处空态形态一致。
- 长按跳转记录本来是「复制这条链接」，但没有链接的记录会把应用名（再不行是包名）塞进剪贴板，还提示「已复制」。现在没有链接就明说「这条记录没有链接可复制」，不再往剪贴板里放别的东西。
- `EmptyPage` 补上 `actionLabel`/`onAction`：页面级空态以前只能告知，现在也能给一步出口（和列表内空卡片同一套排版）。
- 新增 `HistoryCopyTextTest` 3 条，锁住「只有真链接才复制」。

## v1.148

- 分组管理里「删除分组」原来是点一下就删：分组没了、组内规则悄悄漂到「其他」，用户往往过一会儿才发现分组不见了，也说不清那些规则是丢了还是挪了。现在先弹一句确认，并当场告诉这次会牵动几条规则。
- 那句「已删除某某分组」原来不提规则去向，只让人担心规则跟着一起没了。改成「已删除「X」，组内 N 条规则移到了「其他」」，把结果说全。
- 分组管理弹窗本身补上 `ruleCountOf` 入参，删除时按分组算受影响条数，不再靠猜或另算一遍。

## v1.147

- 「移动到分组」的弹窗开着时，如果那个分组在别处被删了，规则会被写进一个不存在的分组，列表里显示成一堆叫不出名字的「未分组」，看着像规则丢了。现在先核对目标分组还在不在，不在就提示「目标分组已不存在，规则没有移动」。
- 同一处还有个「先清选中、后写盘、无条件报成功」的顺序问题：写盘失败时选中已经没了，提示还写着已移动。改成写成功才清选中、才提示，失败给「保存失败」。
- 「新建分组并移动」原来一声不响：列表只是换了个分组标题，用户不确定到底成没成。现在移动完给出和「移动到已有分组」一致的提示。
- `assignGroup` 改为返回真正改到的条数（本来就在该组的不算，也不再白写一遍文件）。
- 新增 `StringsParityTest`：直接读中英两份 `strings.xml` 对键集合。少一条英文不会编译失败也不会在中文环境下露出来，只在切英文时显示成键名——这轮新增的那句文案差点就只改了中文。

## v1.146

- 编辑模式里勾了规则再按返回键，只关掉了编辑模式、选中集原样留着，批量条还在原地，按一次返回像没反应，得再按一次才退得出去。现在返回键一次退干净。
- 已经勾了几条规则再点顶栏「编辑」，勾选会被静默清空——编辑本来就是多选的入口，清掉等于让用户白选一遍。进入编辑模式不再动选中集。
- 「编辑」与「排序」互斥、切到系统页自动退出编辑这两条保持不变；后者仍会归位编辑模式，免得多选条挂在没有批量能力的页面上。
- 新增 `SelectionToggleTest` 4 条，钉住单选、整格全选、只勾了一半再点整格是补齐而不是清空。

## v1.145

- 搜索没结果时的空态说错了话：只要快筛是「全部」就报「这一类还没有规则」，哪怕上面搜索框里明明写着关键词。用户看到的是「规则不见了」，而不是「没搜到」。现在按「本来没有」和「被筛掉了」分开说，被筛掉的那一版给「回到全部」按钮。
- 多选态把整排筛选控件藏了：v1.144 之后搜索在批量操作里照常生效，控件一藏就只剩一个看不见的过滤条件，只能靠退出多选才能清掉。现在多选态保留搜索框。
- 多选态不再摆出「启用 / 停用」两档快筛（这两档在该状态下不生效，摆着就是误导），进入多选时若正停在这两档会自动归位到「全部」，避免退出多选后列表莫名其妙只剩一半。
- 空态判断抽成纯函数 `emptyReason(searchText, quickFilter)`，新增 1 条用例。

## v1.144

- 多选态下搜索被整块跳过：勾第一条规则的那一瞬间，整页就从搜索结果变回全部分类的规则，看着像页面自己刷新了一遍；「全选」也从「选搜索结果」悄悄变成「选整个分类」。现在搜索词和「重复」快筛在多选态照常生效。
- 「启用 / 停用」两档快筛在多选态主动让位：否则刚停用的那几条会当场从列表消失、勾选框跟着跳，后面的批量动作可能落到看不见的规则上。
- 选中集只允许落在当前看得见的规则上：搜索词一改，被筛掉的选中项自动退出，不再出现「屏幕上只有 2 条、批量停用却动了 5 条」。
- 过滤逻辑抽成纯函数 `visibleRules(rules, searchText, quickFilter, batchMode, conflictRuleIds, groupNameOf)`，新增 `VisibleRulesTest` 5 条。

## v1.143

- 拖动排序落盘前先比一次：顺序真的变了才写。原来只要手指长按后抬起，哪怕没拖动、或者拖出去又放回原位，也会把整个规则库重写一遍，还顺带让 hook 侧重建一次触发索引。
- 展开某个 App 卡片后的一次批量启停，原来在循环里逐条调 `setRuleEnabled`，每条都读一遍全库再写一遍全库；选 20 条就是 20 次全量读写。改用现成的一次性 `setRulesEnabled`，一次读、一次写。
- 重排逻辑抽成纯函数 `applyCategoryOrder(rules, categories, orderedIds)`，顺带堵住「同一个 id 出现在拖动结果里两次」时会把另一条规则顶掉的隐患。
- 新增 `CategoryOrderTest` 4 条：只动所选分类、顺序没变返回同一实例、重复 id 不吃掉别的规则、未知 id 忽略。

## v1.142

- 新加一条规则时，它被直接追加到整库最末尾：同一组的规则在数组里不再相邻，而「同层按使用频率排序」只认相邻段，这条新规则永远不会参与排序；跨组顺序上它也排在所有规则之后，明明在组内标着第一优先级，实际却是最后一个被尝试的。现在插到它自己那一组的最后一条之后，组还不存在才追加到末尾。
- 保存时顺手压实层号：新规则的层号是 0（跟随上一层），不压的话要等下次启动才对齐，这中间界面上标的「第几优先级」和实际第一个跳谁可能对不上。
- 云端下载的规则走同一条插入路径，不再一路追加到整库末尾。
- 抽出纯函数 `insertIntoGroup(rules, rule)`，新增 `RuleInsertPositionTest` 4 条。

## v1.141

- 修「点了重置使用频率，过一会儿计数又回来了」：清零走的是「清空内存表 + 立刻写盘」，而命中计数还有一个 15 秒的延迟落盘任务。两者撞在一起时，延迟任务先在锁外取了清零前的快照，等它写完盘，清零结果又被旧快照覆盖回去。现在「取快照 + 写盘」和「清零 + 写盘」共用同一把锁，顺序只剩一前一后。删规则时的计数清理同样收口。
- 修「命中计数凭空少一截」：计数表在进程内只解析一次，但那次解析没有同步——复制链路和界面同时第一次读，会各建一份表、各自赋值，后写的把先写的整张表顶掉。已经累计的次数就这么没了，而「同层按使用频率排序」会一直建立在残缺的计数上。首次读取改成同步。
- 计数清理的口径抽成纯函数 `pruneUsageCounts(counts, keepIds)`，新增 3 条用例：只留还存在的规则、保留集合为空时全清、清理不能改动次数本身。

## v1.140

- 修「分身旁的链接复制了没反应」：设置里的「默认分身用户」只存一个用户号。用户把那个分身删掉之后，这个号还留着，之后每次跳转都往一个不存在的用户里启动——预检过不了或者启动直接失败，界面上什么都没有。现在真正跳转那一刻会核对这个用户还在不在，不在了就退回「自动」，并把设置一起改回自动。校验放在「用」的时候，而不是指望用户打开首页时被人顺手纠正。
- 修「改个剪贴板监听模式，分身设置被重置了」：首页那段「配置的分身不存在就改回自动」的逻辑，触发条件挂的是剪贴板监听模式的变化——改监听方式会误伤，而真正该触发的「用户被删」反而不触发。现在拆成两个 effect：进页面读一次用户列表；列表到手后核对一次配置。
- 配置的用户号解析抽成纯函数 `resolveClonedAppUserId(configured, existingUserIds)`，新增 `ClonedAppUserResolveTest` 5 条（自动、存在、已删除、主用户保持显式、用户列表读不到时不乱猜）。

## v1.139

- 修「候选页停在上一次的候选上」：候选页的 Intent 用了 `CLEAR_TOP`，页面已经开着时再点新链接的岛体不会重建 Activity，只会走 `onNewIntent`；而 id 只在 `onCreate` 读一次。于是页面看着有候选，点下去却是「已过期」——新链接的候选根本选不了。现在 id 是页面状态，新 Intent 一到就换掉、候选跟着重算。
- 修「从候选页挑一条，跳进了主用户」：设置里开了「默认分身用户」时，直接跳转会用它，但从候选页点一条时没带用户号，就当成主用户处理——同一个链接换一个入口就换了登录态。现在没显式指定用户时沿用设置里的默认分身用户，和直接跳转那条路完全一致；岛上「主用户」按钮显式给的 0 不会被覆盖。
- 点按钮的三态（没待跳 / 点到被顶掉的旧岛 / 正是这条）抽成 `pendingState`，两种失败情形在日志里能分开查；用户号回退规则抽成 `resolveLaunchUserId`。新增 `PendingStateTest` 5 条。

## v1.138

- 修「验证码超级岛再也不弹了」：验证码岛和跳转岛抢同一个焦点位，跳转岛「要占多久」记的是墙上时钟的到期时刻。用户把系统时间往回改一次，这个到期时刻就落到很远的将来，之后每条验证码都先排队等满上限、再退化成普通通知——超级岛从此消失。改成单调时钟，剩余时间只在登记时长之内，也不可能是负数。
- 修一个必然发生的排队冲突：「排队最多等 13 秒」的上限，正好等于跳转岛最长占用（大岛 8 秒 + 小岛 5 秒），而实际延时要在这个剩余时间上加 250ms 余量、再被上限截断。于是跳转岛一带候选（占满 13 秒）时，闹钟必然提前 250ms 醒、一看还在占位就退化成普通通知。

  也就是说：复制一个有多条候选的链接、紧接着来验证码，验证码岛永远轮不到。上限放宽到 20 秒并留出余量说明，延时算法抽成 `islandDeferDelay` 单测钉住「上限必须大于最长占用 + 余量」。
- 焦点位剩余时间抽成纯函数 `remainingOf(until, now)`，新增/补充 `FocusIslandSlotTest` 3 条、`IslandDeferDelayTest` 4 条。

## v1.137

- 修「明明跳过去了，记录里写的是启动失败」：开启「跳完清空剪贴板」后，清空这一步会先等 LSPosed 的广播回执、再等 Shizuku 把目标应用拉到前台（最多 1.2 秒），启动是延后发生的；而结果原来是函数返回后从外部变量读的，那时候启动还没发生，读到的永远是 false。现在启动结果只能通过回调拿到，活动记录和跳转历史里不会再出现「跳成了却说失败」。
- 修「点岛上的按钮会顿一下」：等广播回执的那一下（最多 500ms）原来跑在主线程上，点了按钮界面跟着卡。现在整段清理 + 启动挪到后台线程，界面立刻响应。
- 删掉从来没有调用点的「只清空剪贴板、不跳转」入口（协调器里的 `clearClipboardIfNeeded` 和底层的 `clearIfNeeded`），剪贴板清理只剩「清完再跳」一条路，读代码不用再猜哪条是死的。
- 跳转记录的「结果 / 理由」抽成纯函数 `jumpOutcome(launched, openAppOnly)`，新增 `JumpOutcomeTest` 3 条钉住语义：启动成功记 `ok`、启动失败记 `failed` 并带理由、目标应用不认链接时即使拉起了也只算 `只打开了应用`。

## v1.136

- 修「活动记录写了却没落盘」：记录落盘有一秒节流，算「还差多久」用的是墙上时钟相减。用户把时间往回改一次，差值变负数，算出的等待时间比窗口还大，这一次写盘会被排到一小时后——这一小时里的记录只在内存里躺着，剪贴板模块的进程一被回收就全没了，而页面上明明已经显示过。现在改用单调时钟，并把等待时间夹在一个窗口以内，时钟怎么跳都不会排到远处。
- 修「说只留 3 天，页面上却有五天前的记录」：时间窗口原来只在缓存第一次建起来时裁一次，进程长驻之后就不管了。现在每次读记录都顺手裁一次（最多 100 条，代价可忽略），条数上限也一起判，读写两边看到的条数不会再不一样。
- 修「恢复备份后记录条数超标」：数量裁剪原来只在写入路径上，从旧文件或备份恢复进来的超量记录会一直留着。现在读取时按同样的规则收口。
- 裁剪逻辑收成一个纯函数 `trimToLimits`，时间窗口与条数上限走同一条路；验证码 30 条保底、总量 100 条上限的规则不变。
- 新增 `EventRetentionTest` 5 条（超量先砍最旧的、验证码即使在最旧也不被挤掉、验证码超 30 条砍最旧的、无需裁剪时原样返回、双上限同时满足时条数收敛）。

## v1.135

- 修「改了规则却不生效，得等一阵子才好」：触发索引同步带 5 分钟去重窗口，判的是「距上次同步多久」，写法是直接的相减。系统时间往回走之后差值是负数，永远满足「还在窗口内」，于是每次冷启动都被判成「刚同步过，跳过」——system_server 里的粗筛一直拿着旧索引，新加的规则在钩子那一层就被拦掉了，表现就是复制了链接什么也不跳。现在统一走时间窗口函数，时间倒退一律按「窗口已过」处理。
- 修「前台包缓存永不过期」：同一个写法在 `ClipboardFocusRequester` 里，会让「刚才在哪个 App」这条缓存一直保鲜，跳转时有可能把链接交给上一个 App。同一处修法。
- 全项目「多久之内算同一次」的判断收成一个 `withinWindow(now, then, window)`：验证码判重、未识别限流、邮件补查冷却、规则同步去重、已安装缓存、Root 授权缓存、应用名负缓存、前台包缓存全部改用它。以后新增这类判断不必再各自小心负数。
- 触发正则的首尾 `.*` 裁剪原来有三份（规则引擎、规则同步、诊断页），合并成一份 `trimTriggerWildcards`，并在钩子侧留了「改裁剪规则必须同步改 Java 那份」的说明。三份写法一旦不同步，就会出现「诊断说命中、实际不跳」这类最难查的偏差。
- 新增 `TimeWindowTest` 4 条、`TriggerTrimTest` 5 条。

## v1.134

- 修「把系统时间往回改一次，下一条验证码就没了」：判重窗口原来是按墙上时钟相减判的（`now - last < 30 秒`）。时间往回改之后差值是负数，永远满足「小于窗口」，于是同一条短信被判成重复直接丢掉——剪贴板不写、通知不弹、活动记录也不留，用户只看到「验证码怎么没来」。现在判重统一用单调时钟，并且把条件改成「不早于、且差小于窗口」，重启后单调时钟被打回 0 也只会多放行一条，不会再吞。
- 同一个写法顺手收口：邮件补查的冷却、未识别记录的限流都改成同一套窗口判断，时钟异常时一律按「没在窗口内」处理。
- 新增 `withinWindow` 与 4 条用例：时间回拨、窗口边界、未识别限流、边界函数本身。

## v1.133

- 修「邮箱验证码有一天突然再也不来，界面上还一直显示正常」：收信游标记的是 IMAP 的 UID，而 UID 只在同一个 UIDVALIDITY 周期内可比。服务器把邮箱重建过（换号、清空后重新建）时 UIDVALIDITY 会变、UID 从 1 重新数，存的旧游标就成了一个永远追不上的数——`UID n:*` 只会回最大的那一封，再被「大于游标」过滤掉，从那以后每轮都查不到邮件，状态却一直是「正常」。现在选中收件箱时读一次 UIDVALIDITY，和上次记的不一样就把游标作废、按「最近 7 天」重新圈定，并在活动记录里留一条「收到过但没派发」，不再静默。
- 修「兜底轮询可能永久断掉」：下一轮闹钟原来只在本轮 `finally` 里排，系统在连网收信途中把进程收掉的话（广播的执行时限、内存回收都会），这一次之后就没有下一次闹钟了。现在开跑前先排上，跑完再用新退避重排一次，中途被杀也只是这一轮白跑。
- 换邮箱地址时把 UIDVALIDITY 一起清零，避免第一轮被误判成「服务器重数过」多记一条提示。
- 新增 `ImapUidValidityTest` 4 条用例：正常应答、tagged 行在前、服务器没报、以及「两端都已知才比较」。

## v1.132

- 修「导错备份，规则再也找不回来」：整包备份导入是拿备份里的规则**整份替换**本地规则，以前这一步不留退路——清空、勾选删除、诊断页删重都会先存一份快照，唯独最危险的全量覆盖没有。现在导入前同样先存快照，导入后提示里会告诉你从哪换回来（规则页「更多 → 恢复上次清空」），确认框里也写清楚了。
- 修导入确认框的「会删掉几条」算错：以前用「本地条数 − 备份条数」估，从另一台手机导过来的备份条数往往和本地一样、但 id 全不同，实际是全删全建，框上却显示「不会删任何规则」。现在按 id 差集算，和真正执行的删除完全同一口径；手写的老备份没有 id 时退回按条数估，也不会再报 0。
- 新增 `BackupPreviewRemovalTest` 4 条用例，覆盖「同条数不同 id」「老备份无 id」「备份没有规则段」。

## v1.131

- 修「通知被关掉后跳转彻底没了」的问题：以前只检查运行时通知权限，用户在系统设置里把整个 App 的通知关掉、或把「跳转提醒」这条渠道单独调成关闭时，权限依旧是「已允许」，于是往一条不会显示的岛里发通知——岛不出现、没人能点，5 秒后自己过期，用户看到的只是「复制了一下，什么都没发生」。现在同时看权限、总开关、渠道重要级别，任何一项不成立就退回直接跳转。
- 修「点到被顶掉的旧岛按钮没反应」：新链接已经把旧岛换掉时，旧按钮的点击以前是静默返回，现在和「已经过期」一样给出提示。
- 剪贴板重复内容判定、设置缓存改用单调时钟，手动改系统时间不再让同一条链接「复制了也不处理」。

## v1.130

- 修分享文本里链接被中文「吞掉尾巴」的问题：`https://pan.baidu.com/s/1abc提取码：ab12`、`【淘宝】https://m.tb.cn/h.5Xk9 「好物」` 这类**链接后面不留空格**就接中文的写法，以前会把后面的中文一起当成链接的一部分，跳过去是打不开的地址。现在路径只收合法的 ASCII 字符，遇到中文或全角标点就断开；全角括号、书名号、方头括号也一并裁掉。
- 修规则编译缓存的错批问题：编译结果原本分两个字段写入，剪贴板线程和界面线程并发时可能拿到「新规则列表 + 上一批的编译结果」，等于用别的规则的触发正则去匹配当前内容（复制一条淘宝链接却跳去上一条规则对应的 App）。现在两者捆成一个不可变对象，一次赋值。
- 目标 App 是否安装的缓存改用单调时钟，手动改系统时间不再让「已安装」判定冻结。
- 新增 `RuleInputUrlTest` 8 条、`RuleEngineCacheTest` 5 条回归用例。

## v1.129

- 修邮件里「上一封的旧验证码」被当成新码的问题：正文出现「您上一次的验证码 309417 已过期，新的验证码为 771234」时，以前取的是旧码，填进去永远提示失效。现在候选后面紧跟「已过期 / 已失效 / 已作废 / expired」就不当候选；只剩作废码时宁可什么都不给，也不给一条注定失败的码。
- 邮件正文去标签补上命名实体与十六进制实体（`&mdash;`、`&hellip;`、`&#x2014;` 等）：以前会在正文里留下原文，夹在关键词和码中间时还会把两者距离撑开。
- 邮件 base64 解码改用 JDK 实现，这条路径终于能被单测覆盖（原来 `android.util.Base64` 在 JVM 单测里只返回 null，等于从来没测过）。
- 新增 `MailRealWorldTest` 15 条整封邮件形制的回归用例（GitHub/银行/顺丰/联通/带 code 参数的链接/页脚长十六进制/全角/优惠码干扰等），另加实体与 base64 两条去标签用例。

## v1.128

- 修「验证码已发送至 138****8888，请查收」把打码手机号尾号 `8888` 当成验证码的问题：候选前面紧挨「数字 + 打码符号」时直接不算候选（`*`、`＊`、`×` 三种写法都挡），既不会复制错，也不会自动填入错。
- 新增 `SmsCodeRealWorldTest`：17 条整条短信形制的回归用例，覆盖京东/银行/美团/Tencent/英文 OTP/全角数字/空格拆码/前导零/打码手机号，逐条独立断言。

## v1.127

- **删除规则的退路不一致**：清空规则库有快照、清理已停用有快照，唯独「勾选几条 → 删除」没有。删得越多越不安全，反而不如全清空能救回来。现在手选删除同样先存一份整库快照，提示语改成「已删除 N 条规则，『更多』里可以恢复」，删除确认框也提前说明会存快照。
- **诊断页「删除多余」也补上了快照**：重复项清理在另一个页面，删掉的同样是真规则，之前完全不可逆。
- **恢复入口以前要重启应用才会出现**：规则页只在首次进入时读一次「有没有可恢复的快照」。在诊断页删完重复项回来，`更多 → 恢复上次清空` 仍然不显示。现在 `ON_RESUME` 时连同规则、命中次数一起重读快照状态（三次读盘都在 IO 线程）。
- 中英文案补齐，两边各 638 条、键完全一致。

## v1.126

- **规则库存在一条「整库被清空」的路径，这次堵掉了**：所有 JSON 都是 `file.writeText(...)`——它先截断再写。写到一半进程被杀（强行划掉应用、内存紧张、断电）就留下半截文件；而 `readRules` 读到坏 JSON 的兜底是「当作空列表」。于是下一次改动（哪怕只是启停一条规则）就会把这个空列表写回去，**规则真就没了**，还没有任何提示。
- 新增 `data/AtomicWrite.kt`，落盘改成三步：新内容先写 `<file>.tmp` 并 `sync`，替换前把旧的完整内容抄到 `<file>.bak`，最后改名顶上。任何时刻主文件要么是旧的完整版、要么是新的完整版，不存在中间态。
- 读取按调用方给的解析器判有效：主文件读不懂就退回 `.bak`。接上的有 `rules.json`、`rule_groups.json`、`sms_packs.json`、`cloud_versions.json`、跳转历史、清空快照。
- **顺带修掉一个只有备份才会暴露的坑**：`JumpHistoryRepository.clear()` 和「恢复上次清空」原来只删主文件，现在读取会退 `.bak`，删完重启历史又回来了。「有没有可恢复的快照」也会一直读到备份、恢复入口挂着关不掉。新增 `AtomicWrite.delete()` 把主文件、`.bak`、残留 `.tmp` 一起删。
- 新增 6 条 `AtomicWriteTest`：读写往返、重写不留临时文件、截断后退回上一版、空文件当缺失、删除连备份一起清、两边都读不懂时返回 null 而不是静默给空。

## v1.125

- **设置搜索漏了一大片「只写在说明里」的词**：v1.124 把关键词和分段放到一起，但关键词是手抄的，只抄了标题、没抄说明。于是搜「白名单」一条结果都没有——这个词只出现在 `app_list_summary` 里；「厂商拦截」「统计参数」「最近任务」「剪贴板」同样只活在说明里。现在补齐到 0 缺口：六张卡片一共 57 个文案键，全部可搜。
- **关键词表搬到各自的卡片函数上面**：`NotifyCardText` / `SmsCardText` / `MailCardText` / `JumpCardText` / `AppearanceCardText` / `MaintenanceCardText` 现在紧贴它描述的那张卡。加一行设置时，那张表就在同一屏里，不用再跑去另一个文件找。
- **加了一条源码级守卫测试 `SettingsSearchCoverageTest`**：把两个源文件读进来对一遍——卡片里出现的 `R.string.xxx` 必须整份被关键词表覆盖，表里也不许留已经从卡片上删掉的键。漏一个说明会直接让单测红，不再靠人记得。读不到源文件时自动跳过，不会在别的目录下变成假失败。
- 单测从 178 条到 180 条。

## v1.124

- **设置页搜索的关键词和分段挪到了一起**：以前 6 段的关键词全堆在页面顶部一个地方，`LazyListScope` 的内容在下面几百行。加一行设置、忘了在上面那堆 `R.string` 里补一个，这行就永远搜不到，而且不报错、不闪退，只有你自己某天搜的时候发现没结果。现在每段的关键词写在对应分段旁边（`SettingsPageSections.kt`），改一处就在眼皮底下。
- **设置搜索的匹配逻辑抽成纯函数 `settingsSectionMatches`**：去掉首尾空格、忽略大小写、任意关键词命中即显示，空搜索显示全部。补了 4 条单测钉住「空搜索不筛」「空格与大小写」「不命中就藏起来」「关键词为空时只有空搜索才显示」。
- **`SettingsPage` 从 629 行降到 490 行**：六段内容是 `LazyListScope` 扩展，页面只剩「取状态 → 判断哪段可见 → 调对应函数」。顺带删掉 5 个搬家后不再用的 import。
- **备份段以前借「维护」的关键词**：搜「导入」「导出」时能不能命中，全看维护段那几个词怎么写。现在备份有自己一份关键词，搜「导入」稳定命中。

## v1.123

- **规则排序的三步从仓库里搬成纯函数**：`mergeNetdiskChain`（旧网盘分组并回网盘链）、`applyPackageOrdering`（按内置层归位）、`compactPriorities`（按数组顺序压实层号）原来是 `RuleRepository` 的私有方法，596 行的仓库里翻半天，也没法单测。现在独立成 `RuleOrdering.kt`，仓库降到 500 行。
- **这三步是「列表对不对」的核心，以前只能靠导入一次规则包肉眼看**：新增 9 条单测，钉住以下行为——
  - 旧网盘分组按 云取 → 官方网盘 → 浏览器 分成 1/2/3 层，并插回原来第一条网盘规则的位置，不整段挪到末尾；
  - 手点过的层号不会被内置层覆盖；
  - 普通分组（淘宝这种没有内置层的）只压实层号、不改顺序；
  - 同层连续多条共用一层，没写过层号的跟着当前层走；
  - 压实后删掉第一层不会留下空的第一优先级。
- 写测试时确认了一处容易误解的现状：`applyPackageOrdering` 对**所有**分组都压实层号，内置层只决定排序。原来这条只写在注释里，现在有了断言。

## v1.122

- **跳转后的剪贴板清理从协调器里搬出来**：原来「LSPosed 广播 / Shizuku 借前台 / App 自己清」三条路和它们的超时兜底共 130 行，夹在 `PendingJumpCoordinator` 的入口、通知、候选页之间。现在独立成 `ClipboardClearAfterJump`，协调器只留两个委派入口。
- **两条清空路径的顺序原来不一致，现在收成一张表**：`clearClipboardIfNeeded` 只走「LSPosed → App」，`launchAfterClipboardClear` 走「LSPosed → Shizuku → App」，差异埋在 if 里看不出来。改成 `planClipboardClear(lsposed, shizuku, launching)` 纯函数，差异只剩「这次要不要真跳转」一个参数（Shizuku 那条要靠拉起目标应用才成立），新增 4 条单测。
- **清掉 496 条没用的 import**（24 个文件）：前面几轮把大文件拆小之后，原文件里成批的 Compose/Miuix 导入留在了新文件里，谁也没引用。`getValue`/`setValue` 这类 `by` 委托需要的保留不动，其余全部删除，编译验证通过。
- 单测 165 条（+4）。

## v1.121

- **设置页不再有 55 个参数**：值与回调各自收成 `SettingsValues` / `SettingsCallbacks` 两个快照类，`SettingsPage` 的签名从 55 个降到 5 个（值、回调、导入回调、修饰符、上下留白）。以后加一个设置项只动这两处和调用点一行，不用再在「主屏 → 设置页」各改一次签名。
- **岛/通知显示什么、留多久，改成可以单测的纯函数**：标题回退、候选条数后缀、收成小岛不挂按钮、超时跟着阶段走（大岛 8 秒、小岛 5 秒、各多留 1 秒余量）原来是埋在 100 行 `postNotification` 里的判断，现在抽成 `jumpNotificationContent`，新增 6 条单测覆盖。
- **发一条跳转通知只开一次设置仓库**：原来 `postNotification` 与 `jumpActions` 各自 `SettingsRepository(context)` 一次，现在算好一份传下去。
- 顺手核对：`strings.xml` 637 条全部有引用、`internal/private` 声明没有悬空的、无 TODO/FIXME，死代码这轮没有新增。

## v1.120

这一轮做的是「把判断从界面里拿出来」：跳转按钮选谁、规则编辑器怎么清洗文件名，都变成能单测的纯函数，顺手清掉一个清单里的多余属性。

- 岛/通知按钮的「给谁跳」抽成 `planJumpActions`：分身歧义、指定分身、单候选、双候选四条分支不再埋在 `PendingJumpCoordinator` 里靠真机试
- 普通跳转不再顺手去问包管理器「哪些用户装了它」，只有开了分身检测才走这一步
- 补 9 条 `JumpActionPlanTest`：两条候选、只装主用户、两个用户都装、指定分身、规则本就指向分身等组合逐条钉住
- 规则编辑器拆出 `RuleEditorHelpers`（685 → 537 行）：GitHub 提交链接、文件名清洗、分类默认值、角标映射各自归档
- 补 5 条 `RuleEditorHelpersTest`：文件名里的 `/ : * ? " < > |`、前后空格、中文与数字、空串兜底
- 清单里的 `android:extractNativeLibs` 移到 `packaging.jniLibs.useLegacyPackaging`，消掉每次构建都打印的那条 AGP 警告

## v1.119

这一轮还是没有新功能：把「看得见的卡顿」和三个上千行页面的结构再收一遍，顺手把云端规则的一处两套判据合成一套。

- 活动记录页的两份记录（跳转明细 + 最近事件）改到 IO 线程读，进页面先转圈，不再冷启动时白屏等 JSON 解析
- 首页拆出 `HomeCards`（742 → 370 行）：整体状态卡、监听方式、权限要求、两个数字格各自独立成文件
- 诊断页拆出 `DiagnosticsDetailCards`（595 → 403 行）：结果卡与逐条判定不再和输入区挤在一份文件里
- 云端规则卡片改由 `view()` 直接复用四个单点判据，同一张卡不会再出现「已安装」与「还能装」自相矛盾
- 云端短信包的「已加入」只看关键词账本，不再被规则账本的 id 误判
- 修正「候选按钮文案」函数的缩进错乱（原来与 if 块平级，读起来像掉出了函数体）
- 空态里的那颗按钮改用主色，与各类确认框的主按钮同一档
- 首页的两个仓库实例改用 `applicationContext`，不再跟着 Activity 多留一份引用

## v1.118

这一版修了「云端规则明明停用了还显示已安装」「筛空了没有出路」「重启后监听不自动回来」三个实际会碰到的坑，另外把两处最挤的界面拆开，并补了一组判据单测。

- 云端规则的「本地已停用」不再漏判：规则包导入的那批按「包名 + 名字主干」查启用账本，只比 `cloud_` 开头的 id 会漏掉它们
- 规则页「有重复」提示条下面加了「去体检处理」，筛不出结果时给出「清除筛选」，不再只有一句「没有规则」
- 重启手机、模块自身被覆盖安装后自动把邮件验证码轮询排回去；Shizuku 模式下的监听也顺手拉起（LSPosed 模式仍由模块负责，不重复启动）
- 规则页拆出顶栏浮动条与五个弹窗的接线（`RulesPageTopBars` / `RulesPageDialogHosts`），主文件从 833 行降到 700 行以内
- 设置页整屏的接线抽成 `AppSettingsTab`，主屏只剩「分页 + 底栏 + 更新弹窗」，624 行
- 云规则页的下载/批量下载/移除关键词包收成 `CloudRulesDownloadFlow`，诊断页的逐条判定收成 `DiagnosticsResultItems`
- 云规则的六项状态改为一次算完（`CloudRule.view`），列表不再每张卡片重复拼 id 字符串
- 删掉清单里声明却从未请求的 `POST_PROMOTED_NOTIFICATIONS` 权限
- 补 9 条单测：`CloudRuleView` 与四个单点判据逐状态对拍，顺带钉住短信包的「已加入」只看关键词账本

## v1.117

- 「只看重复」的条数与提示条数统一口径：提示里明说「共 N 条落在重复组里，其中 M 条多余」，筛出的也是这 M 条
- 优先级弹窗把应用单元格与分组缓存起来，拖拽和输入时不再每帧重查包名
- 云规则页回前台读规则文件、版本账本、短信包账本都改到 IO 上，不再卡第一帧
- 云规则列表在「本地这条被停用」时单独标出来，装了但没生效的规则不再看着像在生效
- 「有更新」只在本地确实记过 hash 且对不上时才提示，老版本装的规则不再长年挂着更新标记
- 首页权限栏与邮箱验证码页的状态读取收成一次快照并放 IO 上跑（含 AppOps、PackageManager 查询）
- 邮箱验证码页十项状态一次读齐，坏配置只影响自己那一栏，不会拖垮整页
- 内容页顶部内边距统一走 `PagePadding`，7 处 `12.dp` 与 4 处常量的混用收口
- 规则页列表体的缩进补齐，`RootPermission.invalidate()` 死代码删除
- 补 12 条单测：`CloudInstallState` 的已装/过期/停用判断、规则导入的增改判定

# 更新记录

版本号与 Git tag 一致，正式版发布在本仓库 [Releases](https://github.com/shinnaluo/HyperCopy/releases)。

## v1.116

这一版没有新功能，全是内部收口：一次多余的 su、几处双感叹号、四个上千行页面里最挤的那几个函数，以及一个拖了几轮没敢动的弹窗状态。

### 回首页不再 fork 一次 su

`RootPermission.isGranted()` 以前直接转调 `request()`，而 `request()` 会 `su -c id` 等五秒。后果有两个：

- LSPosed 模式下（默认模式，根本不需要 root）每次回到首页，`ON_RESUME` 都去 fork 一次 su，白等。
- 首次进首页还会主动「请求」一次授权，可能凭空弹一个 root 授权框。

现在探测结果缓存 60 秒，`isGranted()` 只读缓存、过期才探；`request()` 仍然无视缓存真探一次。首页首次进入也不再主动请求——模式没变就不打扰系统。

### 诊断页与邮箱页拆开

- 诊断页那个 330 行的 composable 把超级岛探测、规则库体检、命中次数清零、结果卡全塞在一起。现在三张卡搬到 `DiagnosticsCards.kt`，页面只剩输入、结果和跳转。
- 诊断页原来用 6 个 `remember { settingsRepository.readXxx() }` 各读一遍 SharedPreferences，现在一次读成 `DiagnosticsConfig` 快照，字段各自兜底，读坏了只影响那一栏。
- 邮箱验证码页五张卡搬到 `MailCodeCards.kt`，页面从 275 行降到 170 行。

### 云规则页收口

- 四个散装状态（已下载 id、包名+名字主干、远端 hash、短信关键词包）合并成 `CloudInstallState` 一个快照，「这条装上没 / 远端改过没 / 还差几条」的判断从 composable 闭包里搬到文件级函数。
- 列表本体（条数行、下载全部、搜索框、逐条卡片）搬到 `CloudRulesList.kt`。

### 编辑器保存链路外抽

上一版把「判重 + 空正则 + 落盘」塞在点击回调里，和 v1.114 抽出来的导入流程不对称。现在有 `RuleEditorSaveFlow`：`submit()` 判重、`pending` 挂确认框、`confirm()` 落盘，页面只负责拼 `RuleConfig`。

### 四处双感叹号

`HomePage` 的 `latestEvent`、`CloudRulesPage` 的 `error`、`ImapClient` 的 `currentKey` 都改成先取局部 val 再判断，去掉 `!!`。前两处一旦上游改了时序就是崩溃，而它们所在的都是「出问题才会进来」的页面。

### 规则页三个弹窗搬走

优先级目录、包名选择、移动到分组，加上它们共享的 7 个状态（`showPriorityDialog` / `priorityGroupId` / `addingVariantForGroupId` / `showPackagePicker` / `pickingGroupId` / `showMoveGroupDialog` / `newGroupName`）收进 `RuleListDialogState`，弹窗连线搬到 `RuleListDialogs.kt`。这一项之前几轮都标注「要搬得先抽状态持有者」，现在补上了。

## v1.115

这一版修的是保存那一步：编辑器能造出重复规则、能造出「匹配一切」的规则，而且造完还不告诉你；保存本身也还挂在主线程上。另外收了三条文案与配置上的小毛病。

### 保存前先问一句

新建或编辑规则时，落盘前会看一眼两件事：

- 触发正则一条都没填。以前这会被悄悄替换成 `.*`，存下来就是一条「对所有复制内容生效」的规则，混进分组里会把别的规则全挡住。现在会提示「这条规则会对所有复制内容生效」。
- 已有同名、同包、同正则的规则。以前能存，存完回到列表才看见行上的「重复」角标、诊断页说规则库有重复，而用户并不知道自己刚存的就是那条重复项。现在保存时直接用判重那套 `bodyKey` 比对，撞上了提示对方的名字。

两件事同时命中就一起写在同一个确认框里，点「仍要保存」照样存（有时候确实是想要两条同包同正则、只是动作不同的规则），点「返回修改」留在表单。

### 保存不再卡在 UI 线程

`saveRule` 内部要读全库 JSON 再整份写回，原来这一步直接在点击回调里跑。现在读写都走 IO，落盘期间保存按钮置灰，成功后返回上一页，失败留在原地不丢输入。这一页的**读取**在 v1.111 就搬走了，只有保存漏了。

### 分身用户名不再手拼英文

「系统链接用户」菜单里，名称空着时会显示成「用户 999 user 999」（id 出现两遍），有名称时是「工作空间 user 999」，中文界面中英混排。现在走已有的 `cloned_app_user_format`：有名称「工作空间（user 999）」，没名称就只写「用户 999」。

### 清掉几条无用配置

- `miuix-blur-android` 依赖全仓零引用，删。
- `androidTestImplementation` 挂着 junit / espresso，但 `app/src/androidTest` 目录不存在，删。
- `allowBackup="false"` 下还配着 `dataExtractionRules` 与 `fullBackupContent`，等于从未生效，连同两个 xml 一起删。
- `App.onCreate` 里同步触发索引还是裸 `Thread`，改成 v1.112 建的 `AppIoScope`，全应用统一一处后台作用域。

## v1.114

接着上一版把规则页剩下的那块收掉：导入流程、几个「做了回不去」的弹窗从页面主函数里搬走，分组改完的重读挪到 IO。没有新页面、没有行为变化。

### 导入流程独立成 flow

`RuleTransfer` 的解析、算账、三分支确认和那个文件 launcher 的回调体原来都挤在 `RulesPage` 里，光读完这段就要跳四五次。现在收进 `RuleImportFlow`：填文本、读文件、解析算账、确认落盘各是一个方法，两个弹窗由 `RuleImportDialogs` 一次画完，页面只留「点导入 → 交给 flow」和「点叉 → 关框」。写盘仍走页面的改动入口（新加的 `RuleMutator` 接口，等价于 `mutateRules` / `mutateRulesFor`），所以界面不会停在导入前的列表上。

### 清理类弹窗与会话不再缝在页面里

删除选中、清空整库、清理停用规则这三个「做了回不去」的弹窗，条数、快照、写盘、提示都在 `RuleClearDialogsHost` 里，页面只剩 `showXxx` 状态和「关框 + 清选中」两步。分组管理的改名 / 上下移 / 删除同理，收进 `RuleGroupManageDialogHost`。

### 分组改完不再在点击回调里读盘

改名、移动、删除分组之后要重读分组配置，原来直接在弹窗回调（主线程）里 `groupRepository.read()`。现在推到 IO，回主线程再交给界面。

`RulesPage.kt` 从 1108 行降到 967 行。还剩优先级 / 包名选择 / 移动分组三个弹窗没搬：它们共用七个互相牵连的开关状态（选了包名之后要么补候选、要么整体替换，替换完可能又弹回优先级列表），要搬得先抽一个状态持有者，风险比分列表高，留到能真机点一遍的版本再做。

## v1.113

第六轮体检落地：两处会让用户看错的判断（重复规则、停用状态），加三笔清理（分类名多语言、死函数、规则页拆文件）。没有新页面。

### 「重复规则」判重键写错，诊断页和规则页说法相反

判重是按「同名 + 同包 + 同正则」认的，但算「多余项」时拼的却是规则 id——重复导入的同名规则 id 各不相同，于是每条自成一类，「多余」永远是空集。表现是三个页面互相打脸：诊断页说规则库正常，规则页行上打着「重复」角标，点「停用多余」提示停用 0 条；「只看重复」的提示条也永远不出数。

现在两套分组都按内容算（同名同包同正则），另外把「id 撞车」这种数据异常也单独当成一组处理，每组只留最早建的一条。补了 5 条单测覆盖：不同 id 的同内容、同 id 不同名、只差包名/正则/名字、以及没记创建时间的老规则。

### 详情列表里看不出哪条停用

分组视图早就补了「已停用」小标签，详情列表（一条规则一张卡）一直没补：多选态和排序态下右侧开关会被换成勾选框、拖拽把手，只剩文字颜色能区分，可标题也没按停用变灰——勾选状态一眼看过去像「全都启用」。现在卡片标题按启用状态变灰，并在名字后面挂同一枚「已停用」标签，两种状态都常显；标签抽成 `DisabledTag`，两套行共用一份样式。

### 分组大类名跟着语言走

「网盘类 / 媒体类 / 购物类 / 社交类 / 工具类 / 其他」是写死在数据层的中文常量，分类胶囊、分区标题、移动分组弹窗三处直接上屏——英文界面下「系统」是 System，「网盘类」还是中文。现在按分类 id 取资源，认不出的 id（以后新增或导入的旧配置）再退回原来存的名字。中英各补 6 条。

### 清理

- `RuleRepository.mergeNetdiskChain()`、`RuleEngine.resolveRule()` 没有任何调用点（实际走的是私有的 `mergeNetdiskChainIn` 和 `resolveRuleCandidates`），连同注释里的引用一起收掉；前者并成私有函数，只在读规则时迁移一次。
- 规则页一个函数 1281 行，把三段纯渲染的列表搬进 `RuleListSections`：系统链接列表、分组视图（类别 → 分组 → 层）、详情列表（卡片）。状态仍留在页面，写操作走 `RuleRowCallbacks` 打包传下去。`RulesPage` 降到 1108 行，顺带清掉 22 条搬走后失效的 import。

## v1.112

第五轮体检落地：把上一版留下的两条结构债（设置状态、备份导入流程）做掉，顺手清掉主线程同步落盘、各处重复的窗口和硬编码文案。没有新页面。

### 设置开关不再同步落盘

38 处设置写入都是 `edit(commit = true)`，也就是每次拨开关都在主线程做一次 fsync，连着拨七八个能看出停顿。现在默认改回 `apply()`（内存立即生效，系统在 onPause / 进程退出时刷盘），只有桌面图标的显隐和一次性迁移写入保留 `commit`——组件状态是 prefs 的投影，两者不能错开。落盘策略写在 `settingsPreferences` 的注释里，避免以后又随手加回 `commit = true`。

### 规则页的「改完回读」收成一处

启用/停用、删除、改优先级、换目标包名、归组、导入合并，十几个入口原来各自抄一遍 `repository.xxx()` + `rules = repository.readRules()`，新增入口很容易漏回读、界面停在旧列表上；而且这些调用都压在点击回调（主线程）上。现在统一走 `mutateRules {}` / `mutateRulesFor {}`：改动和回读都在 IO 线程做完，结果和回读一起回主线程；需要提示调用方拿结果的（「已设为第一优先级」「换了 3 条」）走后者，失败也有日志和回调。

### 结构债清账

- `AppScreen` 里二十来个 `remember` 的开关状态收进 `AppSettingsState`。原来「声明」和「整体重读」是两份平行清单，加一个设置项要改两处，漏一处就表现成「整包导入备份后某个开关还是旧值」。现在只有一份。
- 设置页的备份/导出/导入流程（4 个 launcher 的回调体、导入预检三分支、`runImport`、三个弹窗的状态）整段搬进 `SettingsBackupFlow`，页面主函数里少 150 行 IO 逻辑，只留「点按钮 → 交给 launcher」。
- `RuleComponents.kt`（808 行）按用途拆成 `SystemLinkCards`（系统链接卡片）、`RuleBars`（多选条/排序条/分类胶囊）、`RuleRows`（规则卡片/分组标题/目录行/层级标题）。

### 通知模式与后台线程

- 跳转提醒方式原来是到处比字符串（协调器里一个人比了七八次），加一种模式必然漏改某处。`JumpNotificationMode` 挪到数据层，读设置时直接转枚举，各阶段只对枚举做判断。
- 4 处裸 `thread {}` + `runOnUiThread` 全部换成协程：页面里用 `rememberCoroutineScope`，剪贴板重定向解析这类没有 Composable 作用域的地方用新增的 `AppIoScope`。异常以前抛在线程里没人接，现在至少进日志；`loadSystemLinks`、系统链接测试也顺手把结果和失败提示都收在同一个协程里。

### 文案

- 「首选应用超过两个」的省略文案（`夸克、115 等 3 个`）、新建网盘链时的组名「网盘」，从 Kotlin 里挪进 `strings.xml`，英文包同步补。
- 「过期 N 封」的时长说明原来在代码里拼中文（`42 分钟`），界面切成英文照样出中文单位。现在只算档位（`ageParts`）和数值，单位走资源；对应单测改为断言分档与数值，13 条断言全部保留。

## v1.111

第四轮体检落地：把主线程上的读写盘全部挪走、把散在各处的同一套判定和文案收口。没有新页面。

### 进页面不再先卡一下

规则一多，进规则页就是「白屏一拍再出列表」：首帧在组合里同步读规则文件，回到前台在 `ON_RESUME` 里再读一遍规则 + 命中次数，`normalizeBuiltinRules` 还会当场写盘，导入规则包读文件也在主线程。现在：

- 规则页首帧先显示进度圈，规则、分组、命中次数一次性在 IO 线程读完再渲染；`ON_RESUME` 的重读也放到 IO，不再卡住回前台那一帧。
- 内置分类同步、网盘链补建、分组归位这些「算一次就写一次盘」的动作整段挪进 IO。
- 规则包导入选中文件后的读取改成 IO，和设置页那条路径保持一致。
- 诊断页的规则库体检要逐条问 `PackageManager`「这个 App 装了没」，整段挪进 IO；点「停用重复项 / 删除多余项 / 重置使用频率」的写盘也跟着走 IO。
- 规则编辑页不再在首帧读全量规则，只读要编辑的那一条，读完再渲染表单。

### 文案与英文包对平

`values-en` 比中文少 15 条（剪贴板链路、短信测试组、日志级别提示等），补齐；另外把 16 条硬编码在 Kotlin 里的用户可见文案收进 `strings.xml`：短信来源（尾号/未知号码/过期几封）、QQ 邮箱来源名、检查更新失败、系统链接「链接为空 / am 退出码」、规则导入的跳过原因。英文包同步补了对应条目，两份现在都是 616 条。`"验证码 $code"` 这条没动——它不是展示文案，是喂给统一提取器的关键词。

### 同一套判定只留一份

- 「网盘兜底浏览器」原来在内置层推导和网盘链合并里各写一遍（`BROWSER_PACKAGES || 名字含浏览器 || Edge`），改一处漏一处就会出现「列表写着第三层、合并后跑到第二层」。新增 `DefaultRuleGroups.isBrowserFallback()`，两处共用，`RuleRepository` 里那份重复常量删掉。
- 「跳转通知模式」原来是三段映射：`SettingsRepository` 存字符串 → `JumpNotificationMode` 枚举 → 设置页选项表，首页又自带一份 `when(String)`。首页改用枚举 + 设置页那张表（`jumpNotificationModeLabel()`），加新模式只改一处。

### 系统链接详情页并回统一脚手架

这个页面自己拼 `Scaffold + TopAppBar`，加载态还把页面标题 `rule_system_link_title` 当占位文字显示，看着像标签错位；整段函数体还多缩进了一层。现在走 `SecondaryPageScaffold`，标题栏形态和规则编辑/规则浏览一致，加载态换成进度圈。

### 剪贴板广播加兜底闸门

`ClipboardTextReceiver` 必须 `exported=true`（hook 跑在被 hook 的 App 进程里，不是 system_server，加签名级权限连模块自己都发不进来），等于任何 App 都能广播触发规则、写记录。权限堵不住，改在入口限流：同一来源 1 秒只认一条、文本上限 8KB，超限直接丢并留日志；`AndroidManifest` 里写清为什么不能加权限。

### 清理

- 删掉零调用的 `EventLogRepository.clear()`。
- 删掉建项目模板残留的 `ExampleUnitTest` / `ExampleInstrumentedTest`（`assertEquals(4, 2+2)`）。
- `RuleDialogs.kt` 改名 `RuleCreateDialogs.kt`：它和 `RulesDialogs.kt` 只差一个 s，前者管新建/首选应用/批量删除，后者管移动分组/导入。
- `SettingsRepository` 里的邮箱账号、授权码、轮询游标与 IMAP 状态整段搬进 `MailAccountStore`，那边保留同名转发，调用方不用改。

## v1.110

第三轮体检落地：一个入口找不着、三处计数与写盘口径不一致、一条永远走不到的分支，加上四块结构收口。没有新页面。

### 邮箱验证码不再被短信开关连坐

设置页里「邮箱验证码」那一行整个被 `if (smsCodeEnabled)` 包在短信卡里：短信开关关着，邮件验证码就没有入口——可它自己有独立开关，注释里也写着「和短信互不影响」。现在邮箱验证码是短信卡下面的一张独立卡片，短信怎么关都在，点进去仍是原来的邮件详情页。

### 命中有计数了，删规则也会掉计数

- 点岛上的按钮、从候选页选一个目标跳过去，以前不记使用频率——只有「直接跳」那一路记。同一个规则从不同入口跳，次数差得莫名其妙。现在三条路统一在 `PendingJumpCoordinator.confirm()` 真跳成功那一刻记一次，`PendingJump` 带着 `ruleId` 传下去，不会重复计。
- 删规则、导入覆盖规则库、清空规则库、清理停用规则，都不同步清计数表：删掉的规则 id 一直留在表里，诊断页的「按使用频率」和规则页的累计命中会随时间虚高。`RuleRepository` 在删改后调 `RuleUsageStore.retainOnly()`，只留还存在的规则 id。

### 邮件验证码那条从没显示过的通知文案

`Status.RunningReadLogs` 依赖 `READ_LOGS`，它只发给系统或签名应用，普通模块永远拿不到。上一版把权限声明删了以后这个分支就是死代码，`startWithReadLogsFallback()` 永远落到 else。整链删除，前台服务通知改成实话：「Shizuku 未运行，剪贴板监听未启动」。

### 首页进前台不再可能卡在写盘上

活动记录原来的 `read()` 发现数据脏了会**当场**同步写文件——而首页 `ON_RESUME` 就在主线程调它。现在写盘交给单线程执行器（1 秒合并一次），`record()` 只改内存并排一次 flush，`read()` 变成纯读快照。清理过期条目也从同步写改成标脏，等下一次合并写。

### 结构收口

- 三个 tab 页各写一遍 `Scaffold` + `TopAppBar` + `MiuixScrollBehavior`，现在共用 `AppTabScaffold`，标题栏的圆角、滚动行为只有一处定义。
- `SettingsPage.kt` 978 行拆成三份：`SettingsSections.kt`（六个分组卡片，只吃值 + 回调，367 行）、`SettingsOptions.kt`（下拉选项表与关于页链接，62 行）、`SettingsPage.kt`（搜索、滚动骨架、导入导出确认框，717 行）。
- 硬编码的展示文案收进 `strings.xml`：`"字"` 走 `unit_char_count`，日志里的「图片码未识别」改成结构化字段 `imageMiss`，旧条目靠前缀识别，升级不会把历史记录改乱。

### 清理

- `strings.xml` 里四条挤在同一行的 `<string>`（中英各两处）拆成独立行，`<resources>` 校验通过。
- `build.gradle.kts` 五处乱码注释重写（之前被按 GBK 读过一遍）。

## v1.109

这一版只做结构，界面和逻辑一行没改：把两个最大的文件按「谁跟谁一起变」拆开，为后面改它们铺路。

### 规则页：三个自绘对话框挪到 `RulesDialogs.kt`

移动分组、导入、导入确认这三个弹窗原来直接写在 `RulesPage` 的列表渲染中间，和页面状态挤在同一个函数里——改一句弹窗文案，要往回翻几百行确认它依赖哪几个临时变量。现在它们只接受「值 + 回调」，状态和仓储调用仍留在页面，弹窗本身不碰数据。

`RulesPage.kt` 从 1345 行降到 1169 行，`RulesDialogs.kt` 271 行。

### 主框架：底栏与页面底色挪到 `AppDock.kt`

`Tab` 枚举、`DockTabs`、`FloatingDock`、`appBackground` 都是纯展示、不碰页面状态的，搬到 `AppDock.kt`。`AppScreen.kt` 从 930 行降到 846 行。

顺带清掉这次搬走后 `RulesPage.kt` 里 10 条失效的 import（`horizontalScroll`、`rememberScrollState`、`ToggleableState`、`TextOverflow`、`heightIn`、`RoundedCornerShape`、`Checkbox`、`TextField`、`WindowDialog`、`ButtonDefaults`）。

### 行为变化

没有。这一版不发新功能，装上去看不出区别，风险也只会来自「搬错东西」——构建通过即可认为等价。
## v1.108

第二轮体检落地：口径、图标、权限、网络安全配置各修一处，没有新增入口。

### 命中次数只剩一个口径

规则页读的是活动记录里最近三天的命中条数，诊断页的「按使用频率排序」读的是另一张累计表，同一个规则在两个页面能差出好几倍。更糟的是累计表在任何一次「命中」时就 +1——包括命中之后因为「跳回来源 App」被忽略的那种，用户根本没跳过去也算一次。

现在两处都读同一张累计表，且只在真正要跳的时候才 +1：被忽略、算不出参数、没匹配到目标，都不再计。规则页的文案改成「累计命中 N 次」，说明它不再是「最近三天」。

### 通知栏小图标统一

跳转确认、邮件验证码、短信验证码三条通知用的是系统菜单图标（一个跟本模块无关的上箭头），前台服务通知用的又是彩色启动图——状态栏里这两个都认不出是谁。新增 `ic_notification`（单色链接图标），四处小图标改成同一个。

### 短信权限有了可点的入口

短信验证码开关打开时会申请一次 `RECEIVE_SMS`，之后再也不管。用户当时点了「拒绝」，或者系统只给了一次机会，首页的权限栏里什么都没有，只能在设置里把开关关掉再打开才能再弹一次。

现在开关开着、权限却没授时，首页权限卡会出现「短信权限 · 点按重新申请」，点一下直接弹系统授权框；被拒绝时给一条提示，说明部分机型会收不到码。

### 明文 HTTP 收窄成白名单

之前是全局 `usesCleartextTraffic="true"`：任何一个域名都能走明文。实际只有「用户复制来的老式 http 短链要跟一次 301」需要它。改成 `network_security_config`：默认禁止明文，只对 t.cn、dwz.cn、url.cn、m.tb.cn、s.click.taobao.com 这几个短链域名开口子。

白名单外的 http 短链会解析失败，但不会跳错：解析拿不到结果就把原始链接交给目标 App，仍然能打开，只是少跟一跳。

### 清理

- 删掉 `RuleUsageStore` 口径切换后没人再用的 `EventLogRepository.matchedCounts`。
- 删掉上一版自己引入、没有调用点的 `clearPackageLabelCache()`。
- 删掉批量条改文案后遗留的未引用字符串 `rule_action_change_package_short`。
- 剪贴板链路探针的时间格式收进 `AppTimeText.stampSeconds`，工程里不再有页面自带的时间格式化器。
## v1.107

这一版按「体检清单」把内部和界面上的毛病一起收了，不新增入口。

### 优先级只有一个真源了

以前 `priority` 字段和规则在 `rules.json` 里的数组顺序各说各话：真正决定命中顺序的是数组，界面上标的「第 N 优先级」只读 `priority`。删掉第一层、拖动排序之后两者会错开，界面写着第三优先级的那条其实排在第二。

现在以数组顺序为准，删规则、拖动、设首选、加候选、导入合并、启动归一之后都会把每组层号压实成 1、2、3…（同层连续的多条仍然共用一层）。删掉某个 App 之后，后面的候选会自动顺位回到第一优先级，组标题的「首选」不会再空着。

### 磁力/电驴组有了默认层级

内置的层级判断只覆盖网盘链、B 站和抖音，磁力/电驴组之前导入后层号是空的。补上 115 → 云取 → 迅雷 的包序，和规则包里的分层口径一致。

### 「云取层」的判断收进一处

云取特判原来在 `RuleGroup.inferTier` 和 `RuleRepository.mergeNetdiskChainIn` 各写了一份，改口径要改两处。现在统一成 `DefaultRuleGroups.isCloudFetchRule()`，磁力链合并也用它。

### 清空规则前自动留快照，可以恢复

「清空规则库」「清理已停用规则」确认后先整库写一份快照（`filesDir` 里的私有 JSON，只留最近一次），再从「更多 → 恢复上次清空」把整库增量合并回来。删除提示也改了：不再写「不可撤销」，改成写明会存快照、可从哪恢复。

### 规则页的几处观感与性能

- 组标题不再和第一行重复：第一层只有一个候选时，下面第 1 行已经写着它的名字和包名，标题只报「共 N 个候选」；第一层有多个候选时才写出首选是谁。右侧胶囊从「切换」改成「换首选」，和批量条、编辑页的入口区分开。
- 批量条上的「改应用」改成「批量换应用」，点之前就知道会改一批。
- 应用名走进程内缓存：规则页组合期不再每帧给几十条规则各查一次 PackageManager，没装的包也按 5 分钟缓存，不再反复抛异常。邮件应用标签共用同一份缓存。
- 诊断报告的复制改成「分享诊断报告 / 复制诊断报告」两项，报告正文补上版本号、规则库条数、命中条数、静态问题数。

### 清理掉的冗余

- 删掉没有调用点的 `RuleRepository.applyPackageOrdering()`（只剩被导入和启动归一使用的私有版本）。
- `AndroidManifest.xml` 去掉 `READ_LOGS`：日志读取本来走 Shizuku shell，普通应用拿这个权限从来不起作用。
- 删掉 7 条没人引用的字符串（验证码测试那组、`rule_tier_alternates`、`diagnostics_chain_probe_summary`）。
- 14 个文件里的重复 import 去掉。

## v1.106

### 停用的规则在多选态里能看出来了

进多选态后，右侧开关换成勾选框，停用状态只剩文字偏淡这一点区别，一条条挑着删根本分不清哪些是停用的。现在停用的行会在名称后面挂一枚「已停用」小标签，正常状态和多选态都显示。

### 顶栏「更多 → 清理已停用规则」

只删停用的那批，启用中的一条不动，二次确认里写明删多少条、不可撤销。一条停用规则都没有时点了不弹框。

## v1.105

规则库想清空只能一条条删、或者先全选再删，再不行就去清应用数据。

### 顶栏「更多 → 清空规则库」

规则页右上角「更多」里新增一项，点开是一次二次确认：写明会删掉全部 N 条（含已停用的）、分组配置保留、事后可以再导入规则包或从云规则下载。确认后一次写盘，规则库变空，主页和剪贴板处理随之回到「没有规则」的状态。

- 规则为空时菜单项点了不弹框，避免弹一个「删除 0 条」的空确认
- 只清规则，不动分组、系统链接名单、命中次数以外的设置

### 规则页三层链不再显示成两个「备选」

一条链有三层时（磁力/电驴：115 → 云取 → 迅雷），第二、三层各起一个「备选」小标题，看上去像两个互不相干的备选块。现在第二层起直接写「第二优先级」「第三优先级」，谁在谁后面一眼能看出来。

### 没装的 App 不再显示成「第三优先级」

App 没装时，列表会用规则名括号里的内容当显示名。之前给磁力/电驴规则起名写成「迅雷磁力链接（第三优先级）」，括号里的备注就被当成 App 名显示出来了。现在先查内置的包名 → 中文名表（迅雷、115、云取……），查不到才用括号里的别名。

## v1.104

规则页的分区把磁力/电驴藏进了工具类，导致「115 第一、云取第二、迅雷第三」这条链在网盘类里根本看不到。

### 磁力 / 电驴归到网盘类

`tool.magnet` 这条分组的大类从工具类改成网盘类，组名也从「115 离线下载」改成「磁力 / 电驴」。规则本身一条没动，`groupKey` 仍是 `tool.magnet`，老规则包照旧匹配；`realignBuiltins()` 会在升级后把已有设备上的分组名和归类一并对齐，不用重导规则。

改完网盘类里是两张并排的卡片：

- **网盘**：首选云取 → 备选各官方网盘
- **磁力 / 电驴**：首选 115 → 备选云取 → 备选迅雷

## v1.103

两个都是「诊断说得比事实多」引起的误判：一个是候选里混进了浏览器兜底，一个是把规则库的分层退让当成了错误。

### 浏览器兜底不再和专属 App 并列成候选

淘宝短链命中「淘宝短链」规则的同时，规则库里那条 `https?://` 浏览器兜底也命中，于是岛上摆出「淘宝 / Edge」两个按钮——看着像跳错地方。

现在把「通用浏览器」（能打开任意网址的那几个包，判定与「规则 vs 系统链接」同源）单独拎成一桶：**只要有一条专属规则命中，浏览器候选直接作废**；一条专属规则都没有时才轮到它。淘宝短链从此只给淘宝，网盘链仍是「云取 → 官方 App → 浏览器」的退让顺序，不受影响。

`resolveRuleCandidates` 多一个 `isGenericBrowser` 参数，默认不启用，诊断、测试这些只想看原始顺序的调用方行为不变。

### 「被前面规则抢先」不再当成问题

规则库本来就是分三层写的：云取 → 官方网盘 → 浏览器兜底，三层会刻意用同一条链接正则，前一层不可用才落到后一层。旧版静态体检把「同正则但排在后面」判成 `Shadowed`，一次刷出四十多条假问题，把真正的问题埋了。

现在删掉这类检查，静态体检只报三种真问题：触发正则编译不过、模板引用的捕获组不存在、目标应用没装。

## v1.102

v1.101 的探针把范围缩小到「文本进得来、处理侧挂了」，这一版解决它，并顺手把诊断页里两句误导人的话改成实话。

### 复制后没反应：把复制主链路和诊断代码拆开

现场证据是一条 `NoClassDefFoundError: zp1`：类名对应 `RuleDiagnostics.kt` 这个文件门面类（它带着几条 `Regex` 静态实例）。类静态初始化只要抛过一次，之后所有引用它的方法都会变成 `NoClassDefFoundError`，而排序函数正好和这些正则挤在同一个文件里、又跑在每次复制的主链路上。

现在：

- `orderRulesByUsage` 移到 `RuleUsageOrder.kt`，`stripTrackingParams` 移到 `TrackingParams.kt`，两个文件都是零静态状态，复制主链路不再依赖那个带正则的类
- 剩下那条占位符正则改成 `lazy` + `runCatching`，编译不过只会让「模板占位符体检」这一项失效，不会再连累类初始化；顺带把 `}` 写成 `\}`
- 排序、洗跟踪参数两步都改成 fail-open：出错就退回「原始规则顺序 / 原链接」，绝不让复制整体失败

### 异常不再只剩一个类名

日志缓冲和活动记录以前只写 `throwable.message`，碰上只有类名的异常等于什么都没说。现在统一走 `ErrorSummary`：`外层异常 ← 内层异常 ← 根因 @ 前 3 层栈帧`。接收器那条「处理异常」也从调试级升到基础级，默认级别就能留下。

### 诊断页多一行「规则链路」

「剪贴板链路」卡里加一行自检：点刷新会真的跑一遍排序、洗链接、正则编译，正常显示「正常」，异常直接把整条异常链贴出来。以后不用先复制一次再猜。

### 「交给系统」不再撒谎

用户没配分身时 `userId` 是 -1，以前拼出 `am start --user -1`（am 直接判非法），失败后界面还写死一句 `no url found`。现在 -1 走「当前用户」不带 `--user`，失败时显示 `am` 的真实退出码和第一行输出。

## v1.101

这一版没有宣称修好了什么，而是**先让「为什么没反应」这件事能被看见**。起因是复制淘宝分享文案后既没有岛也没有记录，而导出的日志是空的。

### 日志不会再有空文件

以前日志级别默认关闭，导出得到的就是两行文件头。现在点「导出日志」时如果级别不够，会先自动切到调试并提示「请复现一次那个操作，再导出一次」，不再把空文件递出去。

### 新增「剪贴板链路」

诊断页多了一张卡：显示监听方式、最近一次收到系统送来文本的时间、来源包名、字数，带「刷新」。

判读只有两条：

- 复制后时间**不变** → 文本根本没进 App（hook 那侧、粗筛、自家回流的判断出问题）
- 时间**变了**却没岛没记录 → 问题在处理侧，跟 hook 无关

这是不插线、不抓 logcat 也能定性的第一手证据。

### 两处静默分支补上记录

`ClipboardTextHandler` 里有两条路是「直接 return」：规则命中了但算不出跳转参数、WebView 场景判定为应忽略。它们以前既不留记录也不弹岛，正好和「复制后什么都没发生」长得一样。现在都会写进活动记录。

### 测试入口合并成一个

诊断页底部那个独立的「验证码测试」入口和弹窗删掉了，验证码并入「测试」卡：一个输入框一次判四档——链接规则、文本规则、系统链接、验证码。

### 超级岛探测卡片跟其他卡片对齐

它之前没吃满横向宽度，被内容撑窄了，夹在一堆同宽卡片里很显眼。现在与规则库、测试卡同宽同边距。

## v1.100

把上一版列出来的冲突清单全部收掉。五处改动都围绕同一件事：**同一个时刻只做一件事，而且别顺手动别人的东西**。

### 规则不再是「被系统链接跳过」的那个

以前系统链接处理（默认开）无条件抢在规则前面：淘宝、夸克、115 这类官方 App 能接走的链接，规则根本不参与，命中次数不计，规则里配的「跳转后清空剪贴板」也不生效，看起来就像规则时好时坏。

现在按落点分：

- 规则指向一个具体的 App（比如 `taobao_4` 指名 `com.taobao.taobao`）→ 听规则的，记命中、走规则自己的设置
- 规则只落到通用浏览器（规则包里常见的 `https?://` 兜底）而这条链接有专属 App → 交回系统链接，别让浏览器把淘宝链接抢走
- 规则没命中 → 才轮到系统链接兜底

设置页和诊断页的文案同步改了，不再写「优先交给系统」。

### 同一封验证码邮件只派发一次

通知监听抓到一次，15 分钟后 IMAP 轮询又从头翻到同一封（轮询只认 UID 游标，够不到通知监听那一侧），结果是同一个码写两遍剪贴板、弹两次通知。

邮件通道加了「同码 15 分钟内只派发一次」。代价写清楚：同一站点 15 分钟内重发一模一样的码，第二次会被吞掉。短信不受影响，重按「获取验证码」照旧放行。

### 分身不再把候选按钮挤没

目标 App 装了分身时，岛上的两个按钮被「主用户」「分身」占满，候选没地方站，只能靠点岛体进候选页——而多数人根本不知道那一页存在。

- 岛体正文在有候选时补一句「· 共 N 个目标」
- 候选页补出分身那几行：主用户 / 分身各一行，点哪一行就同时定下「用哪个用户」和「哪条候选」

### 清空剪贴板前先看一眼内容

原来是无条件清空。复制链接后 8 秒内岛才被点，中间要是来了一条验证码、或者用户又复制了别的东西，那一份就被抹掉了。

现在三条路径都会比对：hook 在 system_server 里读当前剪贴板（那边读不需要权限）、Shizuku 的前台 Activity 读、App 自己读。内容已经换了就不清——跳转照跳，别人的剪贴板不动。读不到内容时按老行为清，这是唯一没法判断的情况。

### 两条焦点通知不再互相顶掉

系统只允许一条超级岛。跳转岛还在等人点，验证码岛一弹出来就把两个按钮顶没了。

跳转岛现在会登记「我占着焦点位多久」（单候选 5 秒，多候选 8 + 5 秒），验证码岛到点先看一眼：还占着就排队，最多等 13 秒；等不到就退化成普通通知，内容不丢，只是不抢岛。

### 其它

- 单测 107 → 114 条（新增邮件重复窗口 3 条、焦点位 4 条）
- 改动集中在 hook 与通知侧，装完需要重启手机（或软重启系统框架）才生效

## v1.99

一次功能互相冲突的排查，先修掉最确定的那条：**本模块自己写进剪贴板的文本，会被当成「用户复制」再跑一遍规则**。

具体表现是在跳转历史里长按复制一条链接，剪贴板刚变，hook 立刻又把它当新复制送回来，命中同一条规则，于是又弹一次岛、又记一条活动记录、规则的命中次数也被自己刷高。同样的问题还有三处：诊断页「复制报告」、规则编辑器里「复制规则 JSON」、以及规则编辑器里点占位符把示例链接复制走——最后这条最烦，编辑规则时复制个 `https://...` 示例就可能弹岛。

根因是 hook 侧只认「验证码」那一个 label（`hypercopy:sms-code`），而其他自家写入用的 label 是 `HyperCopy` 或中文说明，前缀对不上就被放行。

- 自家写入统一成前缀约定 `hypercopy:`：新增 `CLIP_LABEL_SELF_PREFIX`，普通文本复制的 label 从 `HyperCopy` 改为 `hypercopy:self`；验证码仍是 `hypercopy:sms-code`，老标签照样被前缀覆盖。
- hook 侧判断从「等于验证码标签」改成「以 `hypercopy:` 开头」，以后新增任何自家写入点都自动不回流，不用再逐个补白名单。
- 规则编辑器两处复制（规则 JSON、占位符示例）不再用中文说明当 label，回落到默认前缀。
- 新增 3 条单测 `ClipLabelTest`，锁住「自家标签必须带前缀」这个约定。

这一版没有改任何用户可见的开关：复制历史里的内容不再二次弹岛，就是修完之后唯一的体验变化。

## v1.98

淘宝这类「分享复制」的剪贴板终于能进链路了：带 Intent / Uri 的复制不再被当成「没有文本」。

根因在 system_server 里那个取文本的函数。它只看剪贴板第 0 个 item，而且只要这个 item 带 Uri 或带 Intent 就直接放弃。淘宝「复制链接」给出的 ClipData 恰好是这种形态——文案本身老老实实躺在 `getText()` 里，旁边却挂着一条 `tbopen://` 的 Intent 方便 App 互相打开。于是整条 `【淘宝】… e.tb.cn/…` 被静默丢掉：不弹岛、活动记录里连一条「未命中」都没有，看着就像复制完全没生效。

- 取文本改成逐条 item 三遍扫描：先纯文本，再 HTML，最后才看 Uri / Intent 里的 http(s) 链接；只有纯 Uri / Intent 且里面也不是网页链接时才放弃。
- 放弃时补一条 hook 日志（`clip has no usable text, items=N`）。以前这条路一点痕迹都没有，现在「复制了但没反应」至少能在日志里看出卡在哪一步。
- 顺带补上另一种同源情况：只有 HTML、没有纯文本 item 的剪贴板以前直接跳过，现在会取 HTML，链接规则照常能命中。

仍然尊重你原来的设置：命中后如果目标 App 就是来源 App，并且开着「避免跳回来源应用」，活动记录会留一条「同 App 不跳 · 淘宝」，但不会弹岛——这是刻意行为，关掉开关就能看到岛。

## v1.97

把后台耗电压成「该醒的时候才醒」：轮询会退避，广告邮件不再触发图片识别。

三处改的都是平时看不见、但一天跑几十遍的动作：

- **轮询间隔自适应**。原来定时 15 分钟一跳，夜里也照跳——`setAndAllowWhileIdle` 会真把设备叫醒，一次收信是握手 + 登录 + 选中 + 搜索 + 退出五六个来回。现在白天 15 分钟起、夜里按 1 小时；连着 3 轮没收到新邮件就翻倍退避，最多退到 1 小时，一收到邮件立刻回到最勤的档位。刚填完授权码、刚打开开关时退避清零，不会出现「刚配好却被告知半小时后再查」。
- **亮屏补查从固定 1 分钟改成随退避档位走（2 分钟 → 15 分钟）**。「锁屏看一眼时间又放下」以前等于每分钟拨一次 TLS；现在同样的操作最多两分钟一次，空查越多冷却越久。
- **邮件通知先过意图门**。以前任何邮件 App 的通知只要正文没数字，就拿通知里的图去跑 ML Kit，认不出再催一次收信——促销海报、发货通知全都会被拉去识别。现在先看正文/发件人有没有「验证码 / 校验码 / OTP / verification code」这类词，没有就直接返回；同一个邮箱 App 的图片识别还加了 60 秒冷却，连续弹几条广告只识别第一条。
- 轮询线程从「每次请求新建单线程池再 shutdown」改成常驻单线程，亮屏频繁时不再反复建线程。
- 新增 11 条单测：`MailPollPolicyTest`（夜间窗口、白天/夜间间隔、退避上限、连击清零与封顶）、`MailIntentTest`（中英繁命中、营销邮件拒绝、空输入）。

代价说明：意图门是保守的，通知里既没数字也没这些词的邮件不会被即时处理，靠定时轮询兜底（最长 1 小时）。真正的验证码邮件标题/摘要几乎都带这些词。

## v1.96

过期被跳过的邮件不再静默，「过期 N 封」进活动记录。

轮询被系统掐掉、或者手机长时间深度省电之后再恢复时，收件箱里那批码早就过了 30 分钟新鲜期。派发出去只会让人拿着废码反复填错，所以照旧不发——但以前连一条记录都没有，用户在首页和活动记录里看到的是「什么都没发生」，实际是「收到了，只是晚了」。

- 一次轮询只记一条：`过期 3 封 · QQ邮箱`，有可信发送时间时补上最久的那封有多旧，如 `过期 3 封（最早 2 小时前） · QQ邮箱`。
- 记的是验证码事件、没有 code，所以自动进「错过 N 条」计数和活动记录页的「未识别」筛选：一眼能分清「根本没收到」和「收晚了」。
- 时长说成人话（`42 分钟` / `2 小时` / `3 天`），不出现「180 分钟」这种读起来要心算的写法。
- 邮件头的 `Date` 缺失或被解析成 0 时，只写封数不写时长，不编造一个假的老化时间。
- 新增 4 条单测（`MailStaleAgeTest`）：不到 1 分钟 / 分钟 / 小时 / 天，含 0 与负数。
## v1.95

活动记录页加了「全部 / 未识别」筛选。

排查漏取码时最费劲的是翻记录：100 条里可能只有三五条是「验证码来了但没提取出来」，剩下全是命中、跳过、超时。现在顶部两个 chip 一切就能只看未识别的那些。

- **筛选判据和首页共用一套**：`EventEntry.isCodeMiss()` / `isImageMiss()` 抽到 events 包里，首页的「错过 N 条」和本页筛选数的是同一批记录，不会再出现「首页说 3 条、进去只找到 1 条」。
- **筛空有话说**：「这段时间没有未识别的验证码」，不留一块空白 Card 让人以为加载失败。
- **切筛选时自动收起展开状态**：筛出来只有几条还维持「展开」看着像列表被截断。
- **筛选时跳过「成功跳转」整段**：那部分是跳没跳成，和漏取码无关，留着只会把要看的几行挤出屏幕。
- 新增 3 条单测（`isCodeMiss` 判据、`isImageMiss` 只认图片前缀、筛选后保留的下标）。
## v1.94

图片码的第二次尝试从「放大」换成「灰度 + 对比度拉伸」，放大降为兜底。

先自查了上一版留下的疑问：`1234 5678` 这种四四分段其实早就支持——中文正文走的是去空白视图，英文正文有 `joinsCodeSplitBySpacesInEnglish` 的单测兜着，不需要再加拼接逻辑。真正的问题不在分段，而在**图本身没有对比度**：码印成浅灰、白底、再被邮件压缩一次，识别器看到的是一整片灰，什么都不认。

- 第二次尝试先用 2%/98% 分位做灰度拉伸，把有效层次铺满 0–255；拉伸后仍然认不出才退回放大两倍。
- 图本身层次不足（跨度 < 24 级）直接跳过增强：没对比度的图硬拉只会把噪点拉成黑斑。
- 逐行读像素，内存只占一行，不再为一整张图开 `IntArray(width * height)`。
- 可写副本 `copy(ARGB_8888, true)` 上动手，通知传来的位图绝不被就地修改。
- 新增 7 条 JVM 单测（`MailImageContrastTest`）：亮度换算、切尾窗口、层次不足拒绝、拉伸映射、越界夹取、退化窗口。
## v1.93

首页把「错过几条验证码」摆了出来。

以前验证码没提取出来只在活动记录里留一条，得主动翻才看得到——用户的现象是「验证码没来」，实际上来了只是没认出来。这一版在首页「活动记录」那一行的摘要后面直接挂上计数：

- 有错过时显示 `最近 12:30 · 命中 · 错过 3 条`，图片码多的话显示 `错过 3 条（图 2）`，一眼能分出是关键词不够还是识别不行。
- 没有错过时和以前完全一样，不占版面。
- 数的是「验证码事件的 code 为空」的条目，不靠匹配文案：成功提取的码一律带 code，这条界限比字符串稳，改文案不会让数字突然归零。
- 图片码的固定前缀收成 `EventLogRepository.IMAGE_MISS_PREFIX`，写记录和数记录共用同一个常量。
- 新增 6 条 JVM 单测（`CodeMissSummaryTest`），覆盖空历史、成功提取、普通未识别、图片码、混合、其他事件类型。
## v1.92

图片码识别加了一次放大重试。

邮件里的码图常常只有几十像素高，直接喂给识别器时数字糊成一团，`0` 和 `8`、`5` 和 `6` 全糊在一起。这一版在「认出了字、却一个数字都没有」时把原图放大两倍再认一次：

- **只在有字没数字时重试**。一个字都没认出来说明图里大概率没有文字（logo、横幅），放大只会白花时间，直接返回。
- **只给第一张图重试**。一封邮件塞三张图的情况，码基本在第一张；每张都重试会把一轮轮询从十几秒拖到半分钟。
- **重试限时 4 秒**（正常识别是 8 秒）。认不出就认不出，不能把轮询拖长。
- **放大上限 2400px 宽**，本来就很大的图不再放大。
- 缩图与放大统一走 `scaleTo`，自己造出来的位图一律回收，传入的位图不碰（通知对象可能还在用）。

识别不出码时仍按 v1.90 的规则记一条「图片码未识别 · QQ邮箱 · 发件人」。
## v1.91

让「图片码未识别」这条记录能指认到具体哪一封邮件。

v1.90 只记到「图片码未识别 · QQ邮箱」，用户看到后还是得把整个收件箱翻一遍。现在记录里带上发件人：

- **发件人**：解析 `From:` 头并解编码词（`=?UTF-8?B?...?=`），压掉多余空白后截断到 60 字。记录形如「图片码未识别 · QQ邮箱 · Apple <no_reply@email.apple.com>」。
- **通知通道**：通知标题在邮件 App 里通常就是发件人，直接拿来做同一条记录的第三段。
- **限流改成按发件人算**：以前整条通道 10 分钟只记一条，两封不同来源的图码邮件会互相挤掉；现在不同发件人各自一条，同一个发件人仍 10 分钟一条。

单测新增 2 组（`From:` 解码、缺失时为空）。
## v1.90

图片码从「沉默失败」变成可见事件。

以前一封只有图片的验证码邮件，认不出码就是彻底没动静：不写剪贴板、不弹通知、活动记录里也没有一条，用户只知道「验证码没来」，翻遍 App 也看不出是漏在哪一步。现在两条通道都会留痕：

- **轮询通道**：正文取不到码、OCR 也认不出纯数字时，记一条「图片码未识别 · QQ邮箱」。
- **通知通道**：通知里确实带了图却没认出码时同样记一条，然后才去催 IMAP。
- 限流沿用「同一来源 10 分钟一条」，且与普通「未识别」分开计（key 前缀 `ocr:`）——同一封图码邮件先记图片那条，不该把普通未识别的额度一起吃掉。

这样下次再遇到「验证码没来」，活动记录里能直接看到是哪一封、卡在图片识别这一步。

单测新增 1 组（图片未识别独立限流）。
## v1.89

第三轮自查。这一版没动提取规则，打的都是「规则对了但时机不对」的问题：

- **旧邮件不再当新码**：兜底通道翻的是「最近 7 天、最多 10 封」，里面躺着几天前的验证码。现在会读 `Date:` 头，只有 30 分钟内的邮件才提码，旧邮件照常推进游标但不派发。日期解析不出来（没有 `Date:` 或格式怪）时按「不知道」放行，宁可偶尔多提一次也不误拦。
- **首次运行只记账**：游标为空时那批邮件一律不派发，只把最大 UID 存下来。否则第一次打开这个功能，剪贴板会被几天前的旧码覆盖。
- **短信和邮件同一码只处理一次**：很多站点登录时两个通道各发一条、码还一样。以前会写两遍剪贴板、叠两条通知。现在同一个码 60 秒内只要已经从另一条通道来过，后来的直接丢掉。短信与短信之间不受影响——同一家连发两次是用户重按了「获取验证码」，得让过去。
- **通知里的大图也认**：邮件 App 的通知有时只写「请查看邮件」，码在附图里。现在先认通知自带的大图（`EXTRA_PICTURE` / BigPicture），认到纯数字码直接派发，认不到再催 IMAP 轮询。OCR 在专用后台线程跑，不占通知回调的主线程；宽度超过 1600px 先缩一次。
- 单测新增 7 组（邮件新鲜度 4 组、`Date:` 解析 2 组、跨通道判重 3 组中复用 1 组），CI 上 `testDebugUnitTest` + Release 编译全绿。
## v1.88

v1.87 发布后的第二轮自查，打的都是上一版结尾自己列出来的短板：

- **长 token 兜底**：常规上限之外（数字 ≤16、字母数字 ≤12）再补一条兜底路径，关键词 30 字内的 13–24 位长串也能取到，`a1b2c3d4e5f6a7b8` 这种 18 位 hex 不再漏。兜底必须含数字、且要过促销和订单语境两道闸，纯英文单词（`authentication`）不会被当码。
- **被空格拆开的码**：`1234 5678 9012` 这类分段码会拼回一整串（最多 18 位）。只认「空白 + 至少 3 位数字」，遇到中文、逗号、句号立刻停——`验证码 4821，订单号 903412` 里的逗号就是分界线，不会拼错。
- **长串看语境**：9 位以上的候选落在订单号、运单号、金额、客服电话语境里直接丢弃。11 位手机号也满足「4–12 位字母数字」，以前会被前面那条字母数字规则捞走写进剪贴板。
- **OCR 只采信纯数字**：图片识别出来的文本再过一遍提取器（`digitsOnly` 模式），字母最容易认错（`0/O`、`1/l`），认错一个音就是错码。OCR 取不到纯数字码时返回原文记日志，不再拼一句话硬塞。
- **关掉 OCR 就不解码图片**：`ImapClient` 多一个 `collectImages` 开关，关掉时连 base64 都不解，省流量和内存。
- **纯图片码邮件不用干等 15 分钟**：通知正文里没有数字时不再直接返回，而是触发一次轮询（沿用「亮屏 + 1 分钟内不重复」的限流）。
- 单测新增 5 组（长 token 兜底、订单语境不误取、空格拆码拼接、手机号不当码、`digitsOnly` 跳过字母），JS 镜像 59 条全通过。
## v1.87

v1.86 发布后的自查补丁，三条都是「该给码却没给」的漏取：

- **`off` 不再误伤正经邮件**：促销词判断改成英文按词边界匹配。以前 `off` 是子串匹配，`Microsoft Office`、`Special offer` 里的 `off` 会被当成促销语境，把真验证码 `AB12CD` 一起丢掉。
- **紧跟规则扫全部关键词**：以前只从「出现位置最靠前的那个关键词」往后量，`Your verification code is: 123456789012` 里最早命中 `verification`，gap 跨过 `code is:` 就超长、判成不挨着，14 位 token 因此漏取。现在扫所有关键词的所有出现位置，取 gap 最短的那个；同时 gap 允许「分隔符 + 连接词」组合（`is:`、`：为`）。
- **全角数字与字母**：`１２３４５６`、`ＡＢ１２ＣＤ` 先归一成半角再匹配——少数国产 App 的邮件模板就这么写，以前整条链都认不出来。
- 单测新增 3 组（Office/offer 不误伤、分隔符+连接词 gap、全角数字与字母）；JS 镜像用例从 47 条扩到 54 条全通过。

## v1.86

- **超长 token**：紧跟关键词的数字上限从 10 位放宽到 16 位，字母数字混合从 8 位放宽到 12 位——`验证码：a1b2c3d4e5f6a7b8` 这类长串以前直接漏掉。纯数字仍限 4–8 位：订单号、金额都是长数字，放宽了更容易给错码。
- **误报抑制（优惠码）**：候选码前后 40 字内出现 `off`、`%`、`discount`、`coupon`、`promo`、`voucher`、`优惠`、`折扣`、`满减`、`返现`、`立减`、`特价`、`券` 时，字母数字型候选直接丢弃。修掉 `Use code SAVE20 for 20% off` 把优惠码写进剪贴板并弹岛的问题；纯数字候选不受影响，`验证码 482913，下单立减 20 元` 仍能取到。
- **误报抑制（纯单词）**：纯字母候选只认全大写。`Your verification code has expired` 以前会把 `Your` 当验证码，现在会跳过。
- **通知通道扩容**：内置名单从 QQ 邮箱一家扩到 11 家（Foxmail、网易邮箱、Gmail、Outlook、系统邮件、三星 / 华为 / 荣耀 / vivo / OPPO 邮件）。另在邮箱详情页加了「追加监听的邮件应用」，填包名即可，小众客户端不用等发版。
- **图片验证码 OCR**：邮件正文一个数字都没有、但邮件里有图片时，用随包的 ML Kit 中文识别器（不依赖 Google Play 服务）认图里的字，再走同一套提取规则。正文能取到码的邮件绝不做 OCR。设置页可关；单封最多 3 张图、单张 4KB–2MB、总超时 8 秒。代价是安装包体积明显变大。
- 单测：提取器新增 5 组用例（长 token、长订单号不误取、优惠码上下文、优惠文案里的真验证码、纯单词不误取）。

## v1.85

- **紧跟优先**：关键词后面只隔了空格 / 冒号 / 等号 / 「为 / 是 / is」的数字，直接认它。修掉一类会**给错码**的情况——`验证码 4821，订单号 903412` 以前按位数优先取回 6 位订单号，用户能提交但永远不对。紧跟时数字上限从 8 位放宽到 10 位。
- **关键词被切散也能认**：关键词定位增加「去空白」视图。HTML 邮件去标签后留下的空格（`验 证 码`）以前会让整封邮件判成「没有验证码」，现在能命中，`hasKeyword` 同步改口径，不再误记为「未识别」。
- **英文关键词忽略大小写并补齐写法**：`OTP`、`verification number`、`one-time password` 现在都能认；`Code` / `CODE` / `code` 不用在表里各写一遍。`pin` 故意不加——`pinned`、`spin` 太容易误命中。
- **HTML 去标签不再切断词**：行内标签（`b`/`span`/`a`/`sub`/`sup` 等）直接删掉而不是换成空格，`验<b>证</b>码` 不再变「验 证 码」，`<b>12</b><b>3456</b>` 不会被拆成半截。块级标签仍留空格，防止两段文字黏成一个词。
- **零宽字符与数字实体**：`&#8203;` 这类防爬插入的零宽字符会被解码后清掉，`48&#8203;2913` 能还原成 `482913`。
- 单测：提取器新增 7 个用例（紧跟优先、非紧跟仍按位数、10 位码、关键词被空格切散、零宽字符、英文大小写与三种新写法），新增 `ImapClientTest` 4 个用例覆盖 HTML 去标签。

## v1.84

- **邮箱验证码（仅 QQ 邮箱）**：邮件 App 的通知里带「验证码 123456」时，直接走短信那套已有链路——写剪贴板、超级岛、自动填入全都复用。设置页多一个独立开关，点进去是详情页：QQ 邮箱已接入，网易 / Gmail / Outlook 标「待开发」。
- **IMAP 兜底通道**：手写的最小 IMAP 客户端（`SSLSocket`，无第三方邮件库），`imap.qq.com:993` 登录后只读 `INBOX`，一律 `BODY.PEEK[]` 不置已读。首次取最近 7 天、最多 10 封，之后按 UID 游标增量拉，不重复读。
- **调度**：15 分钟一次的单次闹钟（`setAndAllowWhileIdle`，每轮重排），外加亮屏 / 回到 App 时补查一次；息屏不跑，1 分钟内不重复跑。
- **授权码**：在网页版 `mail.qq.com` 生成 16 位授权码，App 里手动填写，界面上只露末四位。导出中心新增「包含授权码」开关，默认关（脱敏导出，换机后重填一次），勾选才是可迁移的完整备份。
- **失败要说话**：授权失败不再静默，详情页标「授权失败，请重新生成授权码」，并只在状态翻转时弹一次通知。
- **首页提醒**：权限栏新增「QQ 邮箱通知」一行，仅在启用邮箱验证码、且 QQ 邮箱 App 自己的通知被关掉时出现。

## v1.83

- **导入入口自动认文件**：`设置 → 备份与恢复 → 导入` 只剩一个入口。整机备份按快照全量恢复，只含 `rules` 的规则包（含裸 JSON 数组）自动走增量合并，认不出的文件直接提示，不再当成备份导进去报「已恢复 0 项」。
- **诊断页兜底**：验证码关键词、自定义正则、分身用户 ID 三处配置读取失败即用默认值；规则统计与诊断结果计算、链接测试、验证码测试、系统链接测试全部 `runCatching`，出错只在对应栏显示原因，不再带走整页。
- **崩溃落盘**：进程级未捕获异常先追加到 `hypercopy_crash.txt`（保留最近 24k 字符）再交给系统原处理器，`导出 → 诊断日志` 会带上 `# crash` 段。

## v1.82

- **命中次数**：规则页的命中数改为统计活动记录里的 `Matched` 事件，和「活动记录」同源，读数与开关同一行高。
- **分层序号**：每层序号从 1 重新起算（首选 1、备选 1、备选 2…），不再跨层累加。
- **云规则已装判断**：按「包名 + 名字主干」判定，回前台自动刷新；已下载的规则不再提示「安装」。
- **同 App 合并**：同一 App 跨层级的规则合并成一行，层号取最小值。
- **候选页可辨识**：副标题改为「规则名 · 包名」，首选行追加「首选」标记。
- **规则包**：随包附 91 条规则，其中 81 条开启「跳转后清空剪贴板」。

## v1.81

- 提示岛分阶段收缩：大岛展示 8 秒 → 收成小岛 5 秒 → 消失；点小岛可再展开成大岛。

## v1.80

- 多候选窗口的停留时间从 20 秒收到 8 秒。

## v1.79

- **多候选跳转**：同一条复制内容有多条规则可命中时，按优先级链给出候选，岛上除主按钮外提供次级候选，也可进候选页挑选。
- 新页面 `JumpChoicePage` / `JumpChoiceActivity`。

## v1.78

- 规则静态体检（`RuleAuditKind`）：停用目标未安装、正则编译失败、被同层更靠前规则遮蔽等问题在规则页直接标出。
- 规则编辑页显示层号；跳转结果写入活动记录。

## v1.77

- UI 尺寸与标题收口：卡片内边距、标题层级、按钮高度统一。

## v1.76

- 去重清理：合并重复的文案、组件与工具方法。

## 早期版本（v1.34 – v1.75）

这一段按主题归并，细节已并入上面的现行行为：

- **验证码**：短信验证码提取引擎、通知监听优先 + IMAP 兜底、按键注入自动填入、超级岛提醒与右侧复制按钮。
- **备份与导出**：整机备份格式（prefs + 规则 + 分组）、导出中心（备份 / 规则包 / 诊断日志）、导入前摆账确认。
- **云规则**：云规则页、版本比对、短信关键词包账本。
- **规则管理**：分组管理弹窗、包名一键切换、权限收口、首启引导。
- **功耗**：按监听模式拆分的优化——触发索引指纹跳过重编译、息屏不唤醒、命中计数批量落盘、规则读取 TTL、排序结果缓存。

## v1.28 – v1.33

- **v1.33**：按监听模式拆分的功耗优化——触发索引指纹跳过重编译、息屏不唤醒、命中计数批量落盘、规则读取加 TTL、排序结果缓存；Shizuku 侧把取前台包与拉起 Activity 合并成一次 shell 调用并改用阻塞等待。
- **v1.32**：规则卡片左右留白加宽。
- **v1.31**：规则页改为每个分组一张卡片，带优先级链的分组排在前面。
- **v1.30**：单 App 分组只保留一行，去掉重复的组标题。
- **v1.29**：缩进步进加宽，支持导出规则 JSON。
- **v1.28**：新增规则诊断页；规则包带 `schemaVersion` 2；同层候选按实际命中次数排序；可选去除链接跟踪参数。