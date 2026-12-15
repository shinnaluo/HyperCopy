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
    // 用 applicationContext：这两个仓库会被 remember 住，跟着 Activity 一起活到销毁就白拿一份引用
    val appContext = context.applicationContext
    val settingsRepository = remember(appContext) { SettingsRepository(appContext) }
    val ruleRepository = remember(appContext) { RuleRepository(appContext) }
    val workMode = clipboardMonitorMode.value
    val isShizukuMode = clipboardMonitorMode == ClipboardMonitorMode.Shizuku
    val monitorModeOptions = clipboardMonitorModeOptions()
    var enabledRuleCount by remember { mutableIntStateOf(0) }
    var rootGranted by remember { mutableStateOf(false) }
    var shizukuGranted by remember { mutableStateOf(ShizukuPermission.isGranted()) }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }
    var notificationsEnabled by remember { mutableStateOf(areNotificationsEnabled(context)) }
    var jumpNotificationMode by remember {
        mutableStateOf(jumpNotificationModeFromValue(settingsRepository.readJumpNotificationMode()))
    }
    // 邮箱验证码开着、但 QQ 邮箱 App 自己的通知关着时，才在权限栏里提醒一句：
    // 通知监听收不到通知就等于这条主通道断了
    var qqMailNotifyBlocked by remember { mutableStateOf(false) }
    // 短信验证码开着、RECEIVE_SMS 却没授：以前这时首页一声不响，用户只会在收不到码时
    // 去翻设置，把开关开到关闭再打开才重新弹一次系统授权框
    var smsPermissionNeeded by remember { mutableStateOf(false) }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        smsPermissionNeeded = settingsRepository.readSmsCodeEnabled() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) !=
            PackageManager.PERMISSION_GRANTED
        if (!granted) context.toastLong(R.string.permission_sms_denied)
    }
    var latestEvent by remember { mutableStateOf<EventEntry?>(null) }
    var eventCount by remember { mutableIntStateOf(0) }
    var latestCode by remember { mutableStateOf<EventEntry?>(null) }
    // 「看得到却没提取出来」的条数：验证码失败本来就是静默的，不摆在首页等于没有
    var missSummary by remember { mutableStateOf(CodeMissSummary(0, 0)) }

    fun refreshPermissionStatus(requestCurrentModePermission: Boolean) {
        // 这一批全要问系统：电池白名单、通知开关、AppOps、PackageManager、prefs。
        // 以前直接写在 ON_RESUME 观察者里跑在主线程上，回首页时正好是第一帧，规则一多能看见掉帧。
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) { readHomeStatus(context, settingsRepository) }
            batteryUnrestricted = snapshot.batteryUnrestricted
            notificationsEnabled = snapshot.notificationsEnabled
            jumpNotificationMode = snapshot.jumpNotificationMode
            qqMailNotifyBlocked = snapshot.qqMailNotifyBlocked
            smsPermissionNeeded = snapshot.smsPermissionNeeded
            latestEvent = snapshot.latestEvent
            eventCount = snapshot.eventCount
            latestCode = snapshot.latestCode
            missSummary = snapshot.missSummary
            val rules = withContext(Dispatchers.IO) { ruleRepository.readRules() }
            enabledRuleCount = rules.count { it.enabled }
            // 监控模式那两项（Shizuku / root）排在最后：它们可能弹授权框，不该挡住上面的状态先显示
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
                rootGranted = withContext(Dispatchers.IO) {
                    if (requestCurrentModePermission) RootPermission.request() else RootPermission.isGranted()
                }
            }
        }
    }

    // 首次进首页只读状态：主动去 fork 一次 su 会在用户没打算用 root 时也弹授权框。
    // 只有用户自己切了监控模式（这里已经是第二次进这个 effect）才真的请求一次。
    var monitorModeSeen by remember { mutableStateOf(false) }
    LaunchedEffect(clipboardMonitorMode) {
        val userSwitchedMode = monitorModeSeen
        monitorModeSeen = true
        refreshPermissionStatus(requestCurrentModePermission = userSwitchedMode)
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
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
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
                xposedService = xposedService,
                jumpNotificationMode = jumpNotificationMode,
                showQqMailNotifyReminder = qqMailNotifyBlocked,
                showSmsPermissionReminder = smsPermissionNeeded,
                onRequestSmsPermission = { smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS) },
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
                // 「最近一条是什么」后面直接挂上错过几条：验证码提取失败本来是静默的，
                // 不摆到首页，用户得翻进活动记录才知道自己错过了一封
                val missText = when {
                    missSummary.total <= 0 -> ""
                    missSummary.imageMiss > 0 -> stringResource(
                        R.string.home_events_miss_image,
                        missSummary.total,
                        missSummary.imageMiss,
                    )
                    else -> stringResource(R.string.home_events_miss, missSummary.total)
                }
                val newestEvent = latestEvent
                SettingsActionWithArrow(
                    icon = MiuixIcons.Link,
                    title = stringResource(R.string.events_title),
                    summary = when {
                        eventCount <= 0 -> stringResource(R.string.home_events_empty)
                        newestEvent != null -> stringResource(
                            R.string.home_events_summary,
                            AppTimeText.clock(newestEvent.at),
                            eventKindLabel(newestEvent.kind),
                        ) + missText
                        else -> stringResource(R.string.home_events_summary_count, eventCount) + missText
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
                modifier = Modifier.fillMaxWidth().padding(top = SpacingXxs, bottom = SpacingXs),
            )
        }
    }
}


