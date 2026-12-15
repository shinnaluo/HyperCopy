package io.github.hypercopy.ui.pages.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.clipboard.monitor.RootPermission
import io.github.hypercopy.clipboard.monitor.ShizukuPermission
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.Config
import io.github.hypercopy.data.events.CodeMissSummary
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.events.summarizeMisses
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.R
import io.github.hypercopy.sms.PrivilegedClipboard
import io.github.hypercopy.ui.activities.JumpHistoryActivity
import io.github.hypercopy.ui.components.clipboardMonitorModeOptions
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.components.MonitorModeOption
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.areNotificationsEnabled
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.isBatteryUnrestricted
import io.github.hypercopy.ui.framework.jumpNotificationModeFromValue
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.openAppDetails
import io.github.hypercopy.ui.framework.openBatterySettings
import io.github.hypercopy.ui.framework.openLsposedManager
import io.github.hypercopy.ui.framework.openNotificationSettings
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatCardHeight
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.ui.framework.WideLayoutBreakpoint
import io.github.hypercopy.ui.pages.settings.jumpNotificationModeLabel
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.dp

/**
 * 首页那几张卡：整体状态、监听方式、权限要求、两个数字格。
 *
 * 页面本身只负责「读状态 → 排卡片顺序」；这些卡片各写各的，原来和页面挤在同一个
 * 文件里（742 行），页面真正的逻辑其实不到两百行。
 */
@Composable
internal fun StatusCard(active: Boolean, batteryUnrestricted: Boolean, workMode: String, enabledRuleCount: Int) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= WideLayoutBreakpoint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpacingMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainStatusCard(
                    active = active,
                    batteryUnrestricted = batteryUnrestricted,
                    modifier = Modifier.weight(1f).height(StatCardHeight),
                )
                StatCard(
                    title = stringResource(R.string.home_work_mode),
                    content = workModeLabel(workMode),
                    modifier = Modifier.weight(1f).height(StatCardHeight),
                )
                StatCard(
                    title = stringResource(R.string.home_rule_count),
                    content = stringResource(R.string.home_enabled_rule_count, enabledRuleCount),
                    modifier = Modifier.weight(1f).height(StatCardHeight),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpacingMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainStatusCard(
                    active = active,
                    batteryUnrestricted = batteryUnrestricted,
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                )
                Column(
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                    verticalArrangement = Arrangement.spacedBy(SpacingMd),
                ) {
                    StatCard(
                        title = stringResource(R.string.home_work_mode),
                        content = workModeLabel(workMode),
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        title = stringResource(R.string.home_rule_count),
                        content = stringResource(R.string.home_enabled_rule_count, enabledRuleCount),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MainStatusCard(active: Boolean, batteryUnrestricted: Boolean, modifier: Modifier = Modifier) {
    val warning = active && !batteryUnrestricted
    val dark = isSystemInDarkTheme()
    val statusColor = when {
        warning -> StatusColors.Warning
        active -> StatusColors.Success
        else -> StatusColors.Danger
    }
    // 底色直接由状态色降透明度得到：浅色下是淡彩底，深色下自动变成暗底上的微光，两边都不刺眼
    val statusBackground = statusColor.copy(alpha = if (dark) 0.20f else 0.12f)
    // 标题和副标题都走 colorScheme：以前这里写死 #101010 / #2F3A32，主题换了底色不跟着变
    val titleColor = MiuixTheme.colorScheme.onSurface
    // 深色下的警告色已经由 StatusColors 换成 #FFB340，这里不再单独兜底
    val subtitleColor = if (warning) StatusColors.Warning else MiuixTheme.colorScheme.onSurfaceVariantSummary

    Card(
        modifier = modifier,
        colors = CardDefaults.defaultColors(color = statusBackground),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.fillMaxSize().offset(34.dp, 38.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Icon(
                    modifier = Modifier.size(136.dp),
                    imageVector = MiuixIcons.Copy,
                    contentDescription = null,
                    tint = statusColor.copy(alpha = 0.78f),
                )
            }
            Column(modifier = Modifier.fillMaxSize().padding(CardInnerPadding)) {
                Text(
                    text = stringResource(if (active) R.string.status_working else R.string.status_not_active),
                    style = MiuixTheme.textStyles.title1,
                    color = titleColor,
                )
                Text(
                    text = stringResource(
                        when {
                            warning -> R.string.status_battery_abnormal
                            active -> R.string.status_module_connected
                            else -> R.string.status_module_disconnected
                        },
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = subtitleColor,
                    modifier = Modifier.padding(top = SpacingXxs),
                )
            }
        }
    }
}

@Composable
internal fun MonitorModeCard(
    options: List<MonitorModeOption>,
    selectedMode: ClipboardMonitorMode,
    permissionGranted: Boolean,
    batteryUnrestricted: Boolean,
    onModeChange: (ClipboardMonitorMode) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    val showPermissionStatus = selectedMode == ClipboardMonitorMode.Shizuku || !permissionGranted
    val showStatusRows = showPermissionStatus || !batteryUnrestricted

    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = if (showStatusRows) 14.dp else 0.dp)) {
            OverlayDropdownPreference(
                title = stringResource(R.string.clipboard_monitor_mode),
                summary = stringResource(R.string.clipboard_monitor_mode_summary),
                items = options.map { it.label },
                selectedIndex = options.indexOfFirst { it.value == selectedMode }.coerceAtLeast(0),
                insideMargin = PaddingValues(horizontal = CardInnerPadding, vertical = CardInnerPadding),
                onSelectedIndexChange = { onModeChange(options[it].value) },
            )
            if (showPermissionStatus) {
                StatusActionRow(
                    title = stringResource(if (selectedMode == ClipboardMonitorMode.Shizuku) R.string.permission_shizuku_status else R.string.permission_root_status),
                    content = stringResource(if (permissionGranted) R.string.permission_granted else R.string.permission_missing),
                    showAction = !permissionGranted,
                    actionContentDescription = stringResource(R.string.action_request_permission),
                    onActionClick = onRequestPermission,
                )
            }
            if (!batteryUnrestricted) {
                StatusActionRow(
                    title = stringResource(R.string.battery_status),
                    content = stringResource(R.string.status_battery_abnormal),
                    showAction = true,
                    actionContentDescription = stringResource(R.string.action_battery_settings),
                    onActionClick = onOpenBatterySettings,
                )
            }
        }
    }
}


