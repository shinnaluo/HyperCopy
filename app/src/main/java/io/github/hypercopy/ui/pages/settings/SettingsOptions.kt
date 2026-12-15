package io.github.hypercopy.ui.pages.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.data.systemlink.AndroidUser

/** 设置页各个下拉框的选项。列表本身没有状态，放在这里比塞在页面里更好找。 */
internal data class LogLevelOption(val label: String, val value: Int)

internal data class JumpNotificationModeOption(val label: String, val value: JumpNotificationMode)

internal data class ClonedAppUserOption(val label: String, val userId: Int)

internal data class FillDelayOption(val label: String, val value: Int)

internal data class NotifyMinutesOption(val label: String, val value: Int)

@Composable
internal fun smsFillDelayOptions() = listOf(
    FillDelayOption(stringResource(R.string.sms_fill_delay_immediate), 0),
    FillDelayOption(stringResource(R.string.sms_fill_delay_1), 500),
    FillDelayOption(stringResource(R.string.sms_fill_delay_2), 1000),
    FillDelayOption(stringResource(R.string.sms_fill_delay_3), 2000),
)

@Composable
internal fun smsNotifyMinutesOptions() = listOf(
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_0), 0),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_1), 1),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_5), 5),
    NotifyMinutesOption(stringResource(R.string.sms_notify_minutes_10), 10),
)

@Composable
internal fun logLevelOptions() = listOf(
    LogLevelOption(stringResource(R.string.action_close), Config.LOG_LEVEL_OFF),
    LogLevelOption(stringResource(R.string.log_basic), Config.LOG_LEVEL_BASIC),
    LogLevelOption(stringResource(R.string.log_debug), Config.LOG_LEVEL_DEBUG),
)

@Composable
internal fun jumpNotificationModeOptions() = listOf(
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_none), JumpNotificationMode.None),
    // The three jump notification choices shown in Settings.
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_normal), JumpNotificationMode.Normal),
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_live), JumpNotificationMode.Live),
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_miui_island), JumpNotificationMode.MiuiIsland),
)

/**
 * 跳转通知模式的显示文案。
 *
 * 首页权限卡也要显示当前模式，以前那边自带一份 `when (String)`，设置页下拉另有一张表，
 * 加一个模式就得改两处、漏一处就出现「设置页叫 A、首页叫 B」。现在两边共用这张表。
 */
@Composable
internal fun jumpNotificationModeLabel(mode: JumpNotificationMode): String =
    jumpNotificationModeOptions().firstOrNull { it.value == mode }?.label
        ?: stringResource(R.string.jump_notification_mode_none)

@Composable
internal fun clonedAppUserOptions(users: List<AndroidUser>): List<ClonedAppUserOption> {
    return listOf(ClonedAppUserOption(stringResource(R.string.cloned_app_user_auto), Config.CLONED_APP_USER_AUTO)) +
        users.filter { it.id != 0 }.map { user ->
            val name = user.name.ifBlank { stringResource(R.string.cloned_app_user_fallback, user.id) }
            ClonedAppUserOption(stringResource(R.string.cloned_app_user_format, name, user.id), user.id)
        }
}

internal const val ABOUT_PROJECT_URL = "https://github.com/shinnaluo/HyperCopy"