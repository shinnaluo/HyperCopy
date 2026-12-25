package io.github.hypercopy

object Config {
    const val APPLICATION_ID = "io.github.hypercopy"

    const val PREFS_NAME = "hypercopy_settings"
    const val KEY_LOG_LEVEL = "log_level"
    const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
    /** 用户点过「跳过此版本」的那个版本号：再检查到同一个版本就不再弹。 */
    const val KEY_SKIPPED_UPDATE_VERSION = "skipped_update_version"
    const val KEY_HIDE_FROM_RECENTS = "hide_from_recents"
    /**
     * 桌面图标隐藏。
     *
     * 原来只存在组件启用状态里，备份导不出来也恢复不了；现在和别的开关一样进 prefs，
     * 组件状态由它推出来，导入后重放一次就能对上。
     */
    const val KEY_HIDE_DESKTOP_ICON = "hide_desktop_icon"
    const val KEY_COLOR_MODE = "color_mode"
    const val KEY_JUMP_NOTIFICATION_MODE = "jump_notification_mode"
    const val KEY_MIUI_ISLAND_BYPASS_RESTRICTION = "miui_island_bypass_restriction"
    const val KEY_APP_LIST_WORK_MODE = "app_list_work_mode"
    const val KEY_IGNORE_JUMP_APP = "ignore_jump_app"
    const val KEY_DETECT_CLONED_APP = "detect_cloned_app"
    const val KEY_CLONED_APP_USER_ID = "cloned_app_user_id"
    const val KEY_SYSTEM_LINK_HANDLING = "system_link_handling"
    const val KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP = "system_link_clear_clipboard_after_jump"
    const val KEY_SYSTEM_LINK_USER_ID = "system_link_user_id"
    const val KEY_APP_LIST_PACKAGES = "app_list_packages"
    const val KEY_STRIP_TRACKING_PARAMS = "strip_tracking_params"
    const val KEY_USAGE_ORDERING = "usage_ordering"
    const val KEY_LINK_INTERCEPT_ENABLED = "link_intercept_enabled"
    const val KEY_LINK_INTERCEPT_PACKAGES = "link_intercept_packages"

    /** 「按应用排除」：{包名: [域名/关键词…]}，JSON 存。只在点链接拦截里生效。 */
    const val KEY_LINK_INTERCEPT_EXCLUSIONS = "link_intercept_exclusions"

    /** 诊断用：最近几次「点链接」判定（hook 在 system_server 里算完推过来）。 */
    const val KEY_LINK_PROBE_ATTEMPTS = "link_probe_attempts"


    const val ACTION_HANDLE_CLIPBOARD_TEXT = "io.github.hypercopy.action.HANDLE_CLIPBOARD_TEXT"
    const val ACTION_CLEAR_CLIPBOARD = "io.github.hypercopy.action.CLEAR_CLIPBOARD"
    /**
     * 跳转成功后把剪贴板里那条带跟踪参数的链接换成洗净的版本。
     *
     * 和清空走同一条路（有序广播 → system_server 里读写剪贴板）：后台 App 在 Android 10+
     * 既读不到也写不进剪贴板，只有 hook 那边能既比对内容、又把干净版写回去。
     */
    const val ACTION_REPLACE_CLIPBOARD = "io.github.hypercopy.action.REPLACE_CLIPBOARD"
    const val ACTION_CONFIRM_JUMP = "io.github.hypercopy.action.CONFIRM_JUMP"

    /** 点小岛要求重新展开成大岛（带按钮）。 */
    const val ACTION_EXPAND_JUMP = "io.github.hypercopy.action.EXPAND_JUMP"
    /** App 把「当前启用的触发正则」同步给 system_server 里的 hook，hook 先用它粗筛，命中才唤醒 App。 */
    const val ACTION_SYNC_TRIGGERS = "io.github.hypercopy.action.SYNC_TRIGGERS"

    /** App 把「点链接拦截」的开关与应用名单同步给 hook；hook 侧没收到就一律不拦。 */
    const val ACTION_SYNC_LINK_INTERCEPT = "io.github.hypercopy.action.SYNC_LINK_INTERCEPT"

    /**
     * 点链接判定探针：hook 每次判定完（包括「没接管」）把这个结果推给 App。
     *
     * 为什么要它：判定发生在 system_server 里，App 只能看见「接管成功」的那一刻。
     * 用户说「微信里点了链接还是没接管」，光看落点记录分不清是没拿到 URL、URL 没命中规则，
     * 还是命中的只有浏览器兜底——三种都表现为「什么都没发生」。
     */
    const val ACTION_LINK_PROBE = "io.github.hypercopy.action.LINK_PROBE"

