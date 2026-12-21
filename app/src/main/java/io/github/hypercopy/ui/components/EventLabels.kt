package io.github.hypercopy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.StatusColors

/** 活动记录里每种结果的中文名。集中在这里，别在页面里各写一份 when。 */
@Composable
fun eventKindLabel(kind: EventKind): String = stringResource(
    when (kind) {
        EventKind.Matched -> R.string.event_matched
        EventKind.NoMatch -> R.string.event_no_match
        EventKind.Skipped -> R.string.event_skipped
        EventKind.Timeout -> R.string.event_timeout
        EventKind.LaunchFailed -> R.string.event_launch_failed
        EventKind.MonitorRestarted -> R.string.event_monitor_restarted
        EventKind.MonitorStopped -> R.string.event_monitor_stopped
        EventKind.PermissionLost -> R.string.event_permission_lost
        EventKind.Failed -> R.string.event_failed
        EventKind.SmsCode -> R.string.event_sms_code
        EventKind.Sms -> R.string.event_sms_message
        EventKind.Block -> R.string.event_sms_blocked
        EventKind.Notice -> R.string.event_notice
    },
)

@Composable
fun eventKindColor(kind: EventKind): Color = when (kind) {
    EventKind.Matched -> StatusColors.Success
    EventKind.NoMatch -> StatusColors.Warning
    EventKind.Skipped -> StatusColors.Warning
    EventKind.Timeout -> StatusColors.Warning
    EventKind.LaunchFailed -> StatusColors.Danger
    EventKind.MonitorRestarted -> StatusColors.Warning
    EventKind.MonitorStopped -> StatusColors.Danger
    EventKind.PermissionLost -> StatusColors.Danger
    EventKind.Failed -> StatusColors.Danger
    EventKind.SmsCode -> StatusColors.Success
    EventKind.Sms -> StatusColors.Neutral
    EventKind.Block -> StatusColors.Danger
    EventKind.Notice -> StatusColors.Neutral
}
