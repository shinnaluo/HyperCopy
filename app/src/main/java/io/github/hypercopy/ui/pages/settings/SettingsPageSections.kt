package io.github.hypercopy.ui.pages.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.MonitorModeOption
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Refresh

/**
 * 设置页的六段内容，以及各自的搜索关键词。
 *
 * 关键词原来统一堆在页面顶部：加一行设置、忘了在那一堆 `R.string` 里补一个，搜索就永远搜不到它，
 * 而且没有任何报错。现在关键词和分段放在同一个文件里，改一行就在眼皮底下。
 */

/** 搜索匹配：关键词任意命中即可。抽成纯函数是为了能单测（`getString` 由调用方给）。 */
internal fun settingsSectionMatches(
    keywords: IntArray,
    query: String,
    lookup: (Int) -> String,
): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    return keywords.any { lookup(it).contains(trimmed, ignoreCase = true) }
}

internal val SettingsNotifyKeywords = intArrayOf(
    R.string.settings_section_notify,
    R.string.jump_notification_mode,
    R.string.jump_notification_mode_summary,
    R.string.miui_island_bypass_restriction,
    R.string.miui_island_bypass_restriction_summary,
)

internal val SettingsSmsKeywords = intArrayOf(
    R.string.settings_sms_code,
    R.string.settings_sms_code_summary,
    R.string.settings_sms_code_notify_permission,
    R.string.settings_sms_code_clipboard,
    R.string.settings_sms_code_island,
    R.string.settings_sms_code_auto_fill,
    R.string.settings_sms_code_fill_delay,
    R.string.settings_sms_code_blocked,
    R.string.settings_sms_code_keywords,
    R.string.settings_sms_code_pattern,
    R.string.settings_sms_code_notify_minutes,
    R.string.settings_sms_code_guard,
    R.string.settings_mail_code,
    R.string.settings_mail_code_granted,
    R.string.settings_mail_code_summary,
)

internal val SettingsJumpKeywords = intArrayOf(
    R.string.settings_section_behaviour,
    R.string.clipboard_monitor_mode,
    R.string.settings_strip_tracking,
    R.string.settings_usage_ordering,
    R.string.detect_cloned_app,
    R.string.cloned_app_user,
    R.string.app_list,
)

internal val SettingsAppearanceKeywords = intArrayOf(
    R.string.settings_section_appearance,
    R.string.theme,
    R.string.hide_from_recents,
    R.string.hide_desktop_icon,
)

internal val SettingsMaintenanceKeywords = intArrayOf(
    R.string.settings_section_maintenance,
    R.string.settings_diagnostics,
    R.string.log_level,
    R.string.auto_check_update,
    R.string.settings_about,
)

/** 备份以前挂在「维护」的开关上，搜「导入」命不中；现在它自己一份关键词。 */
internal val SettingsBackupKeywords = intArrayOf(
    R.string.settings_export_center,
    R.string.settings_export_center_summary,
    R.string.settings_backup_import,
    R.string.settings_backup_import_summary,
)

internal fun LazyListScope.settingsNotifySection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    jumpNotificationModeOptions: List<JumpNotificationModeOption>,
) {
    item { GroupHeader(stringResource(R.string.settings_section_notify)) }
    item {
        NotifySettingsCard(
            jumpNotificationMode = values.jumpNotificationMode,
            jumpNotificationModeOptions = jumpNotificationModeOptions,
            onJumpNotificationModeChange = callbacks.onJumpNotificationModeChange,
            clipboardMonitorMode = values.clipboardMonitorMode,
            miuiIslandBypassRestriction = values.miuiIslandBypassRestriction,
            onMiuiIslandBypassRestrictionChange = callbacks.onMiuiIslandBypassRestrictionChange,
        )
    }
}