    /**
     * 改道兜底：hook 自己起透明页失败（如从 system_server 起被拒）时，退回让 App 进程去起。
     *
     * 多一条通道不是为了好看：`startActivity` 的拒绝理由分成「身份相关」和「组件相关」两类，
     * 系统进程和本应用进程在这两类上的待遇不一样，两条都试才知道到底卡在哪一边。
     */
    const val ACTION_LINK_INTERCEPT_RETRY = "io.github.hypercopy.action.LINK_INTERCEPT_RETRY"
    const val PERMISSION_CLEAR_CLIPBOARD = "io.github.hypercopy.permission.CLEAR_CLIPBOARD"

    /**
     * 清空剪贴板时带上「这次触发跳转的那段文本」。
     *
     * hook 跑在 system_server 里，能直接读到剪贴板：读出来的内容已经不是这段文本
     * （多半是刚到的验证码，或者用户又复制了别的东西），就不清——跳转照跳，
     * 但别人的剪贴板不该被我们顺手清掉。
     */
    const val EXTRA_CLIPBOARD_EXPECTED_TEXT = "io.github.hypercopy.extra.CLIPBOARD_EXPECTED_TEXT"

    /** 洗掉跟踪参数之后要写回剪贴板的那一份；与 EXPECTED_TEXT 一起发，hook 比对后才写入。 */
    const val EXTRA_CLIPBOARD_REPLACE_TEXT = "io.github.hypercopy.extra.CLIPBOARD_REPLACE_TEXT"
    const val PERMISSION_SYNC_TRIGGERS = "io.github.hypercopy.permission.SYNC_TRIGGERS"
    const val EXTRA_CLIPBOARD_TEXT = "io.github.hypercopy.extra.CLIPBOARD_TEXT"
    const val EXTRA_CLIPBOARD_SOURCE = "io.github.hypercopy.extra.CLIPBOARD_SOURCE"
    const val EXTRA_PENDING_JUMP_ID = "io.github.hypercopy.extra.PENDING_JUMP_ID"
    const val EXTRA_PENDING_JUMP_USER_ID = "io.github.hypercopy.extra.PENDING_JUMP_USER_ID"

    /** 候选序号：0 是命中的那条规则，1 起是同链的退让候选。 */
    const val EXTRA_PENDING_JUMP_CHOICE = "io.github.hypercopy.extra.PENDING_JUMP_CHOICE"
    const val EXTRA_TRIGGER_PATTERNS = "io.github.hypercopy.extra.TRIGGER_PATTERNS"
    const val EXTRA_TRIGGER_MATCH_ALL = "io.github.hypercopy.extra.TRIGGER_MATCH_ALL"

    /**
     * 触发正则的一个子集：只含**指向具体 App** 的规则（目标不是通用浏览器）。
     *
     * 点链接拦截要靠它区分两种情况：链接是 App 明确扔给别人的（`ACTION_VIEW`，随便什么规则命中都能接管），
     * 还是 App 自己要塞进自家网页容器里看（组件指向它自己）。后者只有命中「去某个具体 App」的规则才接管——
     * 否则规则包里那条 `https?://` 的浏览器兜底会把微信里每一个网页都弹到浏览器去。
     */
    const val EXTRA_APP_TRIGGER_PATTERNS = "io.github.hypercopy.extra.APP_TRIGGER_PATTERNS"
    const val EXTRA_LINK_INTERCEPT_ENABLED = "io.github.hypercopy.extra.LINK_INTERCEPT_ENABLED"
    const val EXTRA_LINK_INTERCEPT_PACKAGES = "io.github.hypercopy.extra.LINK_INTERCEPT_PACKAGES"
    const val EXTRA_LINK_INTERCEPT_EXCLUSIONS = "io.github.hypercopy.extra.LINK_INTERCEPT_EXCLUSIONS"

    /** 点链接拦截转到自己那一屏时带的链接与来源包名。 */
    const val EXTRA_LINK_INTERCEPT_URL = "io.github.hypercopy.extra.LINK_INTERCEPT_URL"
    const val EXTRA_LINK_INTERCEPT_CALLER = "io.github.hypercopy.extra.LINK_INTERCEPT_CALLER"

