package io.github.hypercopy.ui.pages.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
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
internal fun smsCharDelayOptions() = listOf(
    FillDelayOption(stringResource(R.string.sms_char_delay_0), 0),
    FillDelayOption(stringResource(R.string.sms_char_delay_50), 50),
    FillDelayOption(stringResource(R.string.sms_char_delay_100), 100),
    FillDelayOption(stringResource(R.string.sms_char_delay_150), 150),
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

/**
 * 跳转提醒方式的可选项。
 *
 * 超级岛只在 MIUI / HyperOS 上真能上岛，别的系统会把参数整段忽略、只剩一条普通通知。
 * 所以不支持时这个选项直接不出现——和验证码岛那条开关一个口径（那里也是按机型隐藏）。
 * [jumpNotificationModeLabel] 仍走全量列表，避免历史存下的值在界面上说成「不提醒」。
 */
@Composable
internal fun jumpNotificationModeOptions(islandSupported: Boolean = true) = listOfNotNull(
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_none), JumpNotificationMode.None),
    // The three jump notification choices shown in Settings.
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_normal), JumpNotificationMode.Normal),
    JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_live), JumpNotificationMode.Live),
    if (islandSupported) {
        JumpNotificationModeOption(stringResource(R.string.jump_notification_mode_miui_island), JumpNotificationMode.MiuiIsland)
    } else {
        null
    },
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

/**
 * 分身用户在下拉/菜单里的文案。
 *
 * 空名只写「用户 5」：以前先取 fallback 再套 `%1$s（%2$d）`，于是显示成「用户 5（user 5）」，
 * 名字和 id 各出现两遍。名字非空才带括号里的 id——同名的两个分身靠它区分。
 *
 * 设置页下拉和规则页的用户菜单原来各拼一套，只有后者改过；收成一份，两处不会再走岔。
 *
 * 主用户（id 0）单列一条：`readUsers()` 一定会把它带进列表，落进下面那条格式化规则就成了
 * 「机主（0）」；`pm list users` 没吐 0 号时名字是空的，更会显示成「用户 0」。跳转侧
 * （`userActionTitle`）和候选页对同一个用户一律叫「主用户」，这里跟上，别一个用户两种叫法。
 */
internal fun clonedAppUserLabel(context: Context, user: AndroidUser): String = when {
    user.id == 0 -> context.getString(R.string.action_jump_main_user)
    user.name.isBlank() -> context.getString(R.string.cloned_app_user_fallback, user.id)
    else -> context.getString(R.string.cloned_app_user_format, user.name, user.id)
}

@Composable
internal fun clonedAppUserOptions(users: List<AndroidUser>): List<ClonedAppUserOption> {
    val context = LocalContext.current
    return listOf(ClonedAppUserOption(stringResource(R.string.cloned_app_user_auto), Config.CLONED_APP_USER_AUTO)) +
        users.filter { it.id != 0 }.map { user ->
            ClonedAppUserOption(clonedAppUserLabel(context, user), user.id)
        }
}