internal fun LazyListScope.settingsSmsSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    miuiIslandSupported: Boolean,
    fillDelayOptions: List<FillDelayOption>,
    notifyMinutesOptions: List<NotifyMinutesOption>,
    onOpenBlockedPicker: () -> Unit,
    onOpenKeywordsDialog: () -> Unit,
    onOpenPatternDialog: () -> Unit,
) {
    item {
        SmsSettingsCard(
            smsCodeEnabled = values.smsCodeEnabled,
            smsCodeNotifyGranted = values.smsCodeNotifyGranted,
            smsCodeClipboard = values.smsCodeClipboard,
            smsCodeIsland = values.smsCodeIsland,
            miuiIslandSupported = miuiIslandSupported,
            smsCodeAutoFill = values.smsCodeAutoFill,
            smsCodeFillDelay = values.smsCodeFillDelay,
            fillDelayOptions = fillDelayOptions,
            smsCodeBlockedApps = values.smsCodeBlockedApps,
            smsCodeKeywords = values.smsCodeKeywords,
            smsCodeNotifyMinutes = values.smsCodeNotifyMinutes,
            notifyMinutesOptions = notifyMinutesOptions,
            onSmsCodeEnabledChange = callbacks.onSmsCodeEnabledChange,
            onRequestSmsCodeNotifyPermission = callbacks.onRequestSmsCodeNotifyPermission,
            onSmsCodeClipboardChange = callbacks.onSmsCodeClipboardChange,
            onSmsCodeIslandChange = callbacks.onSmsCodeIslandChange,
            onSmsCodeAutoFillChange = callbacks.onSmsCodeAutoFillChange,
            onSmsCodeFillDelayChange = callbacks.onSmsCodeFillDelayChange,
            onSmsCodeNotifyMinutesChange = callbacks.onSmsCodeNotifyMinutesChange,
            onOpenBlockedPicker = onOpenBlockedPicker,
            onOpenKeywordsDialog = onOpenKeywordsDialog,
            onOpenPatternDialog = onOpenPatternDialog,
            onOpenSmsCodeGuard = callbacks.onOpenSmsCodeGuard,
        )
    }
    // 邮箱验证码：独立卡片，短信关着也在
    item {
        MailCodeSettingsCard(
            mailCodeEnabled = values.mailCodeEnabled,
            onMailCodeEnabledChange = callbacks.onMailCodeEnabledChange,
            onOpenMailCode = callbacks.onOpenMailCode,
        )
    }
}

internal fun LazyListScope.settingsJumpSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    monitorModeOptions: List<MonitorModeOption>,
    clonedAppUserOptions: List<ClonedAppUserOption>,
) {
    item { GroupHeader(stringResource(R.string.settings_section_behaviour)) }
    item {
        JumpSettingsCard(
            clipboardMonitorMode = values.clipboardMonitorMode,
            monitorModeOptions = monitorModeOptions,
            onClipboardMonitorModeChange = callbacks.onClipboardMonitorModeChange,
            stripTrackingParams = values.stripTrackingParams,
            onStripTrackingParamsChange = callbacks.onStripTrackingParamsChange,
            usageOrdering = values.usageOrdering,
            onUsageOrderingChange = callbacks.onUsageOrderingChange,
            detectClonedApp = values.detectClonedApp,
            onDetectClonedAppChange = callbacks.onDetectClonedAppChange,
            clonedAppUserId = values.clonedAppUserId,
            clonedAppUserOptions = clonedAppUserOptions,
            onClonedAppUserIdChange = callbacks.onClonedAppUserIdChange,
            onOpenAppList = callbacks.onOpenAppList,
        )
    }
}

internal fun LazyListScope.settingsAppearanceSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
) {
    item { GroupHeader(stringResource(R.string.settings_section_appearance)) }
    item {
        AppearanceSettingsCard(
            onOpenTheme = callbacks.onOpenTheme,
            hideFromRecents = values.hideFromRecents,
            onHideFromRecentsChange = callbacks.onHideFromRecentsChange,
            desktopIconHidden = values.desktopIconHidden,
            onDesktopIconHiddenChange = callbacks.onDesktopIconHiddenChange,
        )
    }
}

internal fun LazyListScope.settingsMaintenanceSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    logLevelOptions: List<LogLevelOption>,
    versionLabel: String,
    onOpenAbout: () -> Unit,
) {
    item { GroupHeader(stringResource(R.string.settings_section_maintenance)) }
    item {
        MaintenanceSettingsCard(
            onOpenDiagnostics = callbacks.onOpenDiagnostics,
            logLevel = values.logLevel,
            logLevelOptions = logLevelOptions,
            onLogLevelChange = callbacks.onLogLevelChange,
            autoCheckUpdate = values.autoCheckUpdate,
            onAutoCheckUpdateChange = callbacks.onAutoCheckUpdateChange,
            versionLabel = versionLabel,
            onOpenAbout = onOpenAbout,
        )
    }
}

internal fun LazyListScope.settingsBackupSection(
    onOpenExportCenter: () -> Unit,
    onImport: () -> Unit,
) {
    item {
        Card {
            // 三个页面各自一个导出按钮太散，这里合成一个入口
            SettingsActionWithArrow(
                icon = MiuixIcons.File,
                title = stringResource(R.string.settings_export_center),
                summary = stringResource(R.string.settings_export_center_summary),
                onClick = onOpenExportCenter,
            )
            SettingsActionWithArrow(
                icon = MiuixIcons.Refresh,
                title = stringResource(R.string.settings_backup_import),
                summary = stringResource(R.string.settings_backup_import_summary),
                onClick = onImport,
            )
        }
    }
}