    /** 探针字段：判定结论、来源包、目标组件、站点、extras 键名。 */
    const val EXTRA_LINK_PROBE_VERDICT = "io.github.hypercopy.extra.LINK_PROBE_VERDICT"
    const val EXTRA_LINK_PROBE_CALLER = "io.github.hypercopy.extra.LINK_PROBE_CALLER"
    const val EXTRA_LINK_PROBE_TARGET = "io.github.hypercopy.extra.LINK_PROBE_TARGET"
    const val EXTRA_LINK_PROBE_HOST = "io.github.hypercopy.extra.LINK_PROBE_HOST"
    const val EXTRA_LINK_PROBE_KEYS = "io.github.hypercopy.extra.LINK_PROBE_KEYS"
    const val EXTRA_LINK_PROBE_URL = "io.github.hypercopy.extra.LINK_PROBE_URL"

    const val LOG_LEVEL_OFF = 0
    const val LOG_LEVEL_BASIC = 1
    const val LOG_LEVEL_DEBUG = 2


    const val COLOR_MODE_SYSTEM = "system"
    const val COLOR_MODE_LIGHT = "light"
    const val COLOR_MODE_DARK = "dark"

    const val JUMP_NOTIFICATION_MODE_NONE = "none"
    const val JUMP_NOTIFICATION_MODE_NORMAL = "normal"
    const val JUMP_NOTIFICATION_MODE_LIVE = "live"
    const val JUMP_NOTIFICATION_MODE_MIUI_ISLAND = "miui_island"
    const val APP_LIST_WORK_MODE_WHITELIST = "whitelist"
    const val APP_LIST_WORK_MODE_BLACKLIST = "blacklist"

    const val DEFAULT_LOG_LEVEL = LOG_LEVEL_BASIC
    const val DEFAULT_AUTO_CHECK_UPDATE = true
    const val DEFAULT_HIDE_FROM_RECENTS = false
    const val DEFAULT_HIDE_DESKTOP_ICON = false
    const val DEFAULT_COLOR_MODE = COLOR_MODE_SYSTEM
    const val DEFAULT_JUMP_NOTIFICATION_MODE = JUMP_NOTIFICATION_MODE_NONE
    const val DEFAULT_MIUI_ISLAND_BYPASS_RESTRICTION = false
    const val DEFAULT_APP_LIST_WORK_MODE = APP_LIST_WORK_MODE_BLACKLIST
    const val DEFAULT_IGNORE_JUMP_APP = true
    const val DEFAULT_DETECT_CLONED_APP = true
    const val CLONED_APP_USER_AUTO = -1
    const val DEFAULT_CLONED_APP_USER_ID = CLONED_APP_USER_AUTO
    const val DEFAULT_SYSTEM_LINK_HANDLING = true
    const val DEFAULT_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP = true
    const val DEFAULT_SYSTEM_LINK_USER_ID = 0

    /** 打开前摘掉 utm_source / spm 这类跟踪参数，默认关：只在用户明确要的时候改变链接。 */
    const val DEFAULT_STRIP_TRACKING_PARAMS = false

    /** 同一优先级的候选按「实际命中次数」排，默认开。 */
    const val DEFAULT_USAGE_ORDERING = true

    /**
     * 应用内点链接拦截，默认关。
     *
     * 这条会在 system_server 里改写别的 App 的 startActivity，风险面比剪贴板大得多：
     * 开之前用户必须自己挑应用（[KEY_LINK_INTERCEPT_PACKAGES] 为空时一律不拦），
     * 而且只拦「命中现有规则触发条件」的 http(s) 链接，没命中就原样放行。
     */
    const val DEFAULT_LINK_INTERCEPT_ENABLED = false

    const val KEY_CLOUD_SOURCE = "cloud_source"
    const val CLOUD_SOURCE_GITHUB = "github"
    const val CLOUD_SOURCE_ACCELERATED = "accelerated"
    const val DEFAULT_CLOUD_SOURCE = CLOUD_SOURCE_ACCELERATED

    const val CLIPBOARD_TEXT_MAX_LENGTH = 16_384

    /**
     * 一条链接最多摊开几个跳转目标（命中的那条 + 候选）。
     *
     * 这个数原来在两处各写一份：候选解析的 `limit` 和岛/通知侧截断按钮用的 `MAX_CHOICES`。
     * 两边必须一致——解析多给一条，界面就白跑一次正则；解析少给一条，候选页就少一个选项。
     * 与其靠注释提醒「改一处记得改另一处」，不如只留一个数。
     */
    const val MAX_JUMP_CHOICES = 3

