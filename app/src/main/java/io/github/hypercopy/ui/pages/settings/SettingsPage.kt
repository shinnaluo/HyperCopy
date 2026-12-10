package io.github.hypercopy.ui.pages.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.hypercopy.sms.SmsCodeRecord
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.JumpNotificationMode
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.SettingsAction
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsIcon
import io.github.hypercopy.ui.components.SmsCodeRecordsDialog
import io.github.hypercopy.ui.components.SmsCodeTestDialog
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SwitchAction
import io.github.hypercopy.ui.framework.PagePadding
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.AppRecording
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Carrier
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.extended.Unpin
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

@Composable
fun SettingsPage(
    modifier: Modifier = Modifier,
    logLevel: Int,
    autoCheckUpdate: Boolean,
    hideFromRecents: Boolean,
    desktopIconHidden: Boolean,
    detectClonedApp: Boolean,
    clonedAppUserId: Int,
    clonedAppUsers: List<AndroidUser>,
    miuiIslandBypassRestriction: Boolean,
    clipboardMonitorMode: ClipboardMonitorMode,
    jumpNotificationMode: JumpNotificationMode,
    stripTrackingParams: Boolean,
    usageOrdering: Boolean,
    smsCodeEnabled: Boolean,
    smsCodeAutoFill: Boolean,
    smsCodeClipboard: Boolean,
    smsCodeIsland: Boolean,
    smsCodeFillDelay: Int,
    smsCodeKeywords: String,
    smsCodePattern: String,
    smsCodeBlockedApps: Set<String>,
    smsCodeNotifyMinutes: Int,
    smsCodeNotifyGranted: Boolean,
    smsCodeRecords: List<SmsCodeRecord>,
    onRefreshSmsCodeRecords: () -> Unit,
    onCopySmsCode: (String) -> Unit,
    onDeleteSmsCodeRecord: (Long) -> Unit,
    onClearSmsCodeRecords: () -> Unit,
    onLogLevelChange: (Int) -> Unit,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    onHideFromRecentsChange: (Boolean) -> Unit,
    onDesktopIconHiddenChange: (Boolean) -> Unit,
    onDetectClonedAppChange: (Boolean) -> Unit,
    onClonedAppUserIdChange: (Int) -> Unit,
    onMiuiIslandBypassRestrictionChange: (Boolean) -> Unit,
    onJumpNotificationModeChange: (JumpNotificationMode) -> Unit,
    onStripTrackingParamsChange: (Boolean) -> Unit,
    onUsageOrderingChange: (Boolean) -> Unit,
    onSmsCodeEnabledChange: (Boolean) -> Unit,
    onSmsCodeAutoFillChange: (Boolean) -> Unit,
    onSmsCodeClipboardChange: (Boolean) -> Unit,
    onSmsCodeIslandChange: (Boolean) -> Unit,
    onSmsCodeFillDelayChange: (Int) -> Unit,
    onSmsCodeKeywordsChange: (String) -> Unit,
    onSmsCodePatternChange: (String) -> Unit,
    onSmsCodeBlockedAppsChange: (Set<String>) -> Unit,
    onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    onRequestSmsCodeNotifyPermission: () -> Unit,
    onOpenSmsCodeGuard: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenCloudRules: () -> Unit,
    onOpenAppList: () -> Unit,
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
) {
    val logLevelOptions = logLevelOptions()
    val jumpNotificationModeOptions = jumpNotificationModeOptions()
    val clonedAppUserOptions = clonedAppUserOptions(clonedAppUsers)
    val fillDelayOptions = smsFillDelayOptions()
    val notifyMinutesOptions = smsNotifyMinutesOptions()
    val miuiIslandSupported = remember { MiuiDevice.supportsFocusNotification() }
    var showKeywordsDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showTestDialog by remember { mutableStateOf(false) }
    var showBlockedPicker by remember { mutableStateOf(false) }
    var showRecordsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card {
                // 不再分「外观 / 软件设置」两段，主题直接放进同一张卡片的最上面
                SettingsAction(
                    icon = MiuixIcons.Theme,
                    title = stringResource(R.string.theme),
                    summary = stringResource(R.string.theme_summary),
                    onClick = onOpenTheme,
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.jump_notification_mode),
                    summary = stringResource(R.string.jump_notification_mode_summary),
                    items = jumpNotificationModeOptions.map { it.label },
                    selectedIndex = jumpNotificationModeOptions.indexOfFirst { it.value == jumpNotificationMode }.coerceAtLeast(0),
                    startAction = { SettingsIcon(imageVector = MiuixIcons.Community) },
                    insideMargin = SettingsItemMargin,
                    onSelectedIndexChange = { onJumpNotificationModeChange(jumpNotificationModeOptions[it].value) },
                )
                if (jumpNotificationMode == JumpNotificationMode.MiuiIsland && clipboardMonitorMode == ClipboardMonitorMode.Shizuku) {
                    SwitchAction(
                        icon = MiuixIcons.Community,
                        title = stringResource(R.string.miui_island_bypass_restriction),
                        summary = stringResource(R.string.miui_island_bypass_restriction_summary),
                        checked = miuiIslandBypassRestriction,
                        onCheckedChange = { onMiuiIslandBypassRestrictionChange(!miuiIslandBypassRestriction) },
                    )
                }
                OverlayDropdownPreference(
                    title = stringResource(R.string.log_level),
                    summary = stringResource(R.string.log_level_summary),
                    items = logLevelOptions.map { it.label },
                    selectedIndex = logLevelOptions.indexOfFirst { it.value == logLevel }.coerceAtLeast(0),
                    startAction = { SettingsIcon(imageVector = MiuixIcons.File) },
                    insideMargin = SettingsItemMargin,
                    onSelectedIndexChange = { onLogLevelChange(logLevelOptions[it].value) },
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.ListView,
                    title = stringResource(R.string.app_list),
                    summary = stringResource(R.string.app_list_summary),
                    onClick = onOpenAppList,
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.Carrier,
                    title = stringResource(R.string.tab_cloud_rules),
                    summary = stringResource(R.string.settings_cloud_rules_summary),
                    onClick = onOpenCloudRules,
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.Search,
                    title = stringResource(R.string.settings_diagnostics),
                    summary = stringResource(R.string.settings_diagnostics_summary),
                    onClick = onOpenDiagnostics,
                )
                SwitchAction(
                    icon = MiuixIcons.Delete,
                    title = stringResource(R.string.settings_strip_tracking),
                    summary = stringResource(R.string.settings_strip_tracking_summary),
                    checked = stripTrackingParams,
                    onCheckedChange = { onStripTrackingParamsChange(!stripTrackingParams) },
                )
                SwitchAction(
                    icon = MiuixIcons.Refresh,
                    title = stringResource(R.string.settings_usage_ordering),
                    summary = stringResource(R.string.settings_usage_ordering_summary),
                    checked = usageOrdering,
                    onCheckedChange = { onUsageOrderingChange(!usageOrdering) },
                )
                SwitchAction(
                    icon = MiuixIcons.Update,
                    title = stringResource(R.string.auto_check_update),
                    summary = stringResource(R.string.auto_check_update_summary),
                    checked = autoCheckUpdate,
                    onCheckedChange = { onAutoCheckUpdateChange(!autoCheckUpdate) },
                )
                SwitchAction(
                    icon = MiuixIcons.Unpin,
                    title = stringResource(R.string.hide_from_recents),
                    summary = stringResource(R.string.hide_from_recents_summary),
                    checked = hideFromRecents,
                    onCheckedChange = { onHideFromRecentsChange(!hideFromRecents) },
                )
                SwitchAction(
                    icon = MiuixIcons.Copy,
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
                        startAction = { SettingsIcon(imageVector = MiuixIcons.Copy) },
                        insideMargin = SettingsItemMargin,
                        onSelectedIndexChange = { onClonedAppUserIdChange(clonedAppUserOptions[it].userId) },
                    )
                }
                SwitchAction(
                    icon = MiuixIcons.AppRecording,
                    title = stringResource(R.string.hide_desktop_icon),
                    summary = stringResource(R.string.hide_desktop_icon_summary),
                    checked = desktopIconHidden,
                    onCheckedChange = { onDesktopIconHiddenChange(!desktopIconHidden) },
                )
            }
        }
        item {
            Card {
                SwitchAction(
                    icon = MiuixIcons.Carrier,
                    title = stringResource(R.string.settings_sms_code),
                    summary = stringResource(R.string.settings_sms_code_summary),
                    checked = smsCodeEnabled,
                    onCheckedChange = { onSmsCodeEnabledChange(!smsCodeEnabled) },
                )
                if (smsCodeEnabled) {
                    if (!smsCodeNotifyGranted) {
                        SettingsActionWithArrow(
                            icon = MiuixIcons.Theme,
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
                        SettingsActionWithArrow(
                            icon = MiuixIcons.Unpin,
                            title = stringResource(R.string.settings_sms_code_blocked),
                            summary = if (smsCodeBlockedApps.isEmpty()) {
                                stringResource(R.string.settings_sms_code_blocked_none)
                            } else {
                                stringResource(R.string.settings_sms_code_blocked_summary, smsCodeBlockedApps.size)
                            },
                            onClick = { showBlockedPicker = true },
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
                        onClick = { showKeywordsDialog = true },
                    )
                    SettingsActionWithArrow(
                        icon = MiuixIcons.File,
                        title = stringResource(R.string.settings_sms_code_pattern),
                        summary = stringResource(R.string.settings_sms_code_pattern_summary),
                        onClick = { showPatternDialog = true },
                    )
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Search,
                        title = stringResource(R.string.settings_sms_code_test),
                        summary = stringResource(R.string.settings_sms_code_test_summary),
                        onClick = { showTestDialog = true },
                    )
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Search,
                        title = stringResource(R.string.settings_sms_code_records),
                        summary = if (smsCodeRecords.isEmpty()) {
                            stringResource(R.string.settings_sms_code_records_summary)
                        } else {
                            stringResource(R.string.sms_code_records_summary, smsCodeRecords.size)
                        },
                        onClick = {
                            onRefreshSmsCodeRecords()
                            showRecordsDialog = true
                        },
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
                        onSelectedIndexChange = {
                            onSmsCodeNotifyMinutesChange(notifyMinutesOptions[it].value)
                        },
                    )
                }
                SettingsActionWithArrow(
                    icon = MiuixIcons.Search,
                    title = stringResource(R.string.settings_sms_code_guard),
                    summary = stringResource(R.string.settings_sms_code_guard_summary),
                    onClick = onOpenSmsCodeGuard,
                )
            }
        }
    }

    SmsCodeTextDialog(
        show = showKeywordsDialog,
        title = stringResource(R.string.settings_sms_code_keywords),
        summary = stringResource(R.string.settings_sms_code_keywords_summary),
        initial = smsCodeKeywords,
        placeholder = stringResource(R.string.sms_code_keywords_hint),
        singleLine = false,
        onDismissRequest = { showKeywordsDialog = false },
        onSave = {
            onSmsCodeKeywordsChange(it)
            showKeywordsDialog = false
        },
    )
    SmsCodeTextDialog(
        show = showPatternDialog,
        title = stringResource(R.string.settings_sms_code_pattern),
        summary = stringResource(R.string.settings_sms_code_pattern_summary),
        initial = smsCodePattern,
        placeholder = stringResource(R.string.sms_code_pattern_hint),
        singleLine = true,
        onDismissRequest = { showPatternDialog = false },
        onSave = {
            onSmsCodePatternChange(it)
            showPatternDialog = false
        },
    )
    SmsCodeTestDialog(
        show = showTestDialog,
        keywords = smsCodeKeywords,
        pattern = smsCodePattern,
        onDismissRequest = { showTestDialog = false },
    )
    SmsCodeRecordsDialog(
        show = showRecordsDialog,
        records = smsCodeRecords,
        onDismissRequest = { showRecordsDialog = false },
        onCopy = onCopySmsCode,
        onDelete = onDeleteSmsCodeRecord,
        onClear = onClearSmsCodeRecords,
        onRefresh = onRefreshSmsCodeRecords,
    )
    PackagePickerDialog(
        show = showBlockedPicker,
        title = stringResource(R.string.sms_code_blocked_pick_title),
        onDismissRequest = { showBlockedPicker = false },
        onPick = { packageName ->
            // 同一个应用再点一次就是取消排除，省一个删除入口
            onSmsCodeBlockedAppsChange(
                if (smsCodeBlockedApps.contains(packageName)) {
                    smsCodeBlockedApps - packageName
                } else {
                    smsCodeBlockedApps + packageName
                },
            )
            showBlockedPicker = false
        },
    )
}