@Composable
internal fun StatusActionRow(
    title: String,
    content: String,
    showAction: Boolean,
    actionContentDescription: String,
    onActionClick: () -> Unit,
) {
    // 也用 SettingsRow：以前这里手写 18dp 横距 + 5dp 竖距，文字比同卡片里的其它行右移 4dp
    SettingsRow(
        title = title,
        summary = content,
        onClick = if (showAction) onActionClick else null,
        trailing = if (!showAction) {
            null
        } else {
            {
                // 尺寸不再手写：全 App 的小图标按钮只有 SmallIconButton 这一种规格
                SmallIconButton(
                    icon = MiuixIcons.ChevronForward,
                    contentDescription = actionContentDescription,
                    onClick = onActionClick,
                    modifier = Modifier.padding(start = SpacingMd),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
        },
    )
}

@Composable
internal fun StatCard(title: String, content: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(CardInnerPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = content,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = SpacingXs),
            )
        }
    }
}

@Composable
internal fun RequirementCard(
    isShizukuMode: Boolean,
    permissionGranted: Boolean,
    batteryUnrestricted: Boolean,
    notificationsEnabled: Boolean,
    xposedService: XposedService?,
    jumpNotificationMode: JumpNotificationMode,
    showQqMailNotifyReminder: Boolean,
    showSmsPermissionReminder: Boolean,
    onRequestSmsPermission: () -> Unit,
) {
    val context = LocalContext.current
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding)) {
            if (isShizukuMode) {
                RequirementRow(
                    title = stringResource(R.string.permission_shizuku_status),
                    content = stringResource(if (permissionGranted) R.string.permission_granted else R.string.permission_missing),
                    ready = permissionGranted,
                    onClick = { openAppDetails(context) },
                )
            } else {
                val moduleDetail = lsposedVersion(xposedService)
                RequirementRow(
                    title = stringResource(R.string.requirement_module),
                    content = if (xposedService == null) {
                        stringResource(R.string.requirement_disconnected)
                    } else if (moduleDetail.isBlank()) {
                        stringResource(R.string.permission_granted)
                    } else {
                        moduleDetail
                    },
                    ready = xposedService != null,
                    onClick = { openLsposedManager(context) },
                )
                RequirementRow(
                    title = stringResource(R.string.permission_root_status),
                    content = stringResource(if (permissionGranted) R.string.permission_granted else R.string.permission_missing),
                    ready = permissionGranted,
                    onClick = { openAppDetails(context) },
                )
            }
            RequirementRow(
                title = stringResource(R.string.requirement_notification),
                content = stringResource(if (notificationsEnabled) R.string.permission_granted else R.string.permission_missing),
                ready = notificationsEnabled,
                onClick = { openNotificationSettings(context) },
            )
            // 邮箱验证码开着才有这一行：QQ 邮箱 App 的通知一关，通知监听这条主通道就断了
            if (showQqMailNotifyReminder) {
                RequirementRow(
                    title = stringResource(R.string.requirement_qq_mail_notify),
                    content = stringResource(R.string.mail_code_qq_app_notify_blocked),
                    ready = false,
                    onClick = { MailCodeAccess.openMailAppNotificationSettings(context) },
                )
            }

            // 短信验证码开着、短信权限却没授：这里给一个能点的入口，别只让用户去开关上重来一遍
            if (showSmsPermissionReminder) {
                RequirementRow(
                    title = stringResource(R.string.requirement_sms),
                    content = stringResource(R.string.requirement_tap_to_grant),
                    ready = false,
                    onClick = onRequestSmsPermission,
                )
            }

            RequirementRow(
                title = stringResource(R.string.battery_status),
                content = stringResource(
                    if (batteryUnrestricted) R.string.battery_state_ok else R.string.battery_state_limited,
                ),
                ready = batteryUnrestricted,
                onClick = { openBatterySettings(context) },
            )
            RequirementRow(
                title = stringResource(R.string.requirement_jump_notification),
                content = jumpNotificationModeLabel(jumpNotificationMode),
                ready = true,
                bottomPadding = 0.dp,
            )
        }
    }
}