    // ---- 短信验证码 ----

    const val KEY_SMS_CODE_ENABLED = "sms_code_enabled"
    const val KEY_SMS_CODE_AUTO_FILL = "sms_code_auto_fill"
    const val KEY_SMS_CODE_CLIPBOARD = "sms_code_clipboard"

    /** 没开「写入剪贴板」时，用超级岛（焦点通知）提醒，右侧按钮直接复制。 */
    const val KEY_SMS_CODE_ISLAND = "sms_code_island"

    /** 用户自己追加的关键词，逗号 / 换行分隔，和内置 41 个一起用。 */
    const val KEY_SMS_CODE_KEYWORDS = "sms_code_keywords"

    /**
     * 云端短信关键词包塞进来的词，单独一份。
     *
     * 以前和用户词混在 [KEY_SMS_CODE_KEYWORDS] 里，撤包按值删，会连用户手敲的同名词一起删掉。
     * 拆开以后撤包只动这一份。
     */
    const val KEY_SMS_CODE_CLOUD_KEYWORDS = "sms_code_cloud_keywords"

    /** 上面那份拆过没有：老版本装的包，词还混在用户清单里，首次读写时按包账本搬过去。 */
    const val KEY_SMS_CODE_CLOUD_SPLIT = "sms_code_cloud_split"

    /** 用户自定义的验证码正则；留空用内置那条。 */
    const val KEY_SMS_CODE_PATTERN = "sms_code_pattern"

    /** 被用户关掉的验证码规则 id（内置规则只读，只能开关）。 */
    const val KEY_SMS_CODE_RULES_DISABLED = "sms_code_rules_disabled"

    /** 用户自定义验证码规则的 JSON 数组。 */
    const val KEY_SMS_CODE_RULES_CUSTOM = "sms_code_rules_custom"

    /** 收到短信后延迟多少毫秒再注入，给刚打开、输入框还没出来的页面留时间。 */
    const val KEY_SMS_CODE_FILL_DELAY = "sms_code_fill_delay"

    /**
     * 逐字符之间的间隔毫秒数。
     *
     * 有些验证码框每收一位就校验一次，一口气把 6 位全灌进去会被吞掉大半；
     * 0 表示不留间隔（和以前一样）。
     */
    const val KEY_SMS_CODE_CHAR_DELAY = "sms_code_char_delay"

    /** 填完之后替用户按一次回车提交。默认关：在错误的框里回车，代价比不提交大得多。 */
    const val KEY_SMS_CODE_AUTO_SUBMIT = "sms_code_auto_submit"

    /** 不自动填入的应用包名，逗号分隔——这些应用前台时只复制不键入。 */
    const val KEY_SMS_CODE_BLOCKED_APPS = "sms_code_blocked_apps"

    /** 通知在通知栏留多少分钟；0 表示一直留着，直到点掉或被新的一条替换。 */
    const val KEY_SMS_CODE_NOTIFY_MINUTES = "sms_code_notify_minutes"

    /** 提取成功后把这条短信从短信库里删掉。 */
    const val KEY_SMS_DELETE_AFTER_CODE = "sms_delete_after_code"

    /** 提取成功后拦掉短信应用自己弹的那条通知（跟我们的通知重复）。 */
    const val KEY_SMS_SUPPRESS_NOTIFICATION = "sms_suppress_notification"

    /** 把收到的应用通知记进活动记录。 */
    const val KEY_NOTICE_RECORD = "notice_record"

    /** 默认关：装完不主动去碰短信，等用户自己打开。 */
    const val DEFAULT_SMS_CODE_ENABLED = false

    /**
     * 默认关：删短信是不可逆动作。
     *
     * 用户要的是「验证码拿走、短信别留着」，但删错了就找不回来，所以必须由用户自己打开，
     * 而且只在真的提取成功那一条上生效。
     */
    const val DEFAULT_SMS_DELETE_AFTER_CODE = false

    /** 默认关：拦短信应用的通知会让人以为短信没来，先让用户自己选。 */
    const val DEFAULT_SMS_SUPPRESS_NOTIFICATION = false

