package io.github.hypercopy.ui.pages.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.monitor.RootPermission
import io.github.hypercopy.clipboard.monitor.ShizukuPermission
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.activities.JumpHistoryActivity
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsItemMargin
import io.github.hypercopy.ui.components.StatusRow
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.StatusColors
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.AppRecording
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 首页收敛成三张卡：运行状态、环境检查、更多入口。
 *
 * 权限与省电只在「环境检查」里出现一次，不再和状态卡各说一遍。
 */
@Composable
fun HomePage(
    modifier: Modifier = Modifier,
    xposedService: XposedService?,
    clipboardMonitorMode: ClipboardMonitorMode,
    onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    onOpenRules: () -> Unit = {},
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context) }
    val systemInfo = remember { homeSystemInfo(context) }
    val ruleRepository = remember { RuleRepository(context) }
    val isShizukuMode = clipboardMonitorMode == ClipboardMonitorMode.Shizuku
    val monitorModeOptions = clipboardMonitorModeOptions()
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    var enabledRuleCount by remember { mutableIntStateOf(0) }
    var rootGranted by remember { mutableStateOf(false) }
    var shizukuGranted by remember { mutableStateOf(ShizukuPermission.isGranted()) }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }
    var notificationsEnabled by remember { mutableStateOf(areNotificationsEnabled(context)) }
    var jumpNotificationMode by remember { mutableStateOf(settingsRepository.readJumpNotificationMode()) }
    var latestEvent by remember { mutableStateOf<EventEntry?>(null) }
    var eventCount by remember { mutableIntStateOf(0) }

    fun refreshStatus(requestCurrentModePermission: Boolean) {
        batteryUnrestricted = isBatteryUnrestricted(context)
        notificationsEnabled = areNotificationsEnabled(context)
        jumpNotificationMode = settingsRepository.readJumpNotificationMode()
        val events = EventLogRepository.read(context)
        latestEvent = events.firstOrNull()
        eventCount = events.size
        coroutineScope.launch {
            enabledRuleCount = withContext(Dispatchers.IO) {
                ruleRepository.readRules().count { it.enabled }
            }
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
        refreshStatus(requestCurrentModePermission = true)
    }

    DisposableEffect(lifecycleOwner, clipboardMonitorMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshStatus(requestCurrentModePermission = false)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionGranted = if (isShizukuMode) shizukuGranted else rootGranted
    val active = if (isShizukuMode) shizukuGranted else xposedService != null && rootGranted
    val stateColor = when {
        !active -> StatusColors.Danger
        !batteryUnrestricted -> StatusColors.Warning
        else -> StatusColors.Success
    }
    val stateTitle = stringResource(if (active) R.string.status_working else R.string.status_not_active)
    val stateSummary = stringResource(
        when {
            !active -> R.string.status_module_disconnected
            !batteryUnrestricted -> R.string.status_battery_abnormal
            isShizukuMode -> R.string.status_monitor_connected
            else -> R.string.status_module_connected
        },
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = CardInnerPadding, top = 16.dp, end = CardInnerPadding, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(stateColor),
                        )
                        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(
                                text = stateTitle,
                                style = MiuixTheme.textStyles.title2,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stateSummary,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    OverlayDropdownPreference(
                        title = stringResource(R.string.clipboard_monitor_mode),
                        summary = stringResource(R.string.clipboard_monitor_mode_summary),
                        items = monitorModeOptions.map { it.label },
                        selectedIndex = monitorModeOptions.indexOfFirst { it.value == clipboardMonitorMode }.coerceAtLeast(0),
                        insideMargin = SettingsItemMargin,
                        onSelectedIndexChange = { onClipboardMonitorModeChange(monitorModeOptions[it].value) },
                    )
                    SettingsActionWithArrow(
                        icon = MiuixIcons.AppRecording,
                        title = stringResource(R.string.home_open_rules),
                        summary = stringResource(R.string.home_open_rules_summary, enabledRuleCount),
                        onClick = onOpenRules,
                    )
                }
            }
        }

        item {
            Card {
                if (isShizukuMode) {
                    PermissionRow(
                        title = stringResource(R.string.permission_shizuku_status),
                        granted = permissionGranted,
                        onRequest = { refreshStatus(requestCurrentModePermission = true) },
                    )
                } else {
                    StatusRow(
                        title = stringResource(R.string.requirement_module),
                        summary = "",
                        statusText = lsposedVersion(xposedService).ifBlank {
                            stringResource(
                                if (xposedService == null) R.string.requirement_disconnected else R.string.requirement_connected,
                            )
                        },
                        statusColor = if (xposedService != null) StatusColors.Success else StatusColors.Warning,
                        icon = MiuixIcons.Community,
                    )
                    PermissionRow(
                        title = stringResource(R.string.permission_root_status),
                        granted = permissionGranted,
                        onRequest = { refreshStatus(requestCurrentModePermission = true) },
                    )
                }
                StatusRow(
                    title = stringResource(R.string.battery_status),
                    summary = stringResource(
                        if (batteryUnrestricted) R.string.requirement_battery_summary_ok else R.string.requirement_battery_summary_limited,
                    ),
                    statusText = stringResource(
                        if (batteryUnrestricted) R.string.battery_state_ok else R.string.battery_state_limited,
                    ),
                    statusColor = if (batteryUnrestricted) StatusColors.Success else StatusColors.Warning,
                    icon = MiuixIcons.Link,
                    onClick = if (batteryUnrestricted) null else ({ openBatterySettings(context) }),
                )
                StatusRow(
                    title = stringResource(R.string.requirement_notification),
                    summary = "",
                    statusText = stringResource(
                        if (notificationsEnabled) R.string.permission_granted else R.string.permission_missing,
                    ),
                    statusColor = if (notificationsEnabled) StatusColors.Success else StatusColors.Warning,
                    icon = MiuixIcons.Community,
                )
                StatusRow(
                    title = stringResource(R.string.requirement_jump_notification),
                    summary = "",
                    statusText = jumpNotificationModeLabel(jumpNotificationMode),
                    icon = MiuixIcons.Community,
                )
                StatusRow(
                    title = stringResource(R.string.info_app_version),
                    summary = "",
                    statusText = systemInfo.appVersion,
                    icon = MiuixIcons.AppRecording,
                )
            }
        }

        item {
            Card {
                SettingsActionWithArrow(
                    icon = MiuixIcons.Link,
                    title = stringResource(R.string.home_events),
                    summary = when {
                        eventCount <= 0 -> stringResource(R.string.home_events_empty)
                        latestEvent != null -> stringResource(
                            R.string.home_events_summary,
                            timeFormatter.format(Date(latestEvent!!.at)),
                            eventKindLabel(latestEvent!!.kind),
                        )
                        else -> stringResource(R.string.home_events_summary_count, eventCount)
                    },
                    onClick = { context.startActivity(Intent(context, JumpHistoryActivity::class.java)) },
                )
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
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onRequest: () -> Unit) {
    StatusRow(
        title = title,
        summary = if (granted) "" else stringResource(R.string.requirement_tap_to_grant),
        statusText = stringResource(if (granted) R.string.permission_granted else R.string.permission_missing),
        statusColor = if (granted) StatusColors.Success else StatusColors.Warning,
        icon = MiuixIcons.Community,
        onClick = if (granted) null else onRequest,
    )
}

private data class HomeSystemInfo(
    val appVersion: String,
)

private fun homeSystemInfo(context: Context): HomeSystemInfo {
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    val versionName = packageInfo.versionName ?: "unknown"
    return HomeSystemInfo(appVersion = "$versionName ($versionCode)")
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

private fun areNotificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context.applicationContext).areNotificationsEnabled()

private fun isBatteryUnrestricted(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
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

private data class ClipboardMonitorModeOption(val label: String, val value: ClipboardMonitorMode)

@Composable
private fun clipboardMonitorModeOptions() = listOf(
    ClipboardMonitorModeOption(stringResource(R.string.clipboard_monitor_mode_lsposed), ClipboardMonitorMode.LSPosed),
    ClipboardMonitorModeOption(stringResource(R.string.clipboard_monitor_mode_shizuku), ClipboardMonitorMode.Shizuku),
)

private const val HOME_PAGE_URL = "https://github.com/shinnaluo/HyperCopy"
private const val ORIGINAL_PROJECT_URL = "https://github.com/1812z/HyperCopy"
private const val ORIGINAL_AUTHOR_NAME = "1812z"
private const val CURRENT_MAINTAINER_NAME = "shinnaluo"