@Composable
internal fun RequirementRow(
    title: String,
    content: String,
    ready: Boolean,
    bottomPadding: Dp = ListRowVerticalPadding,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 这里以前是 Box：两行文字会叠在同一个左上角，标题和状态糊成一团
        Column(modifier = Modifier.weight(1f)) {
            InfoText(
                title = title,
                content = content,
                contentColor = if (ready) StatusColors.SuccessText else StatusColors.WarningText,
            )
        }
        if (onClick != null) {
            Icon(
                modifier = Modifier.padding(start = SpacingSm).size(16.dp),
                imageVector = MiuixIcons.ChevronForward,
                contentDescription = stringResource(R.string.requirement_tap_to_grant),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    if (bottomPadding > 0.dp) Spacer(Modifier.height(bottomPadding))
}

@Composable
internal fun InfoText(
    title: String,
    content: String,
    bottomPadding: Dp = 0.dp,
    contentColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    // 走 textStyles 而不是手写 fontSize + Medium：设置页的标题是 headline1 的常规字重，
    // 这里多压一道 Medium 会让同一个字号看起来比别处更粗
    Text(
        text = title,
        style = MiuixTheme.textStyles.headline1,
        color = MiuixTheme.colorScheme.onSurface,
    )
    Text(
        text = content,
        style = MiuixTheme.textStyles.body2,
        color = contentColor,
        modifier = Modifier.padding(top = SpacingXxs, bottom = bottomPadding),
    )
}

internal fun lsposedVersion(service: XposedService?): String {
    if (service == null) return ""
    return runCatching {
        "${service.frameworkVersion} (${service.frameworkVersionCode})"
    }.getOrDefault("")
}





@Composable
internal fun workModeLabel(value: String): String = stringResource(
    if (value == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU) {
        R.string.clipboard_monitor_mode_shizuku
    } else {
        R.string.clipboard_monitor_mode_lsposed
    },
)
