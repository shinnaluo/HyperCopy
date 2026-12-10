package io.github.hypercopy.ui.pages.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.JumpNotificationMode
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.ui.components.SettingsAction
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsIcon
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
    smsCodeFillMode: String,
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
    onSmsCodeFillModeChange: (String) -> Unit,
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
                    SwitchAction(
                        icon = MiuixIcons.Copy,
                        title = stringResource(R.string.settings_sms_code_clipboard),
                        summary = stringResource(R.string.settings_sms_code_clipboard_summary),
                        checked = smsCodeClipboard,
                        onCheckedChange = { onSmsCodeClipboardChange(!smsCodeClipboard) },
                    )
                    SwitchAction(
                        icon = MiuixIcons.Edit,
                        title = stringResource(R.string.settings_sms_code_auto_fill),
                        summary = stringResource(R.string.settings_sms_code_auto_fill_summary),
                        checked = smsCodeAutoFill,
                        onCheckedChange = { onSmsCodeAutoFillChange(!smsCodeAutoFill) },
                    )
                    if (smsCodeAutoFill) {
                        val fillModes = smsFillModeOptions()
                        OverlayDropdownPreference(
                            title = stringResource(R.string.settings_sms_code_fill_mode),
                            summary = stringResource(R.string.settings_sms_code_fill_mode_summary),
                            items = fillModes.map { it.label },
                            selectedIndex = fillModes.indexOfFirst { it.value == smsCodeFillMode }.coerceAtLeast(0),
                            startAction = { SettingsIcon(imageVector = MiuixIcons.Tune) },
                            insideMargin = SettingsItemMargin,
                            onSelectedIndexChange = { onSmsCodeFillModeChange(fillModes[it].value) },
                        )
                    }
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
}

private data class LogLevelOption(val label: String, val value: Int)

private data class SmsFillModeOption(val label: String, val value: String)

private data class JumpNotificationModeOption(val label: String, val value: JumpNotificationMode)

private data class ClonedAppUserOption(val label: String, val userId: Int)

@Composable
private fun logLevelOptions() = listOf(
    LogLevelOption(stringResource(R.string.log_off), Config.LOG_LEVEL_OFF),
    LogLevelOption(stringResource(R.string.log_basic), Config.LOG_LEVEL_BASIC),
    LogLevelOption(stringResource(R.string.log_debug), Config.LOG_LEVEL_DEBUG),
)

@Composable
private fun smsFillModeOptions() = listOf(
    SmsFillModeOption(stringResource(R.string.sms_fill_mode_type), Config.SMS_CODE_FILL_TYPE),
    SmsFillModeOption(stringResource(R.string.sms_fill_mode_paste), Config.SMS_CODE_FILL_PASTE),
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