    /**
     * 默认关：记录所有通知比记录短信敏感得多。
     *
     * 通知里会出现聊天内容、银行短信摘要、验证码本身，用户没主动打开就不该留。
     */
    const val DEFAULT_NOTICE_RECORD = false

    /** 默认开：收到验证码就复制并键入，短信应用在前台时只复制不键入。 */
    const val DEFAULT_SMS_CODE_AUTO_FILL = true

    /** 默认开：提取到就放进剪贴板，用户可以随手粘。 */
    const val DEFAULT_SMS_CODE_CLIPBOARD = true

    /** 默认开：没写剪贴板的时候靠超级岛提醒，关掉就退回普通通知。 */
    const val DEFAULT_SMS_CODE_ISLAND = true

    /** 默认 5 分钟，跟之前的固定值一致。 */
    const val DEFAULT_SMS_CODE_NOTIFY_MINUTES = 5

    /** 默认不留字符间隔：绝大多数验证码框一次键入就够了，加间隔只是让填入变慢。 */
    const val DEFAULT_SMS_CODE_CHAR_DELAY = 0

    /** 默认不自动提交：填错地方还能改，替用户按了回车就收不回来了。 */
    const val DEFAULT_SMS_CODE_AUTO_SUBMIT = false

    /**
     * 只键入、绝不粘贴：粘贴会让目标应用去读剪贴板，HyperOS 会拉起剪贴板访问提示浮层
     * 并给背景铺一层模糊，填入成功后整屏会糊掉一片。键入不碰剪贴板就没有这个问题。
     */

    /** system_server 侧收到短信后转发给 App 的自定义广播。 */
    const val ACTION_SMS_CODE_DETECTED = "io.github.hypercopy.action.SMS_CODE_DETECTED"

    /** 让 system_server 写一次剪贴板。 */
    const val ACTION_WRITE_CLIPBOARD = "io.github.hypercopy.action.WRITE_CLIPBOARD"

    /** 让 system_server 往当前焦点注入一段按键。 */
    const val ACTION_INJECT_TEXT = "io.github.hypercopy.action.INJECT_TEXT"

    /**
     * 让 system_server 删掉一条已经入过库的短信（按号码 + 时间戳定位）。
     *
     * 普通应用没有写短信库的权限，验证码提取成功后想「把这条短信抹掉」只能借 system_server 的身份。
     */
    const val ACTION_DELETE_SMS = "io.github.hypercopy.action.DELETE_SMS"

    /** 通知上的「填入」按钮，也用于点通知本体时的「只复制」。 */
    const val ACTION_SMS_CODE_FILL = "io.github.hypercopy.action.SMS_CODE_FILL"

    /** 置 true 表示只复制、不键入——点通知本体走这条，不往输入框里打字。 */
    const val EXTRA_SMS_CODE_COPY_ONLY = "io.github.hypercopy.extra.SMS_CODE_COPY_ONLY"

    const val PERMISSION_WRITE_CLIPBOARD = "io.github.hypercopy.permission.WRITE_CLIPBOARD"
    const val PERMISSION_DELETE_SMS = "io.github.hypercopy.permission.DELETE_SMS"
    const val PERMISSION_INJECT_TEXT = "io.github.hypercopy.permission.INJECT_TEXT"

    const val EXTRA_SMS_BODY = "io.github.hypercopy.extra.SMS_BODY"
    const val EXTRA_SMS_SENDER = "io.github.hypercopy.extra.SMS_SENDER"
    const val EXTRA_SMS_CODE = "io.github.hypercopy.extra.SMS_CODE"

    /** 要删除的那条短信的发送号码与入库时间（毫秒）。 */
    const val EXTRA_SMS_ADDRESS = "io.github.hypercopy.extra.SMS_ADDRESS"
    const val EXTRA_SMS_DATE = "io.github.hypercopy.extra.SMS_DATE"

    /**
     * 这条短信来自哪个卡槽（0 起算，-1 表示不知道）。
     *
     * 双卡机器上「哪张卡收的码」是有用信息：区分工作号和私人号、排查为什么某张卡收不到，
     * 都要靠它。取不到时留 -1，记录里就不显示卡号，不猜。
     */
    const val EXTRA_SMS_SLOT = "io.github.hypercopy.extra.SMS_SLOT"
    const val EXTRA_CLIP_TEXT = "io.github.hypercopy.extra.CLIP_TEXT"

    /** 注入前等多少毫秒，system_server 侧在注入线程上 sleep，不占主线程。 */
    const val EXTRA_INJECT_DELAY = "io.github.hypercopy.extra.INJECT_DELAY"

