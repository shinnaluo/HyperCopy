package io.github.hypercopy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.ClipboardMonitorMode

/** 监控模式的一个可选项：显示名 + 枚举值。 */
data class MonitorModeOption(val label: String, val value: ClipboardMonitorMode)

/**
 * 监控模式的选项表，全 App 只此一份。
 *
 * 首页的切换卡和设置页的同名条目改的是同一个设置值，选项曾经在两个文件里各写一遍，
 * 加第三种模式就得记得改两处，漏一处就是两个页面能选的东西不一样。
 */
@Composable
fun clipboardMonitorModeOptions(): List<MonitorModeOption> = listOf(
    MonitorModeOption(stringResource(R.string.clipboard_monitor_mode_lsposed), ClipboardMonitorMode.LSPosed),
    MonitorModeOption(stringResource(R.string.clipboard_monitor_mode_shizuku), ClipboardMonitorMode.Shizuku),
)