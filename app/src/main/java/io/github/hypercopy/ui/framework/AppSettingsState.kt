package io.github.hypercopy.ui.framework

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 设置页与首页共用的那份「开关状态」。
 *
 * 原来这些开关是 AppScreen 里二十来个各自 `remember` 的 var，再加上 `reloadSettings()` 里
 * 一模一样地重读二十来行：声明和重读是两份平行的清单，加一个设置项要同时改两处，
 * 漏一处就表现成「整包导入备份后，某个开关还是旧值」。收进这个类以后只有一份清单。
 *
 * 只放「跟设置项一一对应」的状态；`updateDialog`、`dataVersion` 这种纯运行时状态仍留在 AppScreen。
 */
internal class AppSettingsState(private val repository: SettingsRepository) {
    var logLevel by mutableIntStateOf(repository.readLogLevel())
    var autoCheckUpdate by mutableStateOf(repository.readAutoCheckUpdate())
    var hideFromRecents by mutableStateOf(repository.readHideFromRecents())
    var desktopIconHidden by mutableStateOf(repository.readDesktopIconHidden())
    var detectClonedApp by mutableStateOf(repository.readDetectClonedApp())
    var clonedAppUserId by mutableIntStateOf(repository.readClonedAppUserId())
    var miuiIslandBypassRestriction by mutableStateOf(repository.readMiuiIslandBypassRestriction())
    var clipboardMonitorMode by mutableStateOf(
        clipboardMonitorModeFromValue(repository.readClipboardMonitorMode()),
    )
    var jumpNotificationMode by mutableStateOf(
        repository.readJumpNotificationModeSetting(),
    )
    var stripTrackingParams by mutableStateOf(repository.readStripTrackingParams())
    var usageOrdering by mutableStateOf(repository.readUsageOrdering())
    var linkInterceptEnabled by mutableStateOf(repository.readLinkInterceptEnabled())
    var smsCodeEnabled by mutableStateOf(repository.readSmsCodeEnabled())
    var smsCodeAutoFill by mutableStateOf(repository.readSmsCodeAutoFill())
    var smsCodeClipboard by mutableStateOf(repository.readSmsCodeClipboard())
    var smsCodeIsland by mutableStateOf(repository.readSmsCodeIsland())
    var smsCodeFillDelay by mutableIntStateOf(repository.readSmsCodeFillDelay())
    var smsCodeCharDelay by mutableIntStateOf(repository.readSmsCodeCharDelay())
    var smsCodeAutoSubmit by mutableStateOf(repository.readSmsCodeAutoSubmit())
    var smsCodeKeywords by mutableStateOf(repository.readSmsCodeKeywords())
    var smsCodePattern by mutableStateOf(repository.readSmsCodePattern())
    var smsCodeBlockedApps by mutableStateOf(repository.readSmsCodeBlockedApps())
    var smsCodeNotifyMinutes by mutableIntStateOf(repository.readSmsCodeNotifyMinutes())
    var smsDeleteAfterCode by mutableStateOf(repository.readSmsDeleteAfterCode())
    var smsSuppressNotification by mutableStateOf(repository.readSmsSuppressNotification())
    var noticeRecord by mutableStateOf(repository.readNoticeRecord())
    var mailCodeEnabled by mutableStateOf(repository.readMailCodeEnabled())

    /**
     * 只把邮箱验证码这一条对齐磁盘。
     *
     * 它是唯一一个「别的页面也能改」的开关：详情页顶上那个开关写的是同一份 prefs，
     * 而这份状态只在构造和 [reload] 时读过一次。从详情页关掉再回来，设置列表那张卡
     * 还亮着、摘要还写「已开启」，两个页面说法相反。回前台时补读这一条就够，
     * 不用为此把二十来项全读一遍。
     */
    fun syncMailCodeEnabled() {
        mailCodeEnabled = repository.readMailCodeEnabled()
    }

    /** 按磁盘上的值整体重读一遍：导入备份、恢复默认之后用，别让界面停在旧开关上。 */
    fun reload() {
        logLevel = repository.readLogLevel()
        autoCheckUpdate = repository.readAutoCheckUpdate()
        hideFromRecents = repository.readHideFromRecents()
        desktopIconHidden = repository.readDesktopIconHidden()
        detectClonedApp = repository.readDetectClonedApp()
        clonedAppUserId = repository.readClonedAppUserId()
        miuiIslandBypassRestriction = repository.readMiuiIslandBypassRestriction()
        clipboardMonitorMode = clipboardMonitorModeFromValue(repository.readClipboardMonitorMode())
        jumpNotificationMode = repository.readJumpNotificationModeSetting()
        stripTrackingParams = repository.readStripTrackingParams()
        usageOrdering = repository.readUsageOrdering()
        linkInterceptEnabled = repository.readLinkInterceptEnabled()
        smsCodeEnabled = repository.readSmsCodeEnabled()
        smsCodeAutoFill = repository.readSmsCodeAutoFill()
        smsCodeClipboard = repository.readSmsCodeClipboard()
        smsCodeIsland = repository.readSmsCodeIsland()
        smsCodeFillDelay = repository.readSmsCodeFillDelay()
        smsCodeCharDelay = repository.readSmsCodeCharDelay()
        smsCodeAutoSubmit = repository.readSmsCodeAutoSubmit()
        smsCodeKeywords = repository.readSmsCodeKeywords()
        smsCodePattern = repository.readSmsCodePattern()
        smsCodeBlockedApps = repository.readSmsCodeBlockedApps()
        smsCodeNotifyMinutes = repository.readSmsCodeNotifyMinutes()
        smsDeleteAfterCode = repository.readSmsDeleteAfterCode()
        smsSuppressNotification = repository.readSmsSuppressNotification()
        noticeRecord = repository.readNoticeRecord()
        mailCodeEnabled = repository.readMailCodeEnabled()
    }
}
