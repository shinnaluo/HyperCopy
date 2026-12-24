package io.github.hypercopy.ui.pages.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.hypercopy.ui.components.MonitorModeOption
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsIcon
import io.github.hypercopy.ui.components.SettingsItemMargin
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SwitchAction
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Alarm
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Email
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Filter
import top.yukonga.miuix.kmp.icon.extended.Hide
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Paste
import top.yukonga.miuix.kmp.icon.extended.Recent
import top.yukonga.miuix.kmp.icon.extended.Report
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.extended.Unlock
import top.yukonga.miuix.kmp.icon.extended.Unpin
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

/**
 * 设置页各分组的卡片内容。
 *
 * 从 [SettingsPage] 里整块搬出来：页面只留搜索、滚动骨架和几个确认框，
 * 每个分组的字段和回调都摊在自己的 composable 参数上，改一处不会牵动整页。
 * GroupHeader 仍由页面统一渲染，卡片只管自己那几行。
 */

/** [NotifySettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val NotifyCardText = intArrayOf(
    R.string.jump_notification_mode,
    R.string.jump_notification_mode_summary,
    R.string.miui_island_bypass_restriction,
    R.string.miui_island_bypass_restriction_summary,
)

/**
 * 「绕过超级岛限制」这一行什么时候出现。
 *
 * 这个开关不只管跳转岛：验证码通知走岛时 [io.github.hypercopy.sms.SmsCodeNotifier] 也读它。
 * 以前只在「跳转提醒方式 = 超级岛」时才露出来——只用验证码岛、跳转提醒设成「无」的人，
 * 在系统会拦第三方焦点通知的机器上既看不到岛出现，也找不到这个开关。
 * 它依赖 Shizuku（断网走 app_process），所以模式不是 Shizuku 时仍然不显示。
 */
internal fun shouldShowIslandBypassSwitch(
    jumpNotificationMode: JumpNotificationMode,
    smsIslandActive: Boolean,
    clipboardMonitorMode: ClipboardMonitorMode,
): Boolean {
    if (clipboardMonitorMode != ClipboardMonitorMode.Shizuku) return false
    return jumpNotificationMode == JumpNotificationMode.MiuiIsland || smsIslandActive
}

@Composable
internal fun NotifySettingsCard(
    jumpNotificationMode: JumpNotificationMode,
    jumpNotificationModeOptions: List<JumpNotificationModeOption>,
    onJumpNotificationModeChange: (JumpNotificationMode) -> Unit,
    clipboardMonitorMode: ClipboardMonitorMode,
    smsIslandActive: Boolean,
    miuiIslandBypassRestriction: Boolean,
    onMiuiIslandBypassRestrictionChange: (Boolean) -> Unit,
) {
    Card {
        OverlayDropdownPreference(
            title = stringResource(R.string.jump_notification_mode),
            summary = stringResource(R.string.jump_notification_mode_summary),
            items = jumpNotificationModeOptions.map { it.label },
            selectedIndex = jumpNotificationModeOptions.indexOfFirst { it.value == jumpNotificationMode }.coerceAtLeast(0),
            startAction = { SettingsIcon(imageVector = MiuixIcons.Alarm) },
            insideMargin = SettingsItemMargin,
            onSelectedIndexChange = { onJumpNotificationModeChange(jumpNotificationModeOptions[it].value) },
        )
        if (shouldShowIslandBypassSwitch(jumpNotificationMode, smsIslandActive, clipboardMonitorMode)) {
            SwitchAction(
                icon = MiuixIcons.Unlock,
                title = stringResource(R.string.miui_island_bypass_restriction),
                summary = stringResource(R.string.miui_island_bypass_restriction_summary),
                checked = miuiIslandBypassRestriction,
                onCheckedChange = { onMiuiIslandBypassRestrictionChange(!miuiIslandBypassRestriction) },
            )
        }
    }
}

/**
 * 邮箱验证码：自己一张卡，和短信开关完全无关。
 *
 * 以前这一行被 `if (smsCodeEnabled)` 包在短信卡里：关掉短信，邮件验证码就看不到，
 * 只想用邮箱的人根本没有入口。两边本来就是独立的开关，UI 也得是独立的。
 */
