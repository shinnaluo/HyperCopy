package io.github.hypercopy.ui.pages.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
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

/**
 * 每段的关键词 = 该段卡片渲染的全部文案（标题 + 说明）。
 *
 * 卡片那几张表（`NotifyCardText` 等）就放在各自的卡片函数上面，口径是「卡片上写了什么，
 * 就搜得到什么」。以前是手写的一份关键词清单，少一个说明看不出来：搜「白名单」一条结果都
 * 没有，因为这个词只活在 `app_list_summary` 里；「厂商拦截」「统计参数」「最近任务」一样。
 */

/** 备份卡两个按钮的标题和说明：搜「导入」「导出」都靠它。 */
private val BackupCardText = intArrayOf(
    R.string.settings_backup_import,
    R.string.settings_backup_import_summary,
    R.string.settings_export_center,
    R.string.settings_export_center_summary,
)

internal val SettingsNotifyKeywords =
    intArrayOf(R.string.settings_section_notify) + NotifyCardText

internal val SettingsSmsKeywords = SmsCardText + MailCardText

internal val SettingsJumpKeywords =
    intArrayOf(R.string.settings_section_behaviour) + JumpCardText

internal val SettingsAppearanceKeywords =
    intArrayOf(R.string.settings_section_appearance) + AppearanceCardText

internal val SettingsMaintenanceKeywords =
    intArrayOf(R.string.settings_section_maintenance) + MaintenanceCardText

internal val SettingsBackupKeywords = BackupCardText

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
            // 只有「会真的走岛」才算数：短信开关关着、或者开着写剪贴板时，
            // 验证码根本不会走岛，这时候不该为了它把开关露出来
            smsIslandActive = values.smsCodeEnabled && values.smsCodeIsland && !values.smsCodeClipboard,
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
    charDelayOptions: List<FillDelayOption>,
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
            smsCodeCharDelay = values.smsCodeCharDelay,
            charDelayOptions = charDelayOptions,
            smsCodeAutoSubmit = values.smsCodeAutoSubmit,
            smsCodeBlockedApps = values.smsCodeBlockedApps,
            smsCodeKeywords = values.smsCodeKeywords,
            smsCodeNotifyMinutes = values.smsCodeNotifyMinutes,
            smsDeleteAfterCode = values.smsDeleteAfterCode,
            smsSuppressNotification = values.smsSuppressNotification,
            noticeRecord = values.noticeRecord,
            notifyMinutesOptions = notifyMinutesOptions,
            onSmsCodeEnabledChange = callbacks.onSmsCodeEnabledChange,
            onRequestSmsCodeNotifyPermission = callbacks.onRequestSmsCodeNotifyPermission,
            onSmsCodeClipboardChange = callbacks.onSmsCodeClipboardChange,
            onSmsCodeIslandChange = callbacks.onSmsCodeIslandChange,
            onSmsDeleteAfterCodeChange = callbacks.onSmsDeleteAfterCodeChange,
            onSmsSuppressNotificationChange = callbacks.onSmsSuppressNotificationChange,
            onNoticeRecordChange = callbacks.onNoticeRecordChange,
            onSmsCodeAutoFillChange = callbacks.onSmsCodeAutoFillChange,
            onSmsCodeFillDelayChange = callbacks.onSmsCodeFillDelayChange,
            onSmsCodeCharDelayChange = callbacks.onSmsCodeCharDelayChange,
            onSmsCodeAutoSubmitChange = callbacks.onSmsCodeAutoSubmitChange,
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
            linkInterceptEnabled = values.linkInterceptEnabled,
            onLinkInterceptEnabledChange = callbacks.onLinkInterceptEnabledChange,
            onOpenLinkInterceptApps = callbacks.onOpenLinkInterceptApps,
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