    /** 不自动填入的应用包名，逗号分隔；前台命中这些就跳过注入。 */
    const val EXTRA_INJECT_BLOCKED = "io.github.hypercopy.extra.INJECT_BLOCKED"

    /**
     * 手动触发（通知上的「填入」按钮）：跳过「停在短信应用」和「应用在排除名单」这两个
     * 自动填入才该有的判断——用户已经主动点了，就不该再被自动策略拦住。
     */
    const val EXTRA_INJECT_MANUAL = "io.github.hypercopy.extra.INJECT_MANUAL"

    /** 逐字符间隔毫秒数；0 或不传表示连着打完。 */
    const val EXTRA_INJECT_CHAR_DELAY = "io.github.hypercopy.extra.INJECT_CHAR_DELAY"

    /** 打完是否再按一次回车提交。默认不提交。 */
    const val EXTRA_INJECT_SUBMIT = "io.github.hypercopy.extra.INJECT_SUBMIT"

    // ---- 注入结果 ----
    // 回传在有序广播的 resultData 上，供 App 侧记一条「这次为什么没填进去」。
    // 值只是内部标记，展示文案在 strings 里映射，换语言不影响判定。

    /** 打进去了，没提交。 */
    const val INJECT_REASON_OK = "ok"

    /** 打进去了，并且按了回车。 */
    const val INJECT_REASON_SUBMITTED = "submitted"

    /** 当前焦点没有可编辑的输入框。 */
    const val INJECT_REASON_NO_FOCUS = "no_focus"

    /** 用户正停在短信界面，注入只会打进搜索框。 */
    const val INJECT_REASON_SMS_FOREGROUND = "sms_foreground"

    /** 前台应用在用户的排除名单里。 */
    const val INJECT_REASON_BLOCKED_APP = "blocked_app"

    /** 要注入的文本是空的。 */
    const val INJECT_REASON_EMPTY = "empty"

    /** 注入过程本身失败（按键被拒、输入服务不可用、造不出按键事件）。 */
    const val INJECT_REASON_FAILED = "failed"

    /** 写剪贴板时带的标签，hook 侧据此跳过「验证码回流进规则引擎」。 */
    const val CLIP_LABEL_SMS_CODE = "hypercopy:sms-code"

    // ---- 邮箱验证码 ----

    /** 邮箱验证码总开关。和短信是两个独立开关，关掉短信不影响邮箱。 */
    const val KEY_MAIL_CODE_ENABLED = "mail_code_enabled"

    /** QQ 邮箱完整地址，IMAP 的用户名；只支持 QQ 邮箱，其余邮箱客户端走通知监听。 */
    const val KEY_MAIL_QQ_ADDRESS = "mail_qq_address"

    /**
     * QQ 邮箱 16 位 IMAP 授权码。
     *
     * 这是敏感项：导出备份默认跳过它（见 [io.github.hypercopy.data.settings.SettingsRepository.exportSettings]），
     * 用户显式勾选「包含授权码」时才会带出去。日志里一律不打印。
     */
    const val KEY_MAIL_QQ_AUTH_CODE = "mail_qq_auth_code"

    /** 最近一次真正发起的检查时间，用来防抖和给详情页显示进度。 */
    const val KEY_MAIL_LAST_POLL_AT = "mail_last_poll_at"

    /**
     * IMAP 收信游标：只取这个 UID 之后的邮件，避免同一封邮件被反复处理。
     *
     * UID 只在同一个 UIDVALIDITY 周期内才有意义：服务器重建过邮箱（换号、清空后重建）时
     * UIDVALIDITY 会变、UID 从 1 重新数，旧游标就成了一个永远追不上的数，见
     * [io.github.hypercopy.mail.shouldResetCursor]。
     */
    const val KEY_MAIL_LAST_UID = "mail_last_uid"

    /** 游标所属的 UIDVALIDITY，用来发现「UID 已经从 1 重新数过」。 */
    const val KEY_MAIL_UID_VALIDITY = "mail_uid_validity"

    /** 最近一次的检查结论，详情页直接显示。 */
    const val KEY_MAIL_STATUS = "mail_status"

    const val KEY_MAIL_STATUS_AT = "mail_status_at"

