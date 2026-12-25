package io.github.hypercopy.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.edit
import io.github.hypercopy.App
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.SmsPackStore
import io.github.hypercopy.HyperLog
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * 日志级别往 hook 侧推的串行锁。
 *
 * 推送挪到 IO 上以后先后两次拨开关会并发写同一份 remote prefs，后发的那次可能先落，
 * hook 那边就停在旧级别上。锁保证写入顺序跟用户操作的顺序一致。
 */
private val logLevelSync = Mutex()

class SettingsRepository(private val context: Context) {
    /**
     * 复制这一条路径要用的设置，一次读齐。
     *
     * 原来 handler 里连着调 5 个 readXxx()，每次都要 getSharedPreferences 再按 key 取一遍；
     * 应用名单是个字符串集合，SharedPreferences 每次读都会复制一份，模式关闭时根本不该读。
     */
    data class ClipboardSettings(
        val appListWorkMode: String,
        val appListPackages: Set<String>,
        val ignoreJumpApp: Boolean,
        val systemLinkHandling: Boolean,
        val systemLinkClearClipboardAfterJump: Boolean,
        val stripTrackingParams: Boolean,
        val usageOrdering: Boolean,
    )

    fun readClipboardSettings(): ClipboardSettings {
        val prefs = preferences()
        val workMode = prefs.getString(Config.KEY_APP_LIST_WORK_MODE, Config.DEFAULT_APP_LIST_WORK_MODE)
            ?: Config.DEFAULT_APP_LIST_WORK_MODE
        val packages = if (workMode == Config.APP_LIST_WORK_MODE_BLACKLIST || workMode == Config.APP_LIST_WORK_MODE_WHITELIST) {
            prefs.getStringSet(Config.KEY_APP_LIST_PACKAGES, emptySet()).orEmpty()
        } else {
            emptySet()
        }
        return ClipboardSettings(
            appListWorkMode = workMode,
            appListPackages = packages,
            ignoreJumpApp = prefs.getBoolean(Config.KEY_IGNORE_JUMP_APP, Config.DEFAULT_IGNORE_JUMP_APP),
            systemLinkHandling = prefs.getBoolean(Config.KEY_SYSTEM_LINK_HANDLING, Config.DEFAULT_SYSTEM_LINK_HANDLING),
            systemLinkClearClipboardAfterJump = prefs.getBoolean(
                Config.KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
                Config.DEFAULT_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
            ),
            stripTrackingParams = prefs.getBoolean(
                Config.KEY_STRIP_TRACKING_PARAMS,
                Config.DEFAULT_STRIP_TRACKING_PARAMS,
            ),
            usageOrdering = prefs.getBoolean(Config.KEY_USAGE_ORDERING, Config.DEFAULT_USAGE_ORDERING),
        )
    }

    fun readLogLevel(): Int {
        return preferences().getInt(Config.KEY_LOG_LEVEL, Config.DEFAULT_LOG_LEVEL)
    }

    fun persistLogLevel(value: Int) {
        preferences().edit { putInt(Config.KEY_LOG_LEVEL, value) }
        // 日志级别是内存缓存的，改完要让 HyperLog 重新读一次
        io.github.hypercopy.HyperLog.invalidateLevel()
        // 往 hook 侧推要跨进程写 remote prefs：`getRemotePreferences` + `commit` 两次 binder，
        // 而这一段就压在设置里拨日志级别的那一下上（主线程）。晚几十毫秒让 hook 拿到完全没影响
        // ——它只要在下一次打日志前写到就够了；拖在主线程上却是拨一下卡一下。
        AppIoScope.launch {
            logLevelSync.withLock {
                runCatching { syncLogLevelToLsposed(App.xposedService, value) }
            }
        }
    }

    fun syncLogLevelToLsposed(service: XposedService?, value: Int = readLogLevel()) {
        if (service == null) return
        runCatching {
            service.getRemotePreferences(Config.PREFS_NAME)
                .edit()
                .putInt(Config.KEY_LOG_LEVEL, value)
                .commit()
        }
    }

    fun readAutoCheckUpdate(): Boolean {
        return preferences().getBoolean(Config.KEY_AUTO_CHECK_UPDATE, Config.DEFAULT_AUTO_CHECK_UPDATE)
    }