/** [MailCodeSettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val MailCardText = intArrayOf(
    R.string.settings_mail_code,
    R.string.settings_mail_code_granted,
    R.string.settings_mail_code_summary,
)

@Composable
internal fun MailCodeSettingsCard(
    mailCodeEnabled: Boolean,
    onMailCodeEnabledChange: (Boolean) -> Unit,
    onOpenMailCode: () -> Unit,
) {
    Card {
        SettingsRow(
            icon = MiuixIcons.Email,
            title = stringResource(R.string.settings_mail_code),
            summary = stringResource(
                if (mailCodeEnabled) R.string.settings_mail_code_granted else R.string.settings_mail_code_summary,
            ),
            onClick = onOpenMailCode,
            trailing = {
                Switch(
                    checked = mailCodeEnabled,
                    onCheckedChange = { onMailCodeEnabledChange(!mailCodeEnabled) },
                )
            },
        )
    }
}

/** [SmsSettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val SmsCardText = intArrayOf(
    R.string.settings_sms_code,
    R.string.settings_sms_code_auto_fill,
    R.string.settings_sms_code_auto_fill_summary,
    R.string.settings_sms_code_auto_submit,
    R.string.settings_sms_code_auto_submit_summary,
    R.string.settings_sms_code_blocked,
    R.string.settings_sms_code_blocked_none,
    R.string.settings_sms_code_blocked_summary,
    R.string.settings_sms_code_char_delay,
    R.string.settings_sms_code_char_delay_summary,
    R.string.settings_sms_code_clipboard,
    R.string.settings_sms_code_clipboard_summary,
    R.string.settings_sms_code_fill_delay,
    R.string.settings_sms_code_fill_delay_summary,
    R.string.settings_sms_code_guard,
    R.string.settings_sms_code_guard_summary,
    R.string.settings_sms_code_island,
    R.string.settings_sms_code_island_summary,
    R.string.settings_sms_code_keywords,
    R.string.settings_sms_code_keywords_count,
    R.string.settings_sms_code_keywords_summary,
    R.string.settings_sms_code_notify_minutes,
    R.string.settings_sms_code_notify_minutes_summary,
    R.string.settings_sms_code_notify_permission,
    R.string.settings_sms_code_notify_permission_summary,
    R.string.settings_sms_code_pattern,
    R.string.settings_sms_code_pattern_summary,
    R.string.settings_sms_code_summary,
    R.string.settings_sms_delete_after_code,
    R.string.settings_sms_delete_after_code_summary,
    R.string.settings_sms_suppress_notification,
    R.string.settings_sms_suppress_notification_summary,
    R.string.settings_notice_record,
    R.string.settings_notice_record_summary,
)

@Composable
internal fun SmsSettingsCard(
    smsCodeEnabled: Boolean,
    smsCodeNotifyGranted: Boolean,
    smsCodeClipboard: Boolean,
    smsCodeIsland: Boolean,
    miuiIslandSupported: Boolean,
    smsCodeAutoFill: Boolean,
    smsCodeFillDelay: Int,
    fillDelayOptions: List<FillDelayOption>,
    smsCodeCharDelay: Int,
    charDelayOptions: List<FillDelayOption>,
    smsCodeAutoSubmit: Boolean,
    smsCodeBlockedApps: Set<String>,
    smsCodeKeywords: String,
    smsCodeNotifyMinutes: Int,
    notifyMinutesOptions: List<NotifyMinutesOption>,
    smsDeleteAfterCode: Boolean,
    smsSuppressNotification: Boolean,
    noticeRecord: Boolean,
    onSmsCodeEnabledChange: (Boolean) -> Unit,
    onRequestSmsCodeNotifyPermission: () -> Unit,
    onSmsCodeClipboardChange: (Boolean) -> Unit,
    onSmsCodeIslandChange: (Boolean) -> Unit,
    onSmsDeleteAfterCodeChange: (Boolean) -> Unit,
    onSmsSuppressNotificationChange: (Boolean) -> Unit,
    onNoticeRecordChange: (Boolean) -> Unit,
    onSmsCodeAutoFillChange: (Boolean) -> Unit,
    onSmsCodeFillDelayChange: (Int) -> Unit,
    onSmsCodeCharDelayChange: (Int) -> Unit,
    onSmsCodeAutoSubmitChange: (Boolean) -> Unit,
    onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    onOpenBlockedPicker: () -> Unit,
    onOpenKeywordsDialog: () -> Unit,
    onOpenPatternDialog: () -> Unit,
    onOpenSmsCodeGuard: () -> Unit,
) {
    Card {
        SwitchAction(
            icon = MiuixIcons.Messages,
            title = stringResource(R.string.settings_sms_code),
            summary = stringResource(R.string.settings_sms_code_summary),
            checked = smsCodeEnabled,
            onCheckedChange = { onSmsCodeEnabledChange(!smsCodeEnabled) },
        )
        if (smsCodeEnabled) {
            if (!smsCodeNotifyGranted) {
                SettingsActionWithArrow(
                    icon = MiuixIcons.Lock,
                    title = stringResource(R.string.settings_sms_code_notify_permission),
                    summary = stringResource(R.string.settings_sms_code_notify_permission_summary),
                    onClick = onRequestSmsCodeNotifyPermission,
                )
            }
            SwitchAction(
                icon = MiuixIcons.Copy,
                title = stringResource(R.string.settings_sms_code_clipboard),
                summary = stringResource(R.string.settings_sms_code_clipboard_summary),
                checked = smsCodeClipboard,
                onCheckedChange = { onSmsCodeClipboardChange(!smsCodeClipboard) },
            )
            // 只在没开写剪贴板、而且确实是小米机型时才露出来：
            // 非 MIUI 上焦点通知参数会被系统忽略，开关摆着只会让人以为坏了
            if (!smsCodeClipboard && miuiIslandSupported) {
                SwitchAction(
                    icon = MiuixIcons.Copy,
                    title = stringResource(R.string.settings_sms_code_island),
                    summary = stringResource(R.string.settings_sms_code_island_summary),
                    checked = smsCodeIsland,
                    onCheckedChange = { onSmsCodeIslandChange(!smsCodeIsland) },
                )
            }
            SwitchAction(
                icon = MiuixIcons.Edit,
                title = stringResource(R.string.settings_sms_code_auto_fill),
                summary = stringResource(R.string.settings_sms_code_auto_fill_summary),
                checked = smsCodeAutoFill,
                onCheckedChange = { onSmsCodeAutoFillChange(!smsCodeAutoFill) },
            )
            if (smsCodeAutoFill) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_sms_code_fill_delay),
                    summary = stringResource(R.string.settings_sms_code_fill_delay_summary),
                    items = fillDelayOptions.map { it.label },
                    selectedIndex = fillDelayOptions.indexOfFirst { it.value == smsCodeFillDelay }.coerceAtLeast(0),
                    startAction = { SettingsIcon(imageVector = MiuixIcons.Tune) },
                    insideMargin = SettingsItemMargin,
                    onSelectedIndexChange = { onSmsCodeFillDelayChange(fillDelayOptions[it].value) },
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_sms_code_char_delay),
                    summary = stringResource(R.string.settings_sms_code_char_delay_summary),
                    items = charDelayOptions.map { it.label },
                    selectedIndex = charDelayOptions.indexOfFirst { it.value == smsCodeCharDelay }.coerceAtLeast(0),
                    startAction = { SettingsIcon(imageVector = MiuixIcons.Tune) },
                    insideMargin = SettingsItemMargin,
                    onSelectedIndexChange = { onSmsCodeCharDelayChange(charDelayOptions[it].value) },
                )
                SwitchAction(
                    icon = MiuixIcons.Edit,
                    title = stringResource(R.string.settings_sms_code_auto_submit),
                    summary = stringResource(R.string.settings_sms_code_auto_submit_summary),
                    checked = smsCodeAutoSubmit,
                    onCheckedChange = { onSmsCodeAutoSubmitChange(!smsCodeAutoSubmit) },
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.Unpin,
                    title = stringResource(R.string.settings_sms_code_blocked),
                    summary = if (smsCodeBlockedApps.isEmpty()) {
                        stringResource(R.string.settings_sms_code_blocked_none)
                    } else {
                        stringResource(R.string.settings_sms_code_blocked_summary, smsCodeBlockedApps.size)
                    },
                    onClick = onOpenBlockedPicker,
                )
            }
            SettingsActionWithArrow(
                icon = MiuixIcons.Edit,
                title = stringResource(R.string.settings_sms_code_keywords),
                summary = if (smsCodeKeywords.isBlank()) {
                    stringResource(R.string.settings_sms_code_keywords_summary)
                } else {
                    stringResource(
                        R.string.settings_sms_code_keywords_count,
                        SmsCodeExtractor.parseKeywords(smsCodeKeywords).size,
                    )
                },
                onClick = onOpenKeywordsDialog,
            )
            SettingsActionWithArrow(
                icon = MiuixIcons.File,
                title = stringResource(R.string.settings_sms_code_pattern),
                summary = stringResource(R.string.settings_sms_code_pattern_summary),
                onClick = onOpenPatternDialog,
            )
            OverlayDropdownPreference(
                title = stringResource(R.string.settings_sms_code_notify_minutes),
                summary = stringResource(R.string.settings_sms_code_notify_minutes_summary),
                items = notifyMinutesOptions.map { it.label },
                selectedIndex = notifyMinutesOptions
                    .indexOfFirst { it.value == smsCodeNotifyMinutes }
                    .coerceAtLeast(0),
                startAction = { SettingsIcon(imageVector = MiuixIcons.Tune) },
                insideMargin = SettingsItemMargin,
                onSelectedIndexChange = { onSmsCodeNotifyMinutesChange(notifyMinutesOptions[it].value) },
            )
            // 这两条都只在「提取成功」那一刻起作用，所以放在验证码开关里面：
            // 总开关关着的时候它们本来就不会被触发，摆出来只会让人以为哪儿不对
            SwitchAction(
                icon = MiuixIcons.Delete,
                title = stringResource(R.string.settings_sms_delete_after_code),
                summary = stringResource(R.string.settings_sms_delete_after_code_summary),
                checked = smsDeleteAfterCode,
                onCheckedChange = { onSmsDeleteAfterCodeChange(!smsDeleteAfterCode) },
            )
            SwitchAction(
                icon = MiuixIcons.Blocklist,
                title = stringResource(R.string.settings_sms_suppress_notification),
                summary = stringResource(R.string.settings_sms_suppress_notification_summary),
                checked = smsSuppressNotification,
                onCheckedChange = { onSmsSuppressNotificationChange(!smsSuppressNotification) },
            )
            // 记录通知不属于「验证码」，放在这里是因为它跟上面两个开关共用同一条通知监听通道：
            // 用户开过邮箱验证码，通知使用权已经在手，这里只是把它再借来记一条记录
            SwitchAction(
                icon = MiuixIcons.Notes,
                title = stringResource(R.string.settings_notice_record),
                summary = stringResource(R.string.settings_notice_record_summary),
                checked = noticeRecord,
                onCheckedChange = { onNoticeRecordChange(!noticeRecord) },
            )
        }
        SettingsActionWithArrow(
            icon = MiuixIcons.Blocklist,
            title = stringResource(R.string.settings_sms_code_guard),
            summary = stringResource(R.string.settings_sms_code_guard_summary),
            onClick = onOpenSmsCodeGuard,
        )
        // 验证码规则和短信拦截规则不在这里再开一条：它们已经并入「规则」页的
        // 验证码提取 / 短信拦截两档，同一样东西在两个地方各有一个入口，
        // 改完还得自己猜哪边生效。设置页只留开关，规则去规则页改。
    }
}

/** [JumpSettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val JumpCardText = intArrayOf(
    R.string.app_list,
    R.string.app_list_summary,
    R.string.clipboard_monitor_mode,
    R.string.clipboard_monitor_mode_summary,
    R.string.cloned_app_user,
    R.string.cloned_app_user_summary,
    R.string.detect_cloned_app,
    R.string.detect_cloned_app_summary,
    R.string.settings_strip_tracking,
    R.string.settings_strip_tracking_summary,
    R.string.settings_usage_ordering,
    R.string.settings_usage_ordering_summary,
    R.string.link_intercept,
    R.string.link_intercept_summary,
    R.string.link_intercept_apps,
    R.string.link_intercept_apps_summary,
)

@Composable
internal fun JumpSettingsCard(
    clipboardMonitorMode: ClipboardMonitorMode,
    monitorModeOptions: List<MonitorModeOption>,
    onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    stripTrackingParams: Boolean,
    onStripTrackingParamsChange: (Boolean) -> Unit,
    usageOrdering: Boolean,
    onUsageOrderingChange: (Boolean) -> Unit,
    linkInterceptEnabled: Boolean,
    onLinkInterceptEnabledChange: (Boolean) -> Unit,
    onOpenLinkInterceptApps: () -> Unit,
    detectClonedApp: Boolean,
    onDetectClonedAppChange: (Boolean) -> Unit,
    clonedAppUserId: Int,
    clonedAppUserOptions: List<ClonedAppUserOption>,
    onClonedAppUserIdChange: (Int) -> Unit,
    onOpenAppList: () -> Unit,
) {
    Card {
        OverlayDropdownPreference(
            title = stringResource(R.string.clipboard_monitor_mode),
            summary = stringResource(R.string.clipboard_monitor_mode_summary),
            items = monitorModeOptions.map { it.label },
            selectedIndex = monitorModeOptions.indexOfFirst { it.value == clipboardMonitorMode }.coerceAtLeast(0),
            startAction = { SettingsIcon(imageVector = MiuixIcons.Paste) },
            insideMargin = SettingsItemMargin,
            onSelectedIndexChange = { onClipboardMonitorModeChange(monitorModeOptions[it].value) },
        )
        SwitchAction(
            icon = MiuixIcons.Filter,
            title = stringResource(R.string.settings_strip_tracking),
            summary = stringResource(R.string.settings_strip_tracking_summary),
            checked = stripTrackingParams,
            onCheckedChange = { onStripTrackingParamsChange(!stripTrackingParams) },
        )
        SwitchAction(
            icon = MiuixIcons.Sort,
            title = stringResource(R.string.settings_usage_ordering),
            summary = stringResource(R.string.settings_usage_ordering_summary),
            checked = usageOrdering,
            onCheckedChange = { onUsageOrderingChange(!usageOrdering) },
        )
        SwitchAction(
            icon = MiuixIcons.Link,
            title = stringResource(R.string.link_intercept),
            summary = stringResource(R.string.link_intercept_summary),
            checked = linkInterceptEnabled,
            onCheckedChange = { onLinkInterceptEnabledChange(!linkInterceptEnabled) },
        )
        if (linkInterceptEnabled) {
            SettingsActionWithArrow(
                icon = MiuixIcons.ListView,
                title = stringResource(R.string.link_intercept_apps),
                summary = stringResource(R.string.link_intercept_apps_summary),
                onClick = onOpenLinkInterceptApps,
            )
        }
        SwitchAction(
            icon = MiuixIcons.HorizontalSplit,
            title = stringResource(R.string.detect_cloned_app),
            summary = stringResource(R.string.detect_cloned_app_summary),
            checked = detectClonedApp,
            onCheckedChange = { onDetectClonedAppChange(!detectClonedApp) },
        )
        if (detectClonedApp) {
            OverlayDropdownPreference(
                title = stringResource(R.string.cloned_app_user),
                summary = stringResource(R.string.cloned_app_user_summary),
                items = clonedAppUserOptions.map { it.label },
                selectedIndex = clonedAppUserOptions.indexOfFirst { it.userId == clonedAppUserId }.coerceAtLeast(0),
                startAction = { SettingsIcon(imageVector = MiuixIcons.HorizontalSplit) },
                insideMargin = SettingsItemMargin,
                onSelectedIndexChange = { onClonedAppUserIdChange(clonedAppUserOptions[it].userId) },
            )
        }
        SettingsActionWithArrow(
            icon = MiuixIcons.ListView,
            title = stringResource(R.string.app_list),
            summary = stringResource(R.string.app_list_summary),
            onClick = onOpenAppList,
        )
    }
}

/** [AppearanceSettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val AppearanceCardText = intArrayOf(
    R.string.hide_desktop_icon,
    R.string.hide_desktop_icon_summary,
    R.string.hide_from_recents,
    R.string.hide_from_recents_summary,
    R.string.theme,
    R.string.theme_summary,
)

@Composable
internal fun AppearanceSettingsCard(
    onOpenTheme: () -> Unit,
    hideFromRecents: Boolean,
    onHideFromRecentsChange: (Boolean) -> Unit,
    desktopIconHidden: Boolean,
    onDesktopIconHiddenChange: (Boolean) -> Unit,
) {
    Card {
        SettingsActionWithArrow(
            icon = MiuixIcons.Theme,
            title = stringResource(R.string.theme),
            summary = stringResource(R.string.theme_summary),
            onClick = onOpenTheme,
        )
        SwitchAction(
            icon = MiuixIcons.Recent,
            title = stringResource(R.string.hide_from_recents),
            summary = stringResource(R.string.hide_from_recents_summary),
            checked = hideFromRecents,
            onCheckedChange = { onHideFromRecentsChange(!hideFromRecents) },
        )
        SwitchAction(
            icon = MiuixIcons.Hide,
            title = stringResource(R.string.hide_desktop_icon),
            summary = stringResource(R.string.hide_desktop_icon_summary),
            checked = desktopIconHidden,
            onCheckedChange = { onDesktopIconHiddenChange(!desktopIconHidden) },
        )
    }
}

/** [MaintenanceSettingsCard] 渲染的每一句文案。加一行设置就把它的标题和说明补进来，设置页搜索靠这张表命中。 */
internal val MaintenanceCardText = intArrayOf(
    R.string.auto_check_update,
    R.string.auto_check_update_summary,
    R.string.log_level,
    R.string.log_level_summary,
    R.string.settings_about,
    R.string.settings_about_summary,
    R.string.settings_diagnostics,
    R.string.settings_diagnostics_summary,
)