    /** 结论：正常 / 认证失败 / 网络失败 / 未配置。 */
    const val MAIL_STATUS_OK = "ok"
    const val MAIL_STATUS_AUTH = "auth"
    const val MAIL_STATUS_NETWORK = "network"
    const val MAIL_STATUS_NONE = "none"

    /** 默认开：邮箱验证码是纯被动监听，不打开就等于这一整块功能不存在。 */
    const val DEFAULT_MAIL_CODE_ENABLED = true

    /** 连续多少轮没收到新邮件；间隔按这个数自适应退避，见 [io.github.hypercopy.mail.MailPollPolicy]。 */
    const val KEY_MAIL_EMPTY_STREAK = "mail_empty_streak"
    const val KEY_MAIL_URGENT_PENDING = "mail_urgent_pending"

    /** 首次拉取的窗口：最近 7 天、最多 10 封，避免把整个收件箱拉下来。 */
    const val MAIL_RECENT_DAYS = 7
    const val MAIL_RECENT_MAX = 10

    /** 只给「够新」的邮件提码：收件箱里几天前的验证码写进剪贴板只会让人填错。 */
    const val MAIL_FRESH_MINUTES = 30L

    const val MAIL_QQ_IMAP_HOST = "imap.qq.com"
    const val MAIL_QQ_IMAP_PORT = 993

    /** 单封邮件超过这个大小就不再读正文：验证码邮件都是几 KB，超大的基本是带附件的营销邮件。 */
    const val MAIL_MAX_BODY_BYTES = 512 * 1024

    const val ACTION_MAIL_POLL = "io.github.hypercopy.action.MAIL_POLL"

    /**
     * 用户自己追加的邮件客户端包名（逗号或换行分隔）。
     *
     * 国产 ROM 自带的邮件 App 包名太杂，白名单穷举不完；留个口子让用户填一个就能用，
     * 不必等发版。
     */
    const val KEY_MAIL_EXTRA_PACKAGES = "mail_extra_packages"

    /** 图片验证码识别开关，默认开：开了才可能取到「码在图里」的邮件。 */
    const val KEY_MAIL_OCR_ENABLED = "mail_ocr_enabled"

    const val DEFAULT_MAIL_OCR_ENABLED = true

    /** 单张图片超过这个大小就不识别：验证码图都是几百 KB 以内，大图基本是海报。 */
    const val MAIL_OCR_MAX_IMAGE_BYTES = 2 * 1024 * 1024

    /** 小于这个体积的图片多半是图标或追踪像素，识别也没意义。 */
    const val MAIL_OCR_MIN_IMAGE_BYTES = 4 * 1024

    /** 一封邮件最多识别几张图，防止营销邮件里一堆图片把一轮轮询拖长。 */
    const val MAIL_OCR_MAX_IMAGES = 3

    /** 单次识别的超时，超了就放弃这封，下一轮再说。 */
    const val MAIL_OCR_TIMEOUT_MS = 8000L

    /** 放大重试的时限：只多给一半时间，认不出就认不出，不能把一轮轮询拖长。 */
    const val MAIL_OCR_RETRY_TIMEOUT_MS = 4000L

    /**
     * 本模块自己往剪贴板里写的文本标签前缀。
     *
     * hook 只认这个前缀：自家写入（复制历史里的链接、诊断报告、规则里的占位符、验证码）
     * 一律不再回流成一次「用户复制」，否则在历史页复制一条链接会立刻再命中同一条规则、
     * 又弹一次岛，规则命中次数也被自己刷高。
     */
    const val CLIP_LABEL_SELF_PREFIX = "hypercopy:"

    /**
     * 剪贴板里「这是敏感内容」的标记键（`ClipDescription.getExtras()` 里读）。
     *
     * 密码管理器、少数安全键盘复制密码时都会带上它。我们不认识这类文本，也不该把它记进活动记录，
     * 所以在 hook 侧直接丢掉，比事后靠规则判断更干净。
     */
    const val EXTRA_CLIP_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

    /** 普通文本复制的标签；同一份文本不再到处写 `"HyperCopy"` / 空串。 */
    const val CLIP_LABEL_TEXT = "hypercopy:self"

    /** 洗过跟踪参数的链接；带自家前缀，写回剪贴板时不会再被当成一次用户复制。 */
    const val CLIP_LABEL_CLEAN = "hypercopy:clean"

    /** 清空剪贴板用的空标签；和上面的普通复制区分开，避免被当成一次用户复制。 */
    const val CLIP_LABEL_CLEAR = ""
}
