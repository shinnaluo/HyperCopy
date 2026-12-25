package io.github.hypercopy.ui.pages.home

import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.clipboard.monitor.RootPermission
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.data.events.CodeMissSummary
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.events.summarizeMisses
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.sms.PrivilegedClipboard
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.ui.activities.JumpHistoryActivity
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.areNotificationsEnabled
import io.github.hypercopy.ui.framework.isBatteryUnrestricted
import io.github.hypercopy.ui.framework.isPermissionGranted
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun HomePage(
    modifier: Modifier = Modifier,
    xposedService: XposedService?,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    // 用 applicationContext：这两个仓库会被 remember 住，跟着 Activity 一起活到销毁就白拿一份引用
    val appContext = context.applicationContext
    val settingsRepository = remember(appContext) { SettingsRepository(appContext) }
    val ruleRepository = remember(appContext) { RuleRepository(appContext) }
    var enabledRuleCount by remember { mutableIntStateOf(0) }
    var rootGranted by remember { mutableStateOf(false) }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }
    var notificationsEnabled by remember { mutableStateOf(areNotificationsEnabled(context)) }
    // 应用级开关开着、但真会用到的那条渠道被单独关掉时记下它，首页要把名字说出来
    var blockedChannel by remember { mutableStateOf<String?>(null) }
    var jumpNotificationMode by remember {
        mutableStateOf(settingsRepository.readJumpNotificationModeSetting())
    }
    // 邮箱验证码开着、但 QQ 邮箱 App 自己的通知关着时，才在权限栏里提醒一句：
    // 通知监听收不到通知就等于这条主通道断了
    var qqMailNotifyBlocked by remember { mutableStateOf(false) }
    var mailAuthFailed by remember { mutableStateOf(false) }
    // 短信验证码开着、RECEIVE_SMS 却没授：以前这时首页一声不响，用户只会在收不到码时
    // 去翻设置，把开关开到关闭再打开才重新弹一次系统授权框
    var smsPermissionNeeded by remember { mutableStateOf(false) }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        smsPermissionNeeded = settingsRepository.readSmsCodeEnabled() &&
            !isPermissionGranted(context, Manifest.permission.RECEIVE_SMS)
        if (!granted) context.toastLong(R.string.permission_sms_denied)
    }
    var latestEvent by remember { mutableStateOf<EventEntry?>(null) }
    var eventCount by remember { mutableIntStateOf(0) }
    var latestCode by remember { mutableStateOf<EventEntry?>(null) }
    // 「看得到却没提取出来」的条数：验证码失败本来就是静默的，不摆在首页等于没有
    var missSummary by remember { mutableStateOf(CodeMissSummary(0, 0)) }
    var showReferenceProjects by remember { mutableStateOf(false) }

    fun refreshPermissionStatus(requestCurrentModePermission: Boolean) {
        // 这一批全要问系统：电池白名单、通知开关、AppOps、PackageManager、prefs。
        // 以前直接写在 ON_RESUME 观察者里跑在主线程上，回首页时正好是第一帧，规则一多能看见掉帧。
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) { readHomeStatus(context, settingsRepository) }
            batteryUnrestricted = snapshot.batteryUnrestricted
            notificationsEnabled = snapshot.notificationsEnabled
            blockedChannel = snapshot.blockedNotificationChannel
            jumpNotificationMode = snapshot.jumpNotificationMode
            qqMailNotifyBlocked = snapshot.qqMailNotifyBlocked
            mailAuthFailed = snapshot.mailAuthFailed
            smsPermissionNeeded = snapshot.smsPermissionNeeded
            latestEvent = snapshot.latestEvent
            eventCount = snapshot.eventCount
            latestCode = snapshot.latestCode
            missSummary = snapshot.missSummary
            val rules = withContext(Dispatchers.IO) { ruleRepository.readRules() }
            enabledRuleCount = rules.count { it.enabled }
            // root 授权排在最后：它可能弹授权框，不该挡住上面的状态先显示
            rootGranted = withContext(Dispatchers.IO) {
                if (requestCurrentModePermission) RootPermission.request() else RootPermission.isGranted()
            }
        }
    }

    // 进首页只读状态：主动去 fork 一次 su 会在用户没打算用 root 时也弹授权框。
    // 真要请求时由用户点权限行上的按钮触发（[refreshPermissionStatus] 的 requestCurrentModePermission）。
    LaunchedEffect(Unit) {
        refreshPermissionStatus(requestCurrentModePermission = false)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermissionStatus(requestCurrentModePermission = false)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionGranted = rootGranted
    // 「授权 + 模块连着」才算工作中：读到的文本、写回剪贴板、发起跳转都要 system 进程里的
    // hook 去做，模块没启用时一行权限写得再绿也白搭。
    val moduleConnected = xposedService != null
    val active = isMonitorActive(permissionGranted, moduleConnected)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            StatusCard(
                active = active,
                moduleConnected = moduleConnected,
                batteryUnrestricted = batteryUnrestricted,
                enabledRuleCount = enabledRuleCount,
            )
        }
        item {
            RequirementCard(
                permissionGranted = permissionGranted,
                batteryUnrestricted = batteryUnrestricted,
                notificationsEnabled = notificationsEnabled,
                blockedNotificationChannelName = blockedChannel?.let { AppNotificationChannels.nameRes(it) },
                xposedService = xposedService,
                jumpNotificationMode = jumpNotificationMode,
                showQqMailNotifyReminder = qqMailNotifyBlocked,
                showMailAuthReminder = mailAuthFailed,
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
                    icon = MiuixIcons.Notes,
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
                // 参考项目不止一两个，直接铺在首页会把下面几屏全占掉，收进一张表里点开看
                SettingsActionWithArrow(
                    icon = MiuixIcons.Community,
                    title = stringResource(R.string.reference_projects),
                    summary = stringResource(R.string.reference_projects_summary, REFERENCE_PROJECTS.size),
                    onClick = { showReferenceProjects = true },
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

    if (showReferenceProjects) {
        ReferenceProjectsDialog(
            onDismiss = { showReferenceProjects = false },
            onOpen = { url ->
                showReferenceProjects = false
                uriHandler.openUri(url)
            },
        )
    }
}


private const val HOME_PAGE_URL = "https://github.com/shinnaluo/HyperCopy"
private const val ORIGINAL_PROJECT_URL = "https://github.com/1812z/HyperCopy"
private const val ORIGINAL_AUTHOR_NAME = "1812z"
private const val CURRENT_MAINTAINER_NAME = "shinnaluo"

/**
 * 参考项目：这几轮对照过的开源实现。
 *
 * 放在「原作者项目」下面而不是散在 README 里——真正影响这个模块做法的东西（链接中转还原、
 * 关键词包、链接接管思路）多半来自这些项目，用户想知道「这个功能学谁的」时抬手就能看到。
 * 名字与仓库 slug 分开存：slug 直接显示在副标题里，点一行跳过去不用再猜是不是同名仓库。
 */
private class ReferenceProject(
    val name: String,
    val slug: String,
    val summaryRes: Int,
    val url: String,
)

private val REFERENCE_PROJECTS = listOf(
    ReferenceProject(
        name = "Tarnhelm",
        slug = "lz233/Tarnhelm",
        summaryRes = R.string.reference_tarnhelm,
        url = "https://github.com/lz233/Tarnhelm",
    ),
    ReferenceProject(
        name = "LinkSheet",
        slug = "LinkSheet/LinkSheet",
        summaryRes = R.string.reference_linksheet,
        url = "https://github.com/LinkSheet/LinkSheet",
    ),
    ReferenceProject(
        name = "TaplusExtension",
        slug = "buffcow/TaplusExtension",
        summaryRes = R.string.reference_taplus,
        url = "https://github.com/buffcow/TaplusExtension",
    ),
    ReferenceProject(
        name = "TaplusBridge",
        slug = "shirasakihimechan/TaplusBridge",
        summaryRes = R.string.reference_taplus_bridge,
        url = "https://github.com/shirasakihimechan/TaplusBridge",
    ),
    ReferenceProject(
        name = "TaplusBridge",
        slug = "yudigaga/TaplusBridge",
        summaryRes = R.string.reference_taplus_bridge,
        url = "https://github.com/yudigaga/TaplusBridge",
    ),
    ReferenceProject(
        name = "exlinkdev",
        slug = "SoL01St/exlinkdev",
        summaryRes = R.string.reference_exlink,
        url = "https://github.com/SoL01St/exlinkdev",
    ),
    ReferenceProject(
        name = "GhostShare",
        slug = "BS1388/GhostShare",
        summaryRes = R.string.reference_ghostshare,
        url = "https://github.com/BS1388/GhostShare",
    ),
    ReferenceProject(
        name = "SmsForwarder",
        slug = "pppscn/SmsForwarder",
        summaryRes = R.string.reference_smsforwarder,
        url = "https://github.com/pppscn/SmsForwarder",
    ),
    ReferenceProject(
        name = "KeiOS",
        slug = "hosizoraru/KeiOS",
        summaryRes = R.string.reference_keios,
        url = "https://github.com/hosizoraru/KeiOS",
    ),
    ReferenceProject(
        name = "HyperPortal",
        slug = "Leaf-tk/HyperPortal",
        summaryRes = R.string.reference_hyperportal,
        url = "https://github.com/Leaf-tk/HyperPortal",
    ),
    ReferenceProject(
        name = "信驿 Relay",
        slug = "xinyi-relay",
        summaryRes = R.string.reference_xinyi,
        url = "https://gitlab.com/magisk3171/xinyi-relay",
    ),
)

/** 参考项目表：一行一个，点开即跳 GitHub / GitLab。 */
@Composable
private fun ReferenceProjectsDialog(onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    WindowDialog(
        title = stringResource(R.string.reference_projects_title),
        summary = stringResource(R.string.reference_projects_note),
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = DialogListMaxHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            REFERENCE_PROJECTS.forEach { project ->
                SettingsRow(
                    title = project.name,
                    summary = stringResource(project.summaryRes) + " · " + project.slug,
                    onClick = { onOpen(project.url) },
                    trailing = { SettingsArrow() },
                )
            }
        }
    }
}

/** 首页要显示的系统状态，一次问齐：以前散在 ON_RESUME 观察者里逐条调，全跑在主线程。 */
internal data class HomeStatus(
    val batteryUnrestricted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    // 应用级开关之外还要看渠道：关掉的那一条发不出去，但总开关仍显示「已授权」
    val blockedNotificationChannel: String? = null,
    val jumpNotificationMode: JumpNotificationMode = JumpNotificationMode.None,
    // 没开邮箱验证码就整条不显示：用户没在用这个功能，不该被一条无关的权限提醒占据版面
    val qqMailNotifyBlocked: Boolean = false,
    // 授权码失效时后台一直在失败，而原来的告知手段只有一条通知；通知被关就等于没人知道
    val mailAuthFailed: Boolean = false,
    // 同理，短信开关开着才提醒；没这个权限时只有 system_server 那条兜底通道，部分机型收不到码
    val smsPermissionNeeded: Boolean = false,
    val latestEvent: EventEntry? = null,
    val eventCount: Int = 0,
    val latestCode: EventEntry? = null,
    val missSummary: CodeMissSummary = CodeMissSummary(0, 0),
)

internal fun readHomeStatus(context: Context, settings: SettingsRepository): HomeStatus {
    val events = runCatching { EventLogRepository.read(context) }.getOrDefault(emptyList())
    val jumpNotificationMode = settings.readJumpNotificationModeSetting()
    // 两个总开关在这里各读一次：下面要用好几处，每处再读一遍 prefs 只是多几次取值
    val smsCodeEnabled = settings.readSmsCodeEnabled()
    val mailCodeEnabled = settings.readMailCodeEnabled()
    // 只有真的会发通知的那几条渠道才值得查：提醒方式选「不提醒」时，跳转渠道的
    // 死活与用户无关，不该在首页报警
    val inUseChannels = inUseNotificationChannels(
        jumpChannelId = AppNotificationChannels.idForJumpMode(jumpNotificationMode),
        smsCodeEnabled = smsCodeEnabled,
        mailCodeEnabled = mailCodeEnabled,
    )
    return HomeStatus(
        batteryUnrestricted = runCatching { isBatteryUnrestricted(context) }.getOrDefault(false),
        notificationsEnabled = runCatching { areNotificationsEnabled(context) }.getOrDefault(false),
        blockedNotificationChannel = firstBlockedNotificationChannel(context, inUseChannels),
        jumpNotificationMode = jumpNotificationMode,
        qqMailNotifyBlocked = mailCodeEnabled &&
            MailCodeAccess.qqMailNotificationsBlocked(context) == true,
        mailAuthFailed = shouldShowMailAuthReminder(
            mailCodeEnabled,
            runCatching { settings.readMailStatus() }.getOrDefault(Config.MAIL_STATUS_NONE),
        ),
        smsPermissionNeeded = smsCodeEnabled &&
            !isPermissionGranted(context, Manifest.permission.RECEIVE_SMS),
        latestEvent = events.firstOrNull(),
        eventCount = events.size,
        // 「最近一条码」直接从活动记录里挑，不再另存一张表：两边各留一份，清空时要靠调用方
        // 记得同时清两处，一旦漏掉就是「记录清空了、首页还挂着一条」
        latestCode = events.firstOrNull { it.kind == EventKind.SmsCode && !it.code.isNullOrBlank() },
        missSummary = summarizeMisses(events),
    )
}