private data class LogLevelOption(val label: String, val value: Int)

private data class JumpNotificationModeOption(val label: String, val value: JumpNotificationMode)

private data class ClonedAppUserOption(val label: String, val userId: Int)

private data class FillDelayOption(val label: String, val value: Int)

private data class NotifyMinutesOption(val label: String, val value: Int)

@Composable
private fun smsFillDelayOptions() = listOf(
    FillDelayOption(stringResource(R.string.sms_fill_delay_immediate), 0),
    FillDelayOption(stringResource(R.string.sms_fill_delay_1), 500),
    FillDelayOption(stringResource(R.string.sms_fill_delay_2), 1000),
    FillDelayOption(stringResource(R.string.sms_fill_delay_3), 2000),
)

@Composable
private fun smsNotifyMinutesOptions() = listOf(
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_0), 0),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_1), 1),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_5), 5),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_10), 10),
)

@Composable
private fun logLevelOptions() = listOf(
    LogLevelOption(stringResource(R.string.log_off), Config.LOG_LEVEL_OFF),
    LogLevelOption(stringResource(R.string.log_basic), Config.LOG_LEVEL_BASIC),
    LogLevelOption(stringResource(R.string.log_debug), Config.LOG_LEVEL_DEBUG),
)

@Composable
private fun jumpNotificationModeOptions() = listOf(
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_none), JumpNotificationMode.None),
    // The three jump notification choices shown in Settings.
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_normal), JumpNotificationMode.Normal),
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_live), JumpNotificationMode.Live),
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_miui_island), JumpNotificationMode.MiuiIsland),
)

@Composable
private fun clonedAppUserOptions(users: List<AndroidUser>): List<ClonedAppUserOption> {
    return listOf(ClonedAppUserOption(stringResource(R.string.cloned_app_user_auto), Config.CLONED_APP_USER_AUTO)) +
        users.filter { it.id != 0 }.map { user ->
            val name = user.name.ifBlank { stringResource(R.string.cloned_app_user_fallback, user.id) }
            ClonedAppUserOption(stringResource(R.string.cloned_app_user_format, name, user.id), user.id)
        }
}

private val SettingsItemMargin = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