    fun persistAutoCheckUpdate(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_AUTO_CHECK_UPDATE, value) }
    }

    /**
     * 用户点过「跳过此版本」的版本号，空串表示没跳过。
     *
     * 只按版本号相等判：GitHub 那边真出了新版本，字符串就变了，提示自然重新出现，
     * 所以这里不需要存「跳过时间」之类会过期的字段。
     */
    fun readSkippedUpdateVersion(): String {
        return preferences().getString(Config.KEY_SKIPPED_UPDATE_VERSION, "") ?: ""
    }

    fun persistSkippedUpdateVersion(version: String) {
        preferences().edit { putString(Config.KEY_SKIPPED_UPDATE_VERSION, version) }
    }

    fun readHideFromRecents(): Boolean {
        return preferences().getBoolean(Config.KEY_HIDE_FROM_RECENTS, Config.DEFAULT_HIDE_FROM_RECENTS)
    }

    fun persistHideFromRecents(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_HIDE_FROM_RECENTS, value) }
    }

    fun readColorMode(): String {
        return preferences().getString(Config.KEY_COLOR_MODE, Config.DEFAULT_COLOR_MODE) ?: Config.DEFAULT_COLOR_MODE
    }

    fun persistColorMode(value: String) {
        preferences().edit { putString(Config.KEY_COLOR_MODE, value) }
    }

    fun readJumpNotificationMode(): String {
        return preferences().getString(
            Config.KEY_JUMP_NOTIFICATION_MODE,
            Config.DEFAULT_JUMP_NOTIFICATION_MODE,
        ) ?: Config.DEFAULT_JUMP_NOTIFICATION_MODE
    }

    /**
     * 跳转提醒方式的类型化读法：协调器里只对枚举做判断，不再逐处比字符串。
     *
     * 这里顺手做机型降级：不支持焦点通知的机器上，「超级岛」按实时通知走——
     * 否则参数会被系统整段忽略，界面说岛、实际是普通通知。
     */
    fun readJumpNotificationModeSetting(): JumpNotificationMode =
        effectiveJumpNotificationMode(
            JumpNotificationMode.from(readJumpNotificationMode()),
            MiuiDevice.supportsFocusNotification(),
        )

    /**
     * 跳转方式的写入同步落盘。
     *
     * 这个键写下去就会被「下一次复制」立刻读到（`PendingJumpCoordinator.submit` 每条都读），
     * 而用户切模式之后的第一件事往往就是复制一条试试。`apply()` 只保证本进程内存里立刻可见、
     * 落盘是异步的，进程在这中间被回收就会退回旧值，表现成「刚切成超级岛又弹了别的样」。
     * 这一下同步写盘只在用户拨开关时发生，代价可以接受。
     */
    fun persistJumpNotificationMode(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_JUMP_NOTIFICATION_MODE, value) }
    }

    fun readMiuiIslandBypassRestriction(): Boolean {
        return preferences().getBoolean(
            Config.KEY_MIUI_ISLAND_BYPASS_RESTRICTION,
            Config.DEFAULT_MIUI_ISLAND_BYPASS_RESTRICTION,
        )
    }

    fun persistMiuiIslandBypassRestriction(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_MIUI_ISLAND_BYPASS_RESTRICTION, value) }
    }

    fun readStripTrackingParams(): Boolean {
        return preferences().getBoolean(
            Config.KEY_STRIP_TRACKING_PARAMS,
            Config.DEFAULT_STRIP_TRACKING_PARAMS,
        )
    }

    fun persistStripTrackingParams(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_STRIP_TRACKING_PARAMS, value) }
    }

    fun readUsageOrdering(): Boolean {
        return preferences().getBoolean(Config.KEY_USAGE_ORDERING, Config.DEFAULT_USAGE_ORDERING)
    }

    fun persistUsageOrdering(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_USAGE_ORDERING, value) }
    }

    fun readSmsCodeEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_ENABLED, Config.DEFAULT_SMS_CODE_ENABLED)
    }

    fun persistSmsCodeEnabled(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_CODE_ENABLED, value) }
    }

    fun readSmsCodeAutoFill(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_AUTO_FILL, Config.DEFAULT_SMS_CODE_AUTO_FILL)
    }

    fun persistSmsCodeAutoFill(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_CODE_AUTO_FILL, value) }
    }

    fun readSmsCodeClipboard(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_CLIPBOARD, Config.DEFAULT_SMS_CODE_CLIPBOARD)
    }

    fun persistSmsCodeClipboard(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_CODE_CLIPBOARD, value) }
    }

    /** 没开写剪贴板时，把验证码通知做成超级岛样式，右侧按钮直接复制。 */
    fun readSmsCodeIsland(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_ISLAND, Config.DEFAULT_SMS_CODE_ISLAND)
    }

    fun persistSmsCodeIsland(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_CODE_ISLAND, value) }
    }

    /**
     * 取词用的关键词原文（逗号分隔）= 用户自己填的 + 云端短信包追加的。
     *
     * 两份分开存的原因见 [SmsKeywordLists]：混在一起时撤包会把用户手敲的同名词一起删掉。
     */
    fun readSmsCodeKeywords(): String {
        ensureCloudKeywordsSplit()
        return SmsKeywordLists.combine(readUserKeywords(), readCloudKeywords()).joinToString(",")
    }

    /**
     * 编辑框保存。传进来的是合并后的整份清单，这里把云端那份扣掉，只把用户真正新增的词
     * 写进用户清单——否则云端词会被复制成用户词，之后撤包就撤不掉了。
     */
    fun persistSmsCodeKeywords(value: String) {
        ensureCloudKeywordsSplit()
        val edited = SmsCodeExtractor.parseKeywords(value)
        val user = SmsKeywordLists.userPartOf(edited, readCloudKeywords())
        preferences().edit { putString(Config.KEY_SMS_CODE_KEYWORDS, user.joinToString(",")) }
    }

    /**
     * 云端「短信」关键词包合并：只把本地两份里都没有的词追加到云端那份，返回实际新增条数。
     * 用户自己删掉的词下次再下同一个包会回来，但不会重复堆积。
     */
    fun mergeSmsKeywords(extra: List<String>): Int {
        ensureCloudKeywordsSplit()
        val user = readUserKeywords()
        val cloud = readCloudKeywords()
        val all = SmsKeywordLists.combine(user, cloud)
        val nextCloud = SmsKeywordLists.combine(cloud, extra.map { it.trim() }.filter { it.isNotEmpty() })
        val added = SmsKeywordLists.combine(all, nextCloud).size - all.size
        if (nextCloud != cloud) {
            preferences().edit { putString(Config.KEY_SMS_CODE_CLOUD_KEYWORDS, nextCloud.joinToString(",")) }
        }
        return added
    }

    /**
     * 撤掉一个云端关键词包：只从云端那份里删，用户自己填的同一个词留在原处。
     * 返回实际删掉的条数。
     */
    fun removeSmsKeywords(targets: List<String>): Int {
        if (targets.isEmpty()) return 0
        ensureCloudKeywordsSplit()
        val cloud = readCloudKeywords()
        val remain = SmsKeywordLists.without(cloud, targets.map { it.trim() }.filter { it.isNotEmpty() })
        val removed = cloud.size - remain.size
        if (removed > 0) {
            preferences().edit { putString(Config.KEY_SMS_CODE_CLOUD_KEYWORDS, remain.joinToString(",")) }
        }
        return removed
    }

    private fun readUserKeywords(): List<String> {
        return SmsCodeExtractor.parseKeywords(
            preferences().getString(Config.KEY_SMS_CODE_KEYWORDS, "").orEmpty(),
        )
    }

    private fun readCloudKeywords(): List<String> {
        return SmsCodeExtractor.parseKeywords(
            preferences().getString(Config.KEY_SMS_CODE_CLOUD_KEYWORDS, "").orEmpty(),
        )
    }

    /**
     * 老版本把云端词塞进了用户清单。首次读写时按包账本（[SmsPackStore]）把那些词搬过去：
     * 账本里记着每个包加过哪些词，正好能认出哪些该归云端那份。只在没搬过的时候走一次。
     */
    private fun ensureCloudKeywordsSplit() {
        val prefs = preferences()
        if (prefs.getBoolean(Config.KEY_SMS_CODE_CLOUD_SPLIT, false)) return
        val packedWords = runCatching {
            SmsPackStore(context).read().values.flatMap { pack -> pack.keywords.map { it.trim() } }.toSet()
        }.getOrDefault(emptySet())
        val user = readUserKeywords()
        val moved = if (packedWords.isEmpty()) emptyList() else user.filter { it in packedWords }
        val remainUser = if (moved.isEmpty()) user else SmsKeywordLists.without(user, moved)
        prefs.edit {
            putBoolean(Config.KEY_SMS_CODE_CLOUD_SPLIT, true)
            if (moved.isNotEmpty()) {
                val cloud = SmsKeywordLists.combine(readCloudKeywords(), moved)
                putString(Config.KEY_SMS_CODE_CLOUD_KEYWORDS, cloud.joinToString(","))
                putString(Config.KEY_SMS_CODE_KEYWORDS, remainUser.joinToString(","))
            }
        }
    }

    /** 用户自定义的验证码正则原文，空串表示用内置。 */
    fun readSmsCodePattern(): String {
        return preferences().getString(Config.KEY_SMS_CODE_PATTERN, "").orEmpty()
    }

    fun persistSmsCodePattern(value: String) {
        preferences().edit { putString(Config.KEY_SMS_CODE_PATTERN, value) }
    }

    /** 被用户关掉的验证码规则 id。存集合而不是把规则本身抄进文件：内置规则升级后仍然能生效。 */
    fun readSmsCodeRuleDisabled(): Set<String> {
        return preferences().getStringSet(Config.KEY_SMS_CODE_RULES_DISABLED, emptySet()).orEmpty()
    }

    /**
     * 返回是否真的写进去了。
     *
     * 这里以前用 `apply`，落盘结果拿不到、调用方只能当成功：关掉一条规则、界面上开关
     * 已经拨过去，重启后却还是开的，中间没有任何提示。写这个键的只有验证码规则页，
     * 一次几百字节的 commit 不成问题。
     */
    fun persistSmsCodeRuleDisabled(value: Set<String>): Boolean =
        preferences().edit().putStringSet(Config.KEY_SMS_CODE_RULES_DISABLED, value).commit()

    /** 自定义验证码规则的 JSON 数组原文，空串表示一条都没有。 */
    fun readSmsCodeRuleCustom(): String {
        return preferences().getString(Config.KEY_SMS_CODE_RULES_CUSTOM, "").orEmpty()
    }

    fun persistSmsCodeRuleCustom(value: String): Boolean {
        if (!preferences().edit().putString(Config.KEY_SMS_CODE_RULES_CUSTOM, value).commit()) {
            return false
        }
        return true
    }

    /** 注入前的等待毫秒数，默认 0（收到就填）。 */
    fun readSmsCodeFillDelay(): Int {
        return preferences().getInt(Config.KEY_SMS_CODE_FILL_DELAY, 0)
    }

    fun persistSmsCodeFillDelay(value: Int) {
        preferences().edit { putInt(Config.KEY_SMS_CODE_FILL_DELAY, value) }
    }

    /** 逐字符之间的间隔毫秒数，默认 0（连着打完）。 */
    fun readSmsCodeCharDelay(): Int {
        return preferences().getInt(Config.KEY_SMS_CODE_CHAR_DELAY, Config.DEFAULT_SMS_CODE_CHAR_DELAY)
    }

    fun persistSmsCodeCharDelay(value: Int) {
        preferences().edit { putInt(Config.KEY_SMS_CODE_CHAR_DELAY, value) }
    }

    /** 填完是否替用户按回车提交，默认关。 */
    fun readSmsCodeAutoSubmit(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_AUTO_SUBMIT, Config.DEFAULT_SMS_CODE_AUTO_SUBMIT)
    }

    fun persistSmsCodeAutoSubmit(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_CODE_AUTO_SUBMIT, value) }
    }

    /** 不自动填入的应用；这些应用在前台时只复制、不键入。 */
    fun readSmsCodeBlockedApps(): Set<String> {
        val raw = preferences().getString(Config.KEY_SMS_CODE_BLOCKED_APPS, "").orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun persistSmsCodeBlockedApps(value: Set<String>) {
        preferences().edit {
            putString(Config.KEY_SMS_CODE_BLOCKED_APPS, value.joinToString(","))
        }
    }

    /** 通知在通知栏留多少分钟，0 = 一直留着。 */
    fun readSmsCodeNotifyMinutes(): Int {
        return preferences()
            .getInt(Config.KEY_SMS_CODE_NOTIFY_MINUTES, Config.DEFAULT_SMS_CODE_NOTIFY_MINUTES)
            .coerceIn(0, 60)
    }

    fun readSmsDeleteAfterCode(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_DELETE_AFTER_CODE, Config.DEFAULT_SMS_DELETE_AFTER_CODE)
    }

    fun persistSmsDeleteAfterCode(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_DELETE_AFTER_CODE, value) }
    }

    fun readNoticeRecord(): Boolean {
        return preferences().getBoolean(Config.KEY_NOTICE_RECORD, Config.DEFAULT_NOTICE_RECORD)
    }

    fun persistNoticeRecord(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_NOTICE_RECORD, value) }
    }

    fun readSmsSuppressNotification(): Boolean {
        return preferences().getBoolean(
            Config.KEY_SMS_SUPPRESS_NOTIFICATION,
            Config.DEFAULT_SMS_SUPPRESS_NOTIFICATION,
        )
    }

    fun persistSmsSuppressNotification(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SMS_SUPPRESS_NOTIFICATION, value) }
    }

    fun persistSmsCodeNotifyMinutes(value: Int) {
        preferences().edit {
            putInt(Config.KEY_SMS_CODE_NOTIFY_MINUTES, value.coerceIn(0, 60))
        }
    }

    // ---- 邮箱验证码 ----
    // 账号、授权码、轮询游标、IMAP 状态这些实现搬到了 MailAccountStore（那边一整套都在更新，
    // 混在 settings 里已经占了全文件五分之一）。这里保留同名转发，调用方一行都不用改。
    private val mailAccounts by lazy { MailAccountStore(context) }

    fun readMailCodeEnabled(): Boolean = mailAccounts.readMailCodeEnabled()
    fun persistMailCodeEnabled(value: Boolean) = mailAccounts.persistMailCodeEnabled(value)
    fun readMailQqAddress(): String = mailAccounts.readMailQqAddress()
    fun persistMailQqAddress(value: String) = mailAccounts.persistMailQqAddress(value)
    fun readMailQqAuthCode(): String = mailAccounts.readMailQqAuthCode()
    fun persistMailQqAuthCode(value: String) = mailAccounts.persistMailQqAuthCode(value)
    fun readMailLastPollAt(): Long = mailAccounts.readMailLastPollAt()
    fun persistMailLastPollAt(value: Long) = mailAccounts.persistMailLastPollAt(value)
    fun readMailLastUid(): Long = mailAccounts.readMailLastUid()
    fun persistMailLastUid(value: Long) = mailAccounts.persistMailLastUid(value)
    fun readMailUidValidity(): Long = mailAccounts.readMailUidValidity()
    fun persistMailUidValidity(value: Long) = mailAccounts.persistMailUidValidity(value)
    fun readMailStatus(): String = mailAccounts.readMailStatus()
    fun readMailStatusAt(): Long = mailAccounts.readMailStatusAt()
    fun readMailEmptyStreak(): Int = mailAccounts.readMailEmptyStreak()
    fun persistMailEmptyStreak(value: Int) = mailAccounts.persistMailEmptyStreak(value)
    fun readMailUrgentPending(): Boolean = mailAccounts.readMailUrgentPending()
    fun persistMailUrgentPending(value: Boolean) = mailAccounts.persistMailUrgentPending(value)
    fun hasMailImapAccount(): Boolean = mailAccounts.hasMailImapAccount()
    fun readMailExtraPackages(): String = mailAccounts.readMailExtraPackages()
    fun persistMailExtraPackages(value: String) = mailAccounts.persistMailExtraPackages(value)
    fun readMailOcrEnabled(): Boolean = mailAccounts.readMailOcrEnabled()
    fun persistMailOcrEnabled(value: Boolean) = mailAccounts.persistMailOcrEnabled(value)
    fun persistMailStatus(status: String, at: Long = System.currentTimeMillis()) =
        mailAccounts.persistMailStatus(status, at)

    fun readAppListWorkMode(): String {
        return preferences().getString(
            Config.KEY_APP_LIST_WORK_MODE,
            Config.DEFAULT_APP_LIST_WORK_MODE,
        ) ?: Config.DEFAULT_APP_LIST_WORK_MODE
    }

    fun persistAppListWorkMode(value: String) {
        preferences().edit { putString(Config.KEY_APP_LIST_WORK_MODE, value) }
    }

    fun readIgnoreJumpApp(): Boolean {
        return preferences().getBoolean(Config.KEY_IGNORE_JUMP_APP, Config.DEFAULT_IGNORE_JUMP_APP)
    }

    fun persistIgnoreJumpApp(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_IGNORE_JUMP_APP, value) }
    }

    fun readDetectClonedApp(): Boolean {
        return preferences().getBoolean(Config.KEY_DETECT_CLONED_APP, Config.DEFAULT_DETECT_CLONED_APP)
    }

    fun persistDetectClonedApp(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_DETECT_CLONED_APP, value) }
    }

    fun readClonedAppUserId(): Int {
        return preferences().getInt(Config.KEY_CLONED_APP_USER_ID, Config.DEFAULT_CLONED_APP_USER_ID)
    }

    fun persistClonedAppUserId(value: Int) {
        preferences().edit { putInt(Config.KEY_CLONED_APP_USER_ID, value) }
    }

    fun readSystemLinkHandling(): Boolean {
        return preferences().getBoolean(Config.KEY_SYSTEM_LINK_HANDLING, Config.DEFAULT_SYSTEM_LINK_HANDLING)
    }

    fun persistSystemLinkHandling(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SYSTEM_LINK_HANDLING, value) }
    }

    fun readSystemLinkClearClipboardAfterJump(): Boolean {
        return preferences().getBoolean(
            Config.KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
            Config.DEFAULT_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
        )
    }

    fun persistSystemLinkClearClipboardAfterJump(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP, value) }
    }

    fun readSystemLinkUserId(): Int {
        return preferences().getInt(Config.KEY_SYSTEM_LINK_USER_ID, Config.DEFAULT_SYSTEM_LINK_USER_ID)
    }

    fun persistSystemLinkUserId(value: Int) {
        preferences().edit { putInt(Config.KEY_SYSTEM_LINK_USER_ID, value) }
    }

    fun readAppListPackages(): Set<String> {
        return preferences().getStringSet(Config.KEY_APP_LIST_PACKAGES, emptySet()).orEmpty()
    }

    fun persistAppListPackages(value: Set<String>) {
        preferences().edit { putStringSet(Config.KEY_APP_LIST_PACKAGES, value) }
    }

    fun readLinkInterceptEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_LINK_INTERCEPT_ENABLED, Config.DEFAULT_LINK_INTERCEPT_ENABLED)
    }

    fun persistLinkInterceptEnabled(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_LINK_INTERCEPT_ENABLED, value) }
    }

    fun readLinkInterceptPackages(): Set<String> {
        return preferences().getStringSet(Config.KEY_LINK_INTERCEPT_PACKAGES, emptySet()).orEmpty()
    }

    fun persistLinkInterceptPackages(value: Set<String>) {
        preferences().edit { putStringSet(Config.KEY_LINK_INTERCEPT_PACKAGES, value) }
    }

    /**
     * 「按应用排除」：某个 App 里点开的哪些地址不要接管。
     *
     * 存成一个小 JSON（`{"包名":["115.com","访问码"]}`）而不是「包名␟规则」的一串行：这里要按 App
     * 整体替换，JSON 读写都是原子的，省得在字符串里手工拼转义。
     */
    fun readLinkInterceptExclusions(): Map<String, List<String>> {
        val raw = preferences().getString(Config.KEY_LINK_INTERCEPT_EXCLUSIONS, null)
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, List<String>>()
            root.keys().forEach { packageName ->
                val array = root.optJSONArray(packageName) ?: return@forEach
                val patterns = ArrayList<String>(array.length())
                for (index in 0 until array.length()) {
                    val pattern = array.optString(index).trim()
                    if (pattern.isNotEmpty()) patterns += pattern
                }
                if (patterns.isNotEmpty()) result[packageName] = patterns
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun persistLinkInterceptExclusions(value: Map<String, List<String>>) {
        val root = JSONObject()
        value.forEach { (packageName, patterns) ->
            if (packageName.isBlank() || patterns.isEmpty()) return@forEach
            root.put(packageName, JSONArray(patterns))
        }
        val text = if (root.length() == 0) "" else root.toString()
        preferences().edit { putString(Config.KEY_LINK_INTERCEPT_EXCLUSIONS, text) }
    }

    fun readDesktopIconHidden(): Boolean {
        val prefs = preferences()
        if (!prefs.contains(Config.KEY_HIDE_DESKTOP_ICON)) {
            // 升级迁移：以前隐藏图标只改组件状态、不写 prefs，这里若直接按默认值读成 false，
            // 启动时的 applyDerivedSettings 会把用户手动藏起来的图标重新放出来。
            // 首次读不到就以组件实况为准，并立刻落盘一次，之后以 prefs 为唯一真相。
            val hidden = runCatching {
                context.packageManager.getComponentEnabledSetting(desktopIconComponent()) ==
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }.getOrDefault(false)
            prefs.edit(commit = true) { putBoolean(Config.KEY_HIDE_DESKTOP_ICON, hidden) }
            return hidden
        }
        return prefs.getBoolean(
            Config.KEY_HIDE_DESKTOP_ICON,
            Config.DEFAULT_HIDE_DESKTOP_ICON,
        )
    }

    fun persistDesktopIconHidden(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_HIDE_DESKTOP_ICON, value) }
        applyDesktopIconComponent(value)
    }

    /** 组件状态只是 prefs 的投影：备份里带的是布尔值，恢复时按它改组件。 */
    private fun applyDesktopIconComponent(hidden: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            desktopIconComponent(),
            if (hidden) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            },
            PackageManager.DONT_KILL_APP,
        )
    }

    fun readCloudSource(): String {
        return preferences().getString(Config.KEY_CLOUD_SOURCE, Config.DEFAULT_CLOUD_SOURCE)
            ?: Config.DEFAULT_CLOUD_SOURCE
    }

    fun persistCloudSource(value: String) {
        preferences().edit { putString(Config.KEY_CLOUD_SOURCE, value) }
    }

    /**
     * 把整份 SharedPreferences 导成 JSON。
     *
     * 不做逐项映射：设置项有四十来个，手写映射表迟早漏一项；直接按类型遍历 `prefs.all`，
     * 以后加新开关也不用回来改这里。
     *
     * @param includeSecrets 默认 false：授权码这类敏感项整条跳过，导出的文件可以随手丢在
     *   聊天记录里；用户明确勾了「包含授权码」才带原文，那种文件才是完整可迁移的备份。
     *   跳过的键名会写进 `redacted` 数组，导入侧和界面据此知道「这次备份里没有凭据」。
     */
    fun exportSettings(includeSecrets: Boolean = false): String {
        val keys = JSONObject()
        val redacted = JSONArray()
        preferences().all.forEach { (key, value) ->
            if (!includeSecrets && key in SECRET_KEYS) {
                redacted.put(key)
                return@forEach
            }
            val entry = when (value) {
                is Boolean -> JSONObject().put("t", "b").put("v", value)
                is Int -> JSONObject().put("t", "i").put("v", value)
                is Long -> JSONObject().put("t", "l").put("v", value)
                is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                is String -> JSONObject().put("t", "t").put("v", value)
                is Set<*> -> JSONObject().put("t", "s").put(
                    "v",
                    JSONArray().apply { value.filterNotNull().forEach { put(it.toString()) } },
                )
                else -> null
            } ?: return@forEach
            keys.put(key, entry)
        }
        return JSONObject()
            .put("app", Config.APPLICATION_ID)
            .put("format", FullBackup.PREFS_FORMAT_VERSION)
            .put("prefs", keys)
            .put("redacted", redacted)
            .toString(2)
    }

    /**
     * 导入设置，返回实际写入的条数；格式不认识返回 -1。
     *
     * 直接覆盖同名键，不清空其它键——这样旧版本导出的备份拿到新版本上，
     * 新版本独有的设置项还能保持默认值。
     */
    fun importSettings(text: String): Int {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return -1
        val keys = root.optJSONObject("prefs") ?: return -1
        var applied = 0
        preferences().edit {
            keys.keys().forEach { key ->
                val entry = keys.optJSONObject(key) ?: return@forEach
                when (entry.optString("t")) {
                    "b" -> putBoolean(key, entry.optBoolean("v"))
                    "i" -> putInt(key, entry.optInt("v"))
                    "l" -> putLong(key, entry.optLong("v"))
                    "f" -> putFloat(key, entry.optDouble("v").toFloat())
                    "t" -> putString(key, entry.optString("v"))
                    "s" -> {
                        val array = entry.optJSONArray("v") ?: JSONArray()
                        putStringSet(key, (0 until array.length()).map { array.optString(it) }.toSet())
                    }
                    else -> return@forEach
                }
                applied++
            }
        }
        // 日志级别是内存缓存的，导入后要让 HyperLog 重新读
        io.github.hypercopy.HyperLog.invalidateLevel()
        return applied
    }

    /**
     * 把这份备份里「被脱敏、没带过来」的凭据从本机清掉，返回清掉几项。
     *
     * 导出时跳过的键不会出现在 `prefs` 里，而 [importSettings] 只覆盖出现过的键、不动其它键，
     * 于是目标机原本填过的授权码会原地留着：界面继续显示「已填写 · 末四位 XXXX」，
     * 实际用的是上一个账号的凭据，和导出侧承诺的「导入后未配置」正好相反。
     * 只清 [SECRET_KEYS] 里的键——脱敏名单本来只会包含它们，也不该让一个手改过的文件
     * 顺手删掉别的设置。
     */
    fun clearRedactedSecrets(names: Collection<String>): Int {
        val targets = names.filter { it in SECRET_KEYS }
        if (targets.isEmpty()) return 0
        preferences().edit { targets.forEach { remove(it) } }
        return targets.size
    }

    /**
     * 把「有副作用」的设置按当前值重放一遍。
     *
     * 导入备份只写了 SharedPreferences，而桌面图标、日志级别、邮箱轮询这三项
     * 不是读值时就生效的：桌面图标靠 `setComponentEnabledSetting`，日志级别要推给 system_server，
     * 邮箱兜底轮询是闹钟驱动的。
     * 不重放的话设置页显示已经改好、实际行为还是旧的，只有等用户手动再拨一次开关才会对。
     */
    fun applyDerivedSettings() {
        // 语言切换在 v1.24 就撤掉了（只跟随系统），但老版本、或者那个年代导出的备份里
        // 可能还留着 app_language：界面上没有任何入口能把它改回去，留着只会让设置文件夹一条
        // 读不到出处的键，顺手清掉。
        runCatching {
            if (preferences().contains(LEGACY_KEY_APP_LANGUAGE)) {
                preferences().edit { remove(LEGACY_KEY_APP_LANGUAGE) }
            }
        }
        // 1.3.0 去掉了 Shizuku 监听，「工作模式」这个键再没有任何代码读它。老装机升级上来会留着
        // 一条 `clipboard_monitor_mode=shizuku`，还会跟着备份导出到别的机器——配置里多一条查不到
        // 出处的键，下次改设置的人只会以为漏读了。和 app_language 一样，读到就清掉。
        runCatching {
            if (preferences().contains(LEGACY_KEY_CLIPBOARD_MONITOR_MODE)) {
                preferences().edit { remove(LEGACY_KEY_CLIPBOARD_MONITOR_MODE) }
            }
        }
        runCatching { applyDesktopIconComponent(readDesktopIconHidden()) }
        HyperLog.invalidateLevel()
        runCatching { syncLogLevelToLsposed(App.xposedService, readLogLevel()) }
        // 邮箱验证码的兜底轮询全靠一个单次闹钟（每轮跑完再排下一轮），开关关着或账号没配齐时
        // schedule 会自己撤闹钟。导入的备份里如果开着轮询，不在这里补排一次，闹钟根本不存在，
        // 要等到下次冷启动（App.onCreate）才会开始查——备份里配好的账号看着是好的，实际一直不工作。
        runCatching { MailCodePoller.schedule(context.applicationContext) }
        // 点链接拦截的开关和名单存在 hook 的内存里：导入备份只写了 prefs，不重推一遍的话
        // 界面显示已经开着，system_server 里那份还是旧的（要等下次冷启动才对上）
        runCatching { io.github.hypercopy.link.LinkInterceptSync.sync(context.applicationContext) }
        // 剪贴板直达的「按应用名单」也是 hook 侧的一份内存索引：导入备份只写了 prefs，
        // 不重推的话新名单里的应用要等下次冷启动才会被 hook 认到。
        runCatching { io.github.hypercopy.data.rules.TriggerIndexSync.sync(context.applicationContext) }
    }

    private fun desktopIconComponent() = ComponentName(context.packageName, DESKTOP_ICON_ALIAS)

    private fun preferences(): SharedPreferences = settingsPreferences(context)

    private companion object {
        const val DESKTOP_ICON_ALIAS = "io.github.hypercopy.ui.framework.MainActivityAlias"

        /**
         * 导出时要脱敏的键。
         *
         * 只放「泄露了能直接进别人账号」的东西：目前就是 QQ 邮箱 IMAP 授权码。
         * 新增这类凭据时往这里加一条，导出侧不用再改。
         */
        val SECRET_KEYS = setOf(Config.KEY_MAIL_QQ_AUTH_CODE)

        /** 早就没人读的键：v1.24 之前的应用语言（切换入口已撤掉）。 */
        const val LEGACY_KEY_APP_LANGUAGE = "app_language"

        /** 1.3.0 之前的「剪贴板监听方式」（LSPosed / Shizuku），随 Shizuku 支持一起退役。 */
        const val LEGACY_KEY_CLIPBOARD_MONITOR_MODE = "clipboard_monitor_mode"
    }
}

@Volatile
private var cachedPreferences: SharedPreferences? = null

/**
 * 全应用共用一份 SharedPreferences 句柄：仓库被 new 了几十次，不该每次都走一遍系统缓存查找。
 *
 * 落盘策略：默认 `edit { }`（即 `apply()`）。写设置基本都发生在 Compose 的点击回调里，
 * `commit = true` 会在主线程同步 fsync，连拨几个开关就能看出停顿；而 apply 在内存里立即生效，
 * 系统会在 onPause / 进程退出时刷盘，读侧拿到的仍是最新值。
 *
 * 但这句「读侧」只对**本进程**成立：hook 侧的 remote prefs 是另一个进程走文件读
 * （细节见 [persistJumpNotificationMode]），那边要读的键不能 apply。
 * 只有「写完必须立刻落盘」的几处保留 commit：桌面图标的显隐（组件状态是 prefs 的投影，
 * 两者不能错开）、一次性迁移写入，以及切完马上就要生效的跳转方式。
 */
internal fun settingsPreferences(context: Context): SharedPreferences {
    cachedPreferences?.let { return it }
    synchronized(SettingsRepository::class.java) {
        cachedPreferences?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        cachedPreferences = prefs
        return prefs
    }
}