private const val HOME_PAGE_URL = "https://github.com/shinnaluo/HyperCopy"
private const val ORIGINAL_PROJECT_URL = "https://github.com/1812z/HyperCopy"
private const val ORIGINAL_AUTHOR_NAME = "1812z"
private const val CURRENT_MAINTAINER_NAME = "shinnaluo"

/** 首页要显示的系统状态，一次问齐：以前散在 ON_RESUME 观察者里逐条调，全跑在主线程。 */
internal data class HomeStatus(
    val batteryUnrestricted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val jumpNotificationMode: JumpNotificationMode = JumpNotificationMode.None,
    // 没开邮箱验证码就整条不显示：用户没在用这个功能，不该被一条无关的权限提醒占据版面
    val qqMailNotifyBlocked: Boolean = false,
    // 同理，短信开关开着才提醒；没这个权限时只有 system_server 那条兜底通道，部分机型收不到码
    val smsPermissionNeeded: Boolean = false,
    val latestEvent: EventEntry? = null,
    val eventCount: Int = 0,
    val latestCode: EventEntry? = null,
    val missSummary: CodeMissSummary = CodeMissSummary(0, 0),
)

internal fun readHomeStatus(context: Context, settings: SettingsRepository): HomeStatus {
    val events = runCatching { EventLogRepository.read(context) }.getOrDefault(emptyList())
    return HomeStatus(
        batteryUnrestricted = runCatching { isBatteryUnrestricted(context) }.getOrDefault(false),
        notificationsEnabled = runCatching { areNotificationsEnabled(context) }.getOrDefault(false),
        jumpNotificationMode = jumpNotificationModeFromValue(settings.readJumpNotificationMode()),
        qqMailNotifyBlocked = settings.readMailCodeEnabled() &&
            MailCodeAccess.qqMailNotificationsBlocked(context) == true,
        smsPermissionNeeded = settings.readSmsCodeEnabled() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) !=
            PackageManager.PERMISSION_GRANTED,
        latestEvent = events.firstOrNull(),
        eventCount = events.size,
        // 「最近一条码」直接从活动记录里挑，不再另存一张表：两边各留一份，清空时要靠调用方
        // 记得同时清两处，一旦漏掉就是「记录清空了、首页还挂着一条」
        latestCode = events.firstOrNull { it.kind == EventKind.SmsCode && !it.code.isNullOrBlank() },
        missSummary = summarizeMisses(events),
    )
}
