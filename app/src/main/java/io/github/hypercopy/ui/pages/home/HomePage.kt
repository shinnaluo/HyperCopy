package io.github.hypercopy.ui.pages.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.monitor.RootPermission
import io.github.hypercopy.clipboard.monitor.ShizukuPermission
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.sms.PrivilegedClipboard
import io.github.hypercopy.ui.activities.JumpHistoryActivity
import io.github.hypercopy.ui.components.MonitorModeOption
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.clipboardMonitorModeOptions
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.isBatteryUnrestricted
import io.github.hypercopy.ui.framework.areNotificationsEnabled
import io.github.hypercopy.ui.framework.overlayGranted
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomePage(
    modifier: Modifier = Modifier,
    xposedService: XposedService?,
    clipboardMonitorMode: ClipboardMonitorMode,
    onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context) }
    val ruleRepository = remember { RuleRepository(context) }
    val workMode = clipboardMonitorMode.value
    val isShizukuMode = clipboardMonitorMode == ClipboardMonitorMode.Shizuku
    val monitorModeOptions = clipboardMonitorModeOptions()
    var enabledRuleCount by remember { mutableIntStateOf(0) }
    var rootGranted by remember { mutableStateOf(false) }
    var shizukuGranted by remember { mutableStateOf(ShizukuPermission.isGranted()) }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }
    var notificationsEnabled by remember { mutableStateOf(areNotificationsEnabled(context)) }
    var overlayAllowed by remember { mutableStateOf(overlayGranted(context)) }
    var jumpNotificationMode by remember { mutableStateOf(settingsRepository.readJumpNotificationMode()) }
    var latestEvent by remember { mutableStateOf<EventEntry?>(null) }
    var eventCount by remember { mutableIntStateOf(0) }
    var latestCode by remember { mutableStateOf<EventEntry?>(null) }

    fun refreshPermissionStatus(requestCurrentModePermission: Boolean) {
        batteryUnrestricted = isBatteryUnrestricted(context)
        notificationsEnabled = areNotificationsEnabled(context)
        overlayAllowed = overlayGranted(context)
        jumpNotificationMode = settingsRepository.readJumpNotificationMode()
        val events = EventLogRepository.read(context)
        latestEvent = events.firstOrNull()
        eventCount = events.size
        // 「最近一条码」直接从活动记录里挑，不再另存一张表：两边各留一份，清空时要靠调用方
        // 记得同时清两处，一旦漏掉就是「记录清空了、首页还挂着一条」
        latestCode = events.firstOrNull { it.kind == EventKind.SmsCode && !it.code.isNullOrBlank() }
        coroutineScope.launch {
            val rules = withContext(Dispatchers.IO) { ruleRepository.readRules() }
            enabledRuleCount = rules.count { it.enabled }
        }
        if (isShizukuMode) {
            ShizukuPermission.waitForAvailable { available ->
                if (!available) {
                    shizukuGranted = false
                } else if (requestCurrentModePermission) {
                    ShizukuPermission.requestIfNeeded { granted -> shizukuGranted = granted }
                } else {
                    shizukuGranted = ShizukuPermission.isGranted()
                }
            }
        } else {
            coroutineScope.launch {
                rootGranted = withContext(Dispatchers.IO) {
                    if (requestCurrentModePermission) RootPermission.request() else RootPermission.isGranted()
                }
            }
        }
    }

    LaunchedEffect(clipboardMonitorMode) {
        refreshPermissionStatus(requestCurrentModePermission = true)
    }

    DisposableEffect(lifecycleOwner, clipboardMonitorMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermissionStatus(requestCurrentModePermission = false)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionGranted = if (isShizukuMode) shizukuGranted else rootGranted
    val active = if (isShizukuMode) shizukuGranted else xposedService != null && rootGranted

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            StatusCard(
                active = active,
                batteryUnrestricted = batteryUnrestricted,
                workMode = workMode,
                enabledRuleCount = enabledRuleCount,
            )
        }
        item {
            MonitorModeCard(
                options = monitorModeOptions,
                selectedMode = clipboardMonitorMode,
                permissionGranted = permissionGranted,
                batteryUnrestricted = batteryUnrestricted,
                onModeChange = onClipboardMonitorModeChange,
                onRequestPermission = { refreshPermissionStatus(requestCurrentModePermission = true) },
                onOpenBatterySettings = { openBatterySettings(context) },
            )
        }
        item {
            RequirementCard(
                isShizukuMode = isShizukuMode,
                permissionGranted = permissionGranted,
                batteryUnrestricted = batteryUnrestricted,
                notificationsEnabled = notificationsEnabled,
                overlayAllowed = overlayAllowed,
                xposedService = xposedService,
                jumpNotificationMode = jumpNotificationMode,
            )
        }
        // 最近一条码和活动记录指向同一份历史，合成一张卡：上面点一下复制，下面进列表
        item {
            Card {
                latestCode?.let { record ->
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Copy,
                        title = stringResource(R.string.home_latest_code),
                        summary = if (record.detail.isNotBlank()) {
                            stringResource(
                                R.string.home_latest_code_summary,
                                record.detail,
                                record.code.orEmpty(),
                            )
                        } else {
                            stringResource(
                                R.string.home_latest_code_summary_time,
                                AppTimeText.clock(record.at),
                            )
                        },
                        onClick = {
                            val copied = PrivilegedClipboard.copyLocally(context, record.code.orEmpty())
                            context.toast(if (copied) R.string.home_latest_code_copied else R.string.clipboard_copy_failed)
                        },
                    )
                }
                SettingsActionWithArrow(
                    icon = MiuixIcons.Link,
                    title = stringResource(R.string.events_title),
                    summary = when {
                        eventCount <= 0 -> stringResource(R.string.home_events_empty)
                        latestEvent != null -> stringResource(
                            R.string.home_events_summary,
                            AppTimeText.clock(latestEvent!!.at),
                            eventKindLabel(latestEvent!!.kind),
                        )
                        else -> stringResource(R.string.home_events_summary_count, eventCount)
                    },
                    onClick = { context.startActivity(Intent(context, JumpHistoryActivity::class.java)) },
                )
            }
        }
        item {
            Card {
                SettingsActionWithArrow(
                    icon = MiuixIcons.Link,
                    title = stringResource(R.string.open_home_page),
                    summary = stringResource(R.string.open_home_page_summary),
                    onClick = { uriHandler.openUri(HOME_PAGE_URL) },
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.Community,
                    title = stringResource(R.string.original_author_project),
                    summary = stringResource(R.string.original_author_project_summary),
                    onClick = { uriHandler.openUri(ORIGINAL_PROJECT_URL) },
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.home_credits, ORIGINAL_AUTHOR_NAME, CURRENT_MAINTAINER_NAME),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun StatusCard(active: Boolean, batteryUnrestricted: Boolean, workMode: String, enabledRuleCount: Int) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainStatusCard(
                    active = active,
                    batteryUnrestricted = batteryUnrestricted,
                    modifier = Modifier.weight(1f).height(112.dp),
                )
                StatCard(
                    title = stringResource(R.string.home_work_mode),
                    content = workModeLabel(workMode),
                    modifier = Modifier.weight(1f).height(112.dp),
                )
                StatCard(
                    title = stringResource(R.string.home_rule_count),
                    content = stringResource(R.string.home_enabled_rule_count, enabledRuleCount),
                    modifier = Modifier.weight(1f).height(112.dp),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainStatusCard(
                    active = active,
                    batteryUnrestricted = batteryUnrestricted,
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                )
                Column(
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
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
private fun MainStatusCard(active: Boolean, batteryUnrestricted: Boolean, modifier: Modifier = Modifier) {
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
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun MonitorModeCard(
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
private fun StatusActionRow(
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
                    modifier = Modifier.padding(start = 12.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
        },
    )
}

@Composable
private fun StatCard(title: String, content: String, modifier: Modifier = Modifier) {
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
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun RequirementCard(
    isShizukuMode: Boolean,
    permissionGranted: Boolean,
    batteryUnrestricted: Boolean,
    notificationsEnabled: Boolean,
    overlayAllowed: Boolean,
    xposedService: XposedService?,
    jumpNotificationMode: String,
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
            // 悬浮窗只影响提示悬浮层，没有它也能用，所以放在通知下面、点一下直达授权页
            RequirementRow(
                title = stringResource(R.string.requirement_overlay),
                content = stringResource(if (overlayAllowed) R.string.permission_granted else R.string.permission_missing),
                ready = overlayAllowed,
                onClick = { openOverlaySettings(context) },
            )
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
private fun RequirementRow(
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
                modifier = Modifier.padding(start = 8.dp).size(16.dp),
                imageVector = MiuixIcons.ChevronForward,
                contentDescription = stringResource(R.string.requirement_tap_to_grant),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    if (bottomPadding > 0.dp) Spacer(Modifier.height(bottomPadding))
}

@Composable
private fun InfoText(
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
        modifier = Modifier.padding(top = 2.dp, bottom = bottomPadding),
    )
}

private fun lsposedVersion(service: XposedService?): String {
    if (service == null) return ""
    return runCatching {
        "${service.frameworkVersion} (${service.frameworkVersionCode})"
    }.getOrDefault("")
}

@Composable
private fun jumpNotificationModeLabel(mode: String): String = stringResource(
    when (mode) {
        Config.JUMP_NOTIFICATION_MODE_NORMAL -> R.string.jump_notification_mode_normal
        Config.JUMP_NOTIFICATION_MODE_LIVE -> R.string.jump_notification_mode_live
        Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND -> R.string.jump_notification_mode_miui_island
        else -> R.string.jump_notification_mode_none
    },
)


private fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** 悬浮窗授权页没有统一入口，部分 ROM 不认 ACTION_MANAGE_OVERLAY_PERMISSION，退回应用详情。 */
private fun openOverlaySettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    for (intent in intents) {
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }.onFailure { throwable ->
            if (throwable !is ActivityNotFoundException) return@onFailure
        }
    }
}

/** 三件套里最容易卡住的是「模块没在作用域里」，所以这一行直接跳到 LSPosed 管理器。 */
private fun openLsposedManager(context: Context) {
    val launcher = context.packageManager.getLaunchIntentForPackage("org.lsposed.manager")
    if (launcher == null) {
        openAppDetails(context)
        return
    }
    runCatching { context.startActivity(launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { openAppDetails(context) }
}

private fun openBatterySettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in intents) {
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }.onFailure { throwable ->
            if (throwable !is ActivityNotFoundException) return@onFailure
        }
    }
}



@Composable
private fun workModeLabel(value: String): String = stringResource(
    if (value == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU) {
        R.string.clipboard_monitor_mode_shizuku
    } else {
        R.string.clipboard_monitor_mode_lsposed
    },
)

private const val HOME_PAGE_URL = "https://github.com/shinnaluo/HyperCopy"
private const val ORIGINAL_PROJECT_URL = "https://github.com/1812z/HyperCopy"
private const val ORIGINAL_AUTHOR_NAME = "1812z"
private const val CURRENT_MAINTAINER_NAME = "shinnaluo"