@Composable
internal fun MaintenanceSettingsCard(
    onOpenDiagnostics: () -> Unit,
    logLevel: Int,
    logLevelOptions: List<LogLevelOption>,
    onLogLevelChange: (Int) -> Unit,
    autoCheckUpdate: Boolean,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    versionLabel: String,
    onOpenAbout: () -> Unit,
) {
    Card {
        SettingsActionWithArrow(
            icon = MiuixIcons.Report,
            title = stringResource(R.string.settings_diagnostics),
            summary = stringResource(R.string.settings_diagnostics_summary),
            onClick = onOpenDiagnostics,
        )
        OverlayDropdownPreference(
            title = stringResource(R.string.log_level),
            summary = stringResource(R.string.log_level_summary),
            items = logLevelOptions.map { it.label },
            selectedIndex = logLevelOptions.indexOfFirst { it.value == logLevel }.coerceAtLeast(0),
            startAction = { SettingsIcon(imageVector = MiuixIcons.Notes) },
            insideMargin = SettingsItemMargin,
            onSelectedIndexChange = { onLogLevelChange(logLevelOptions[it].value) },
        )
        SwitchAction(
            icon = MiuixIcons.Update,
            title = stringResource(R.string.auto_check_update),
            summary = stringResource(R.string.auto_check_update_summary),
            checked = autoCheckUpdate,
            onCheckedChange = { onAutoCheckUpdateChange(!autoCheckUpdate) },
        )
        SettingsActionWithArrow(
            icon = MiuixIcons.Info,
            title = stringResource(R.string.settings_about),
            summary = stringResource(R.string.settings_about_summary, versionLabel),
            onClick = onOpenAbout,
        )
    }
}