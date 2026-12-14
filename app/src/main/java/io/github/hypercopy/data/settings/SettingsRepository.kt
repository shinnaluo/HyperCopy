package io.github.hypercopy.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.edit
import io.github.hypercopy.App
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.monitor.ClipboardMonitorController
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.libxposed.service.XposedService
import org.json.JSONArray
import org.json.JSONObject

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
        preferences().edit(commit = true) { putInt(Config.KEY_LOG_LEVEL, value) }
        // 日志级别是内存缓存的，改完要让 HyperLog 重新读一次
        io.github.hypercopy.HyperLog.invalidateLevel()
        syncLogLevelToLsposed(App.xposedService, value)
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
        preferences().edit(commit = true) { putBoolean(Config.KEY_AUTO_CHECK_UPDATE, value) }
    }

    fun readHideFromRecents(): Boolean {
        return preferences().getBoolean(Config.KEY_HIDE_FROM_RECENTS, Config.DEFAULT_HIDE_FROM_RECENTS)
    }

    fun persistHideFromRecents(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_HIDE_FROM_RECENTS, value) }
    }

    fun readAppLanguage(): String {
        return preferences().getString(Config.KEY_APP_LANGUAGE, Config.DEFAULT_APP_LANGUAGE) ?: Config.DEFAULT_APP_LANGUAGE
    }

    fun readColorMode(): String {
        return preferences().getString(Config.KEY_COLOR_MODE, Config.DEFAULT_COLOR_MODE) ?: Config.DEFAULT_COLOR_MODE
    }

    fun persistColorMode(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_COLOR_MODE, value) }
    }

    fun readClipboardMonitorMode(): String {
        return preferences().getString(
            Config.KEY_CLIPBOARD_MONITOR_MODE,
            Config.DEFAULT_CLIPBOARD_MONITOR_MODE,
        ) ?: Config.DEFAULT_CLIPBOARD_MONITOR_MODE
    }

    fun persistClipboardMonitorMode(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_CLIPBOARD_MONITOR_MODE, value) }
    }

    /** 全项目只有这一个地方判断工作模式，别再各自拿常量比字符串。 */
    fun isShizukuMode(): Boolean = readClipboardMonitorMode() == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU

    fun readJumpNotificationMode(): String {
        return preferences().getString(
            Config.KEY_JUMP_NOTIFICATION_MODE,
            Config.DEFAULT_JUMP_NOTIFICATION_MODE,
        ) ?: Config.DEFAULT_JUMP_NOTIFICATION_MODE
    }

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
        preferences().edit(commit = true) { putBoolean(Config.KEY_MIUI_ISLAND_BYPASS_RESTRICTION, value) }
    }

    fun readStripTrackingParams(): Boolean {
        return preferences().getBoolean(
            Config.KEY_STRIP_TRACKING_PARAMS,
            Config.DEFAULT_STRIP_TRACKING_PARAMS,
        )
    }

    fun persistStripTrackingParams(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_STRIP_TRACKING_PARAMS, value) }
    }

    fun readUsageOrdering(): Boolean {
        return preferences().getBoolean(Config.KEY_USAGE_ORDERING, Config.DEFAULT_USAGE_ORDERING)
    }

    fun persistUsageOrdering(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_USAGE_ORDERING, value) }
    }

    fun readSmsCodeEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_ENABLED, Config.DEFAULT_SMS_CODE_ENABLED)
    }

    fun persistSmsCodeEnabled(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SMS_CODE_ENABLED, value) }
    }

    fun readSmsCodeAutoFill(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_AUTO_FILL, Config.DEFAULT_SMS_CODE_AUTO_FILL)
    }

    fun persistSmsCodeAutoFill(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SMS_CODE_AUTO_FILL, value) }
    }

    fun readSmsCodeClipboard(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_CLIPBOARD, Config.DEFAULT_SMS_CODE_CLIPBOARD)
    }

    fun persistSmsCodeClipboard(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SMS_CODE_CLIPBOARD, value) }
    }

    /** 没开写剪贴板时，把验证码通知做成超级岛样式，右侧按钮直接复制。 */
    fun readSmsCodeIsland(): Boolean {
        return preferences().getBoolean(Config.KEY_SMS_CODE_ISLAND, Config.DEFAULT_SMS_CODE_ISLAND)
    }

    fun persistSmsCodeIsland(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SMS_CODE_ISLAND, value) }
    }

    /** 用户追加的关键词原文（逗号 / 换行分隔）；拆词交给 `SmsCodeExtractor.parseKeywords`。 */
    fun readSmsCodeKeywords(): String {
        return preferences().getString(Config.KEY_SMS_CODE_KEYWORDS, "").orEmpty()
    }

    fun persistSmsCodeKeywords(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_SMS_CODE_KEYWORDS, value) }
    }

    /**
     * 云端「短信」关键词包合并：只追加本地还没有的词，返回实际新增条数。
     * 用户自己删掉的词下次再下同一个包会回来，但不会重复堆积。
     */
    fun mergeSmsKeywords(extra: List<String>): Int {
        val existing = SmsCodeExtractor.parseKeywords(readSmsCodeKeywords())
        val merged = mergeKeywords(existing, extra)
        val added = merged.size - existing.size
        if (added > 0) persistSmsCodeKeywords(merged.joinToString(","))
        return added
    }

    private fun mergeKeywords(existing: List<String>, extra: List<String>): List<String> {
        val seen = existing.toMutableSet()
        val result = existing.toMutableList()
        extra.forEach { keyword ->
            val trimmed = keyword.trim()
            if (trimmed.isNotEmpty() && seen.add(trimmed)) result += trimmed
        }
        return result
    }

    /**
     * 撤掉一个云端关键词包：把包里那些词从本地删掉，返回实际删掉的条数。
     * 只删自己的词，用户手填的其他关键词不动。
     */
    fun removeSmsKeywords(targets: List<String>): Int {
        if (targets.isEmpty()) return 0
        val drop = targets.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val existing = SmsCodeExtractor.parseKeywords(readSmsCodeKeywords())
        val remain = existing.filterNot { it in drop }
        val removed = existing.size - remain.size
        if (removed > 0) persistSmsCodeKeywords(remain.joinToString(","))
        return removed
    }

    /** 用户自定义的验证码正则原文，空串表示用内置。 */
    fun readSmsCodePattern(): String {
        return preferences().getString(Config.KEY_SMS_CODE_PATTERN, "").orEmpty()
    }

    fun persistSmsCodePattern(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_SMS_CODE_PATTERN, value) }
    }

    /** 注入前的等待毫秒数，默认 0（收到就填）。 */
    fun readSmsCodeFillDelay(): Int {
        return preferences().getInt(Config.KEY_SMS_CODE_FILL_DELAY, 0)
    }

    fun persistSmsCodeFillDelay(value: Int) {
        preferences().edit(commit = true) { putInt(Config.KEY_SMS_CODE_FILL_DELAY, value) }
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
        preferences().edit(commit = true) {
            putString(Config.KEY_SMS_CODE_BLOCKED_APPS, value.joinToString(","))
        }
    }

    /** 通知在通知栏留多少分钟，0 = 一直留着。 */
    fun readSmsCodeNotifyMinutes(): Int {
        return preferences()
            .getInt(Config.KEY_SMS_CODE_NOTIFY_MINUTES, Config.DEFAULT_SMS_CODE_NOTIFY_MINUTES)
            .coerceIn(0, 60)
    }

    fun persistSmsCodeNotifyMinutes(value: Int) {
        preferences().edit(commit = true) {
            putInt(Config.KEY_SMS_CODE_NOTIFY_MINUTES, value.coerceIn(0, 60))
        }
    }

    // ---- 邮箱验证码 ----

    /** 邮箱验证码总开关，和短信那条互不影响。 */
    fun readMailCodeEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_MAIL_CODE_ENABLED, Config.DEFAULT_MAIL_CODE_ENABLED)
    }

    fun persistMailCodeEnabled(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_MAIL_CODE_ENABLED, value) }
    }

    fun readMailQqAddress(): String {
        return preferences().getString(Config.KEY_MAIL_QQ_ADDRESS, "").orEmpty()
    }

    fun persistMailQqAddress(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_MAIL_QQ_ADDRESS, value.trim()) }
    }

    /** 授权码：只在这里读写，日志和界面一律走脱敏形式，不要直接打印原文。 */
    fun readMailQqAuthCode(): String {
        return preferences().getString(Config.KEY_MAIL_QQ_AUTH_CODE, "").orEmpty()
    }

    fun persistMailQqAuthCode(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_MAIL_QQ_AUTH_CODE, value.trim()) }
    }

    fun readMailLastPollAt(): Long {
        return preferences().getLong(Config.KEY_MAIL_LAST_POLL_AT, 0L)
    }

    fun persistMailLastPollAt(value: Long) {
        preferences().edit(commit = true) { putLong(Config.KEY_MAIL_LAST_POLL_AT, value) }
    }

    fun readMailLastUid(): Long {
        return preferences().getLong(Config.KEY_MAIL_LAST_UID, 0L)
    }

    fun persistMailLastUid(value: Long) {
        preferences().edit(commit = true) { putLong(Config.KEY_MAIL_LAST_UID, value) }
    }

    fun readMailStatus(): String {
        return preferences().getString(Config.KEY_MAIL_STATUS, Config.MAIL_STATUS_NONE)
            ?: Config.MAIL_STATUS_NONE
    }

    fun readMailStatusAt(): Long {
        return preferences().getLong(Config.KEY_MAIL_STATUS_AT, 0L)
    }

    /**
     * 连续多少轮没取到新邮件。
     *
     * 只用来决定下一次隔多久（见 [io.github.hypercopy.mail.MailPollPolicy]）；读不到就当 0，
     * 最坏结果只是多查一轮，不会影响功能。
     */
    fun readMailEmptyStreak(): Int {
        return preferences().getInt(Config.KEY_MAIL_EMPTY_STREAK, 0)
    }

    fun persistMailEmptyStreak(value: Int) {
        preferences().edit { putInt(Config.KEY_MAIL_EMPTY_STREAK, value.coerceAtLeast(0)) }
    }

    /** 结论和结论时间一起写：分开写会出现「状态新、时间旧」的错位。 */
    fun persistMailStatus(status: String, at: Long = System.currentTimeMillis()) {
        preferences().edit(commit = true) {
            putString(Config.KEY_MAIL_STATUS, status)
            putLong(Config.KEY_MAIL_STATUS_AT, at)
        }
    }

    /** IMAP 账号齐不齐：地址和授权码都填了才算能轮询。 */
    fun hasMailImapAccount(): Boolean = readMailQqAddress().isNotBlank() && readMailQqAuthCode().isNotBlank()

    /** 用户追加监听的邮件客户端包名，原文（逗号或换行分隔）。 */
    fun readMailExtraPackages(): String {
        return preferences().getString(Config.KEY_MAIL_EXTRA_PACKAGES, "").orEmpty()
    }

    fun persistMailExtraPackages(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_MAIL_EXTRA_PACKAGES, value.trim()) }
    }

    fun readMailOcrEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_MAIL_OCR_ENABLED, Config.DEFAULT_MAIL_OCR_ENABLED)
    }

    fun persistMailOcrEnabled(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_MAIL_OCR_ENABLED, value) }
    }

    fun readAppListWorkMode(): String {
        return preferences().getString(
            Config.KEY_APP_LIST_WORK_MODE,
            Config.DEFAULT_APP_LIST_WORK_MODE,
        ) ?: Config.DEFAULT_APP_LIST_WORK_MODE
    }

    fun persistAppListWorkMode(value: String) {
        preferences().edit(commit = true) { putString(Config.KEY_APP_LIST_WORK_MODE, value) }
    }

    fun readIgnoreJumpApp(): Boolean {
        return preferences().getBoolean(Config.KEY_IGNORE_JUMP_APP, Config.DEFAULT_IGNORE_JUMP_APP)
    }

    fun persistIgnoreJumpApp(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_IGNORE_JUMP_APP, value) }
    }

    fun readDetectClonedApp(): Boolean {
        return preferences().getBoolean(Config.KEY_DETECT_CLONED_APP, Config.DEFAULT_DETECT_CLONED_APP)
    }

    fun persistDetectClonedApp(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_DETECT_CLONED_APP, value) }
    }

    fun readClonedAppUserId(): Int {
        return preferences().getInt(Config.KEY_CLONED_APP_USER_ID, Config.DEFAULT_CLONED_APP_USER_ID)
    }

    fun persistClonedAppUserId(value: Int) {
        preferences().edit(commit = true) { putInt(Config.KEY_CLONED_APP_USER_ID, value) }
    }

    fun readSystemLinkHandling(): Boolean {
        return preferences().getBoolean(Config.KEY_SYSTEM_LINK_HANDLING, Config.DEFAULT_SYSTEM_LINK_HANDLING)
    }

    fun persistSystemLinkHandling(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SYSTEM_LINK_HANDLING, value) }
    }

    fun readSystemLinkClearClipboardAfterJump(): Boolean {
        return preferences().getBoolean(
            Config.KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
            Config.DEFAULT_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP,
        )
    }

    fun persistSystemLinkClearClipboardAfterJump(value: Boolean) {
        preferences().edit(commit = true) { putBoolean(Config.KEY_SYSTEM_LINK_CLEAR_CLIPBOARD_AFTER_JUMP, value) }
    }

    fun readSystemLinkUserId(): Int {
        return preferences().getInt(Config.KEY_SYSTEM_LINK_USER_ID, Config.DEFAULT_SYSTEM_LINK_USER_ID)
    }

    fun persistSystemLinkUserId(value: Int) {
        preferences().edit(commit = true) { putInt(Config.KEY_SYSTEM_LINK_USER_ID, value) }
    }

    fun readAppListPackages(): Set<String> {
        return preferences().getStringSet(Config.KEY_APP_LIST_PACKAGES, emptySet()).orEmpty()
    }

    fun persistAppListPackages(value: Set<String>) {
        preferences().edit(commit = true) { putStringSet(Config.KEY_APP_LIST_PACKAGES, value) }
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
        preferences().edit(commit = true) { putString(Config.KEY_CLOUD_SOURCE, value) }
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
        preferences().edit(commit = true) {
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
     * 把「有副作用」的设置按当前值重放一遍。
     *
     * 导入备份只写了 SharedPreferences，而桌面图标、日志级别、监听服务这三项不是读值时就生效的：
     * 桌面图标靠 `setComponentEnabledSetting`，日志级别要推给 system_server，监听服务要重建。
     * 不重放的话设置页显示已经改好、实际行为还是旧的，只有等用户手动再拨一次开关才会对。
     */
    fun applyDerivedSettings() {
        runCatching { applyDesktopIconComponent(readDesktopIconHidden()) }
        HyperLog.invalidateLevel()
        runCatching { syncLogLevelToLsposed(App.xposedService, readLogLevel()) }
        runCatching {
            ClipboardMonitorController.onModeChanged(context.applicationContext, readClipboardMonitorMode())
        }
    }

    private fun desktopIconComponent() = ComponentName(context.packageName, DESKTOP_ICON_ALIAS)

    /**
     * 一个应用只该有一份 SharedPreferences 句柄：这个仓库被 new 了三十多次，
     * 而 getSharedPreferences 每次都要走一次系统缓存查找。
     */
    private fun preferences(): SharedPreferences = cachedPrefs(context)

    private companion object {
        const val DESKTOP_ICON_ALIAS = "io.github.hypercopy.ui.framework.MainActivityAlias"

        /**
         * 导出时要脱敏的键。
         *
         * 只放「泄露了能直接进别人账号」的东西：目前就是 QQ 邮箱 IMAP 授权码。
         * 新增这类凭据时往这里加一条，导出侧不用再改。
         */
        val SECRET_KEYS = setOf(Config.KEY_MAIL_QQ_AUTH_CODE)
    }
}

@Volatile
private var cachedPreferences: SharedPreferences? = null

private fun cachedPrefs(context: Context): SharedPreferences {
    cachedPreferences?.let { return it }
    synchronized(SettingsRepository::class.java) {
        cachedPreferences?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        cachedPreferences = prefs
        return prefs
    }
}
