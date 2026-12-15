package io.github.hypercopy.ui.framework

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.App
import io.github.hypercopy.clipboard.monitor.ClipboardMonitorController
import io.github.hypercopy.Config
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.data.update.UpdateCheckResult
import io.github.hypercopy.data.update.UpdateRepository
import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.R
import io.github.hypercopy.ui.activities.AppListActivity
import io.github.hypercopy.ui.activities.MailCodeActivity
import io.github.hypercopy.ui.activities.RuleDiagnosticsActivity
import io.github.hypercopy.ui.activities.ThemeSettingsActivity
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.ui.pages.home.HomePage
import io.github.hypercopy.ui.pages.rules.RulesPage
import io.github.hypercopy.ui.pages.settings.SettingsPage
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.extended.AppRecording
import top.yukonga.miuix.kmp.icon.extended.Backup
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.Import
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Tab(val icon: androidx.compose.ui.graphics.vector.ImageVector, val labelRes: Int) {
    Home(MiuixIcons.Backup, R.string.tab_home),
    // 云规则不是独立 Tab 了，改成规则页里的一个分区（分类胶囊里的「云规则」）
    Rules(MiuixIcons.AppRecording, R.string.tab_rules),
    Settings(MiuixIcons.Settings, R.string.tab_settings),
}

/** 底部 Dock 的三个高频入口。 */
private val DockTabs = listOf(Tab.Home, Tab.Rules, Tab.Settings)

@Composable
fun AppScreen(
    colorMode: AppColorMode = AppColorMode.System,
    onColorModeChange: (AppColorMode) -> Unit = {},
    /** 外部（分享 / 打开 json 文件）送进来的规则文本；消费后由 onSharedImportConsumed 清空。 */
    sharedImportText: String = "",
    onSharedImportConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val updateRepository = remember { UpdateRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}
    // 短信权限只是兜底通道：不授予也能靠 system_server 那条路工作，所以回调里不做任何回滚；
// 但还是提示一句，免得用户以为开关已经生效
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (!granted) context.toastLong(R.string.permission_sms_denied) }
    val shizukuNotificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        ClipboardMonitorController.startForCurrentMode(context.applicationContext)
    }
    val tabs = remember { Tab.entries.toList() }
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(Tab.Home) }
    var xposedService by remember { mutableStateOf(App.xposedService) }
    var logLevel by remember { mutableIntStateOf(settingsRepository.readLogLevel()) }
    var autoCheckUpdate by remember { mutableStateOf(settingsRepository.readAutoCheckUpdate()) }
    var hideFromRecents by remember { mutableStateOf(settingsRepository.readHideFromRecents()) }
    var desktopIconHidden by remember { mutableStateOf(settingsRepository.readDesktopIconHidden()) }
    var detectClonedApp by remember { mutableStateOf(settingsRepository.readDetectClonedApp()) }
    var clonedAppUserId by remember { mutableIntStateOf(settingsRepository.readClonedAppUserId()) }
    var clonedAppUsers by remember { mutableStateOf<List<AndroidUser>>(emptyList()) }
    var miuiIslandBypassRestriction by remember { mutableStateOf(settingsRepository.readMiuiIslandBypassRestriction()) }
    var clipboardMonitorMode by remember {
        mutableStateOf(clipboardMonitorModeFromValue(settingsRepository.readClipboardMonitorMode()))
    }
    var jumpNotificationMode by remember {
        mutableStateOf(jumpNotificationModeFromValue(settingsRepository.readJumpNotificationMode()))
    }
    var stripTrackingParams by remember { mutableStateOf(settingsRepository.readStripTrackingParams()) }
    var usageOrdering by remember { mutableStateOf(settingsRepository.readUsageOrdering()) }
    var smsCodeEnabled by remember { mutableStateOf(settingsRepository.readSmsCodeEnabled()) }
    var smsCodeAutoFill by remember { mutableStateOf(settingsRepository.readSmsCodeAutoFill()) }
    var smsCodeClipboard by remember { mutableStateOf(settingsRepository.readSmsCodeClipboard()) }
    var smsCodeIsland by remember { mutableStateOf(settingsRepository.readSmsCodeIsland()) }
    var smsCodeFillDelay by remember { mutableStateOf(settingsRepository.readSmsCodeFillDelay()) }
    var smsCodeKeywords by remember { mutableStateOf(settingsRepository.readSmsCodeKeywords()) }
    var smsCodePattern by remember { mutableStateOf(settingsRepository.readSmsCodePattern()) }
    var smsCodeBlockedApps by remember { mutableStateOf(settingsRepository.readSmsCodeBlockedApps()) }
    var smsCodeNotifyMinutes by remember { mutableStateOf(settingsRepository.readSmsCodeNotifyMinutes()) }
    var updateDialog by remember { mutableStateOf<UpdateDialogState?>(null) }
    // 通知被关掉时，验证码通知（连同「填入」按钮）根本不会出现，得在设置页里显式提示
    var smsCodeNotifyGranted by remember { mutableStateOf(smsCodeNotifyAllowed(context)) }
    // 邮箱验证码的总开关：详情页自己读授权状态和进度，这里只留列表上的那个开关
    var mailCodeEnabled by remember { mutableStateOf(settingsRepository.readMailCodeEnabled()) }
    /** 库被整包导入改过之后加一，规则页据此重读；不需要重建 Activity。 */
    var dataVersion by remember { mutableIntStateOf(0) }

    // 从分享面板或文件管理器把 json 送进来时，直接落到规则页，别让用户自己找入口
    LaunchedEffect(sharedImportText) {
        if (sharedImportText.isBlank()) return@LaunchedEffect
        val rulesIndex = tabs.indexOf(Tab.Rules)
        if (rulesIndex >= 0 && pagerState.currentPage != rulesIndex) {
            pagerState.animateScrollToPage(rulesIndex)
        }
        selectedTab = Tab.Rules
    }

    /**
     * 把这一屏的开关状态按磁盘上的值整体重读一遍。
     *
     * 导入备份、恢复默认都只写 SharedPreferences，而页面上的开关是各自 `remember` 的；
     * 以前的做法是 `recreate()`，代价是被弹回首页、导入前的位置全丢。这里就地重读，
     * 再让仓库把桌面图标/日志级别/监听服务这些副作用重放一次。
     */
    fun reloadSettings() {
        logLevel = settingsRepository.readLogLevel()
        autoCheckUpdate = settingsRepository.readAutoCheckUpdate()
        hideFromRecents = settingsRepository.readHideFromRecents()
        desktopIconHidden = settingsRepository.readDesktopIconHidden()
        detectClonedApp = settingsRepository.readDetectClonedApp()
        clonedAppUserId = settingsRepository.readClonedAppUserId()
        miuiIslandBypassRestriction = settingsRepository.readMiuiIslandBypassRestriction()
        clipboardMonitorMode = clipboardMonitorModeFromValue(settingsRepository.readClipboardMonitorMode())
        jumpNotificationMode = jumpNotificationModeFromValue(settingsRepository.readJumpNotificationMode())
        stripTrackingParams = settingsRepository.readStripTrackingParams()
        usageOrdering = settingsRepository.readUsageOrdering()
        smsCodeEnabled = settingsRepository.readSmsCodeEnabled()
        smsCodeAutoFill = settingsRepository.readSmsCodeAutoFill()
        smsCodeClipboard = settingsRepository.readSmsCodeClipboard()
        smsCodeIsland = settingsRepository.readSmsCodeIsland()
        smsCodeFillDelay = settingsRepository.readSmsCodeFillDelay()
        smsCodeKeywords = settingsRepository.readSmsCodeKeywords()
        smsCodePattern = settingsRepository.readSmsCodePattern()
        smsCodeBlockedApps = settingsRepository.readSmsCodeBlockedApps()
        smsCodeNotifyMinutes = settingsRepository.readSmsCodeNotifyMinutes()
        mailCodeEnabled = settingsRepository.readMailCodeEnabled()
        settingsRepository.applyDerivedSettings()
        dataVersion++
    }

    DisposableEffect(Unit) {
        val listener: (XposedService?) -> Unit = { service -> xposedService = service }
        App.addServiceListener(listener)
        onDispose { App.removeServiceListener(listener) }
    }

    // 从系统设置里回来时刷新一次：用户可能刚在那边把通知打开或关掉
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                smsCodeNotifyGranted = smsCodeNotifyAllowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val smsNotifyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { smsCodeNotifyGranted = smsCodeNotifyAllowed(context) }

    LaunchedEffect(pagerState.settledPage) {
        selectedTab = tabs[pagerState.settledPage]
    }

    LaunchedEffect(Unit) {
        if (autoCheckUpdate) {
            val result = withContext(Dispatchers.IO) { updateRepository.checkLatestRelease() }
            if (result is UpdateCheckResult.HasUpdate) {
                updateDialog = UpdateDialogState(
                    title = context.getString(R.string.update_new_version),
                    message = context.getString(
                        R.string.update_current_latest_version,
                        result.currentVersion,
                        result.release.version,
                    ),
                    url = result.release.url,
                    showOpenButton = true,
                )
            }
        }
    }

    LaunchedEffect(clipboardMonitorMode) {
        clonedAppUsers = withContext(Dispatchers.IO) { systemLinkRepository.readUsers() }
        if (clonedAppUserId != Config.CLONED_APP_USER_AUTO && clonedAppUsers.none { it.id == clonedAppUserId && it.id != 0 }) {
            clonedAppUserId = Config.CLONED_APP_USER_AUTO
            settingsRepository.persistClonedAppUserId(clonedAppUserId)
        }
    }

    val backgroundColor = appBackground(colorMode)

    // 剪贴板监听模式首页和设置页都能改，切换逻辑只留这一份
    val applyClipboardMonitorMode: (ClipboardMonitorMode) -> Unit = { mode ->
        clipboardMonitorMode = mode
        settingsRepository.persistClipboardMonitorMode(mode.value)
        if (mode == ClipboardMonitorMode.Shizuku &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            shizukuNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ClipboardMonitorController.onModeChanged(context.applicationContext, mode.value)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.navigationBars,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
                .padding(paddingValues),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (tabs[page]) {
                    Tab.Home -> {
                        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = stringResource(R.string.tab_home),
                                    largeTitle = stringResource(R.string.tab_home),
                                    scrollBehavior = scrollBehavior,
                                )
                            },
                            contentWindowInsets = WindowInsets.statusBars,
                        ) { pagePadding ->
                            HomePage(
                                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                                xposedService = xposedService,
                                clipboardMonitorMode = clipboardMonitorMode,
                                onClipboardMonitorModeChange = applyClipboardMonitorMode,
                                topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
                                bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
                            )
                        }
                    }

                    Tab.Rules -> {
                        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
                        var showImportDialog by remember { mutableStateOf(false) }
                                            // 外部送进来的规则文本：弹出导入框，内容直接进输入框，用户只要点导入
                        LaunchedEffect(sharedImportText) {
                            if (sharedImportText.isNotBlank()) showImportDialog = true
                        }
                        var showRulesMenu by remember { mutableStateOf(false) }
                        var ruleSortMode by remember { mutableStateOf(false) }
                        var ruleEditMode by remember { mutableStateOf(false) }
                        var ruleActionsAvailable by remember { mutableStateOf(false) }
                        // 新建规则改成从「更多」里进：原来那枚悬浮 + 会压在列表行的开关上
                        var addRuleRequest by remember { mutableIntStateOf(0) }
                        // 清空规则库：和新建一样只发信号，确认框与写盘都在规则页里
                        var clearAllRulesRequest by remember { mutableIntStateOf(0) }
                        var clearDisabledRulesRequest by remember { mutableIntStateOf(0) }
                        // 清空/清理前会留一份快照，有快照时才在「更多」里露出「恢复上次清空」
                        var restoreClearedRulesRequest by remember { mutableIntStateOf(0) }
                        var clearSnapshotAvailable by remember { mutableStateOf(false) }
                        var systemLinkUserId by remember { mutableStateOf(settingsRepository.readSystemLinkUserId()) }
                        // 云规则已经是规则页里的一个分区：状态留在这里，只给顶栏菜单用
                        var cloudActive by remember { mutableStateOf(false) }
                        var showCloudMenu by remember { mutableStateOf(false) }
                        var showCloudSourcePopup by remember { mutableStateOf(false) }
                        var cloudShowInstalledOnly by remember { mutableStateOf(false) }
                        var cloudSource by remember { mutableStateOf(settingsRepository.readCloudSource()) }
                        var cloudRefreshTrigger by remember { mutableIntStateOf(0) }
                        var cloudDownloadInstalledTrigger by remember { mutableIntStateOf(0) }
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = stringResource(R.string.tab_rules),
                                    largeTitle = stringResource(R.string.tab_rules),
                                    scrollBehavior = scrollBehavior,
                                    actions = {
                                        if (cloudActive) {
                                            // 云端分区只有刷新 + 一个来源/筛选菜单，不再套一层规则菜单
                                            IconButton(onClick = { cloudRefreshTrigger++ }) {
                                                Icon(
                                                    imageVector = MiuixIcons.Refresh,
                                                    contentDescription = stringResource(R.string.action_refresh),
                                                )
                                            }
                                            Box {
                                                IconButton(onClick = { showCloudMenu = true }) {
                                                    Icon(
                                                        imageVector = MiuixIcons.ListView,
                                                        contentDescription = stringResource(R.string.cloud_menu_options),
                                                    )
                                                }
                                                OverlayCascadingListPopup(
                                                    show = showCloudMenu,
                                                    entries = listOf(
                                                        DropdownEntry(
                                                            items = listOf(
                                                                DropdownItem(
                                                                    text = stringResource(R.string.cloud_menu_show_installed_only),
                                                                    selected = cloudShowInstalledOnly,
                                                                    onClick = {
                                                                        showCloudMenu = false
                                                                        cloudShowInstalledOnly = !cloudShowInstalledOnly
                                                                    },
                                                                ),
                                                                DropdownItem(
                                                                    text = stringResource(R.string.cloud_menu_download_installed),
                                                                    onClick = {
                                                                        showCloudMenu = false
                                                                        cloudDownloadInstalledTrigger++
                                                                    },
                                                                ),
                                                                DropdownItem(
                                                                    text = stringResource(R.string.cloud_menu_switch_source),
                                                                    onClick = {
                                                                        showCloudMenu = false
                                                                        showCloudSourcePopup = true
                                                                    },
                                                                ),
                                                            ),
                                                        ),
                                                    ),
                                                    onDismissRequest = { showCloudMenu = false },
                                                )
                                                OverlayCascadingListPopup(
                                                    show = showCloudSourcePopup,
                                                    entries = listOf(
                                                        DropdownEntry(
                                                            items = listOf(
                                                                DropdownItem(
                                                                    text = stringResource(R.string.cloud_source_accelerated),
                                                                    selected = cloudSource == Config.CLOUD_SOURCE_ACCELERATED,
                                                                    onClick = {
                                                                        showCloudSourcePopup = false
                                                                        settingsRepository.persistCloudSource(Config.CLOUD_SOURCE_ACCELERATED)
                                                                        cloudSource = Config.CLOUD_SOURCE_ACCELERATED
                                                                    },
                                                                ),
                                                                DropdownItem(
                                                                    text = stringResource(R.string.cloud_source_github),
                                                                    selected = cloudSource == Config.CLOUD_SOURCE_GITHUB,
                                                                    onClick = {
                                                                        showCloudSourcePopup = false
                                                                        settingsRepository.persistCloudSource(Config.CLOUD_SOURCE_GITHUB)
                                                                        cloudSource = Config.CLOUD_SOURCE_GITHUB
                                                                    },
                                                                ),
                                                            ),
                                                        ),
                                                    ),
                                                    onDismissRequest = { showCloudSourcePopup = false },
                                                )
                                            }
                                        } else if (ruleActionsAvailable) {
                                            // 顶栏只留「编辑」和一个「更多」：排序/分享/导入都是低频动作，
                                            // 四个图标并排会把「规则」大标题挤成配角
                                            IconButton(onClick = {
                                                ruleSortMode = false
                                                ruleEditMode = true
                                            }) {
                                                Icon(
                                                    imageVector = MiuixIcons.Edit,
                                                    contentDescription = stringResource(R.string.action_edit_rules),
                                                )
                                            }
                                            Box {
                                                IconButton(onClick = { showRulesMenu = true }) {
                                                    Icon(
                                                        imageVector = MiuixIcons.Tune,
                                                        contentDescription = stringResource(R.string.action_more),
                                                    )
                                                }
                                                OverlayCascadingListPopup(
                                                    show = showRulesMenu,
                                                    entries = listOf(
                                                        DropdownEntry(
                                                            // 恢复入口按需出现，这里收集可能为 null 的项再滤掉
                                                            items = listOfNotNull(
                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_add_rule),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        addRuleRequest++
                                                                    },
                                                                ),
                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_sort_rule),
                                                                    selected = ruleSortMode,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        ruleEditMode = false
                                                                        ruleSortMode = true
                                                                    },
                                                                ),

                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_import_rule),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        showImportDialog = true
                                                                    },
                                                                ),
                                                                // 规则一多，逐条删或先全选再删都费劲，给一个「一条不留」的出口
                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_clear_rules),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        clearAllRulesRequest++
                                                                    },
                                                                ),
                                                                // 更常用的是「停用的那批不想留了」，单独给一项，删完启用的一条不少
                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_clear_disabled_rules),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        clearDisabledRulesRequest++
                                                                    },
                                                                ),
                                                                // 清空是不可逆动作，误点后至少还能从这份快照把整库捞回来；没有快照就不占位
                                                                if (clearSnapshotAvailable) DropdownItem(
                                                                    text = stringResource(R.string.action_restore_cleared_rules),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        restoreClearedRulesRequest++
                                                                    },
                                                                ) else null,
                                                                // 诊断页原来只挂在设置里，用户排查「为什么不跳」时在规则页翻规则，
                                                                // 顺手从这里直接进去，比退出去找设置少两步
                                                                DropdownItem(
                                                                    text = stringResource(R.string.action_rule_diagnostics),
                                                                    selected = false,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        context.startActivity(
                                                                            Intent(context, RuleDiagnosticsActivity::class.java),
                                                                        )
                                                                    },
                                                                ),
                                                            ),
                                                        ),
                                                    ),
                                                    onDismissRequest = { showRulesMenu = false },
                                                )
                                            }
                                        }
                                        if (!ruleActionsAvailable && !cloudActive) {
                                            Box {
                                                IconButton(onClick = { showRulesMenu = true }) {
                                                    Icon(
                                                        imageVector = MiuixIcons.ListView,
                                                        contentDescription = stringResource(R.string.rule_system_user_menu),
                                                    )
                                                }
                                                OverlayCascadingListPopup(
                                                    show = showRulesMenu,
                                                    entries = listOf(
                                                        DropdownEntry(
                                                            items = clonedAppUsers.map { user ->
                                                                DropdownItem(
                                                                    text = user.name.ifBlank { context.getString(R.string.cloned_app_user_fallback, user.id) } + " user ${user.id}",
                                                                    selected = systemLinkUserId == user.id,
                                                                    onClick = {
                                                                        showRulesMenu = false
                                                                        systemLinkUserId = user.id
                                                                        settingsRepository.persistSystemLinkUserId(user.id)
                                                                    },
                                                                )
                                                            },
                                                        ),
                                                    ),
                                                    onDismissRequest = { showRulesMenu = false },
                                                )
                                            }
                                        }
                                        // 导出统一收到设置页的「导出」里，这里只留导入：系统页要靠导入建规则
                                        if (!ruleActionsAvailable && !cloudActive) {
                                            IconButton(onClick = { showImportDialog = true }) {
                                                Icon(
                                                    imageVector = MiuixIcons.Import,
                                                    contentDescription = stringResource(R.string.action_import_rule),
                                                )
                                            }
                                        }
                                    },
                                )
                            },
                            contentWindowInsets = WindowInsets.statusBars,
                        ) { pagePadding ->
                            RulesPage(
                                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                                showImportDialog = showImportDialog,
                                onDismissImportDialog = {
                                    showImportDialog = false
                                    onSharedImportConsumed()
                                },
                                initialImportText = sharedImportText,

                                sortMode = ruleSortMode,
                                onSortModeChange = { ruleSortMode = it },
                                editMode = ruleEditMode,
                                onEditModeChange = { ruleEditMode = it },
                                onRuleActionsAvailableChange = { ruleActionsAvailable = it },
                                addRuleRequest = addRuleRequest,
                                clearAllRulesRequest = clearAllRulesRequest,
                                clearDisabledRulesRequest = clearDisabledRulesRequest,
                                restoreClearedRulesRequest = restoreClearedRulesRequest,
                                onClearSnapshotAvailableChange = { clearSnapshotAvailable = it },
                                topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
                                bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
                                systemLinkUserId = systemLinkUserId,
                                refreshKey = dataVersion,
                                cloudSource = cloudSource,
                                cloudRefreshTrigger = cloudRefreshTrigger,
                                cloudDownloadInstalledTrigger = cloudDownloadInstalledTrigger,
                                cloudShowInstalledOnly = cloudShowInstalledOnly,
                                onCloudActiveChange = { cloudActive = it },
                            )
                        }
                    }

                    Tab.Settings -> {
                        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = stringResource(R.string.tab_settings),
                                    largeTitle = stringResource(R.string.tab_settings),
                                    scrollBehavior = scrollBehavior,
                                )
                            },
                            contentWindowInsets = WindowInsets.statusBars,
                        ) { pagePadding ->
                            SettingsPage(
                                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                                logLevel = logLevel,
                                autoCheckUpdate = autoCheckUpdate,
                                hideFromRecents = hideFromRecents,
                                desktopIconHidden = desktopIconHidden,
                                detectClonedApp = detectClonedApp,
                                clonedAppUserId = clonedAppUserId,
                                clonedAppUsers = clonedAppUsers,
                                miuiIslandBypassRestriction = miuiIslandBypassRestriction,
                                clipboardMonitorMode = clipboardMonitorMode,
                                onClipboardMonitorModeChange = applyClipboardMonitorMode,
                                jumpNotificationMode = jumpNotificationMode,
                                stripTrackingParams = stripTrackingParams,
                                usageOrdering = usageOrdering,
                                smsCodeEnabled = smsCodeEnabled,
                                smsCodeAutoFill = smsCodeAutoFill,
                                smsCodeClipboard = smsCodeClipboard,
                                smsCodeIsland = smsCodeIsland,
                                smsCodeFillDelay = smsCodeFillDelay,
                                smsCodeKeywords = smsCodeKeywords,
                                smsCodePattern = smsCodePattern,
                                smsCodeBlockedApps = smsCodeBlockedApps,
                                smsCodeNotifyMinutes = smsCodeNotifyMinutes,
                                smsCodeNotifyGranted = smsCodeNotifyGranted,
                                mailCodeEnabled = mailCodeEnabled,
                                onLogLevelChange = {
                                    logLevel = it
                                    settingsRepository.persistLogLevel(it)
                                },
                                onAutoCheckUpdateChange = {
                                    autoCheckUpdate = it
                                    settingsRepository.persistAutoCheckUpdate(it)
                                },
                                onHideFromRecentsChange = {
                                    hideFromRecents = it
                                    settingsRepository.persistHideFromRecents(it)
                                    context.findMainActivity()?.updateRecentsVisibility(it)
                                },
                                onDesktopIconHiddenChange = {
                                    desktopIconHidden = it
                                    settingsRepository.persistDesktopIconHidden(it)
                                },
                                onDetectClonedAppChange = {
                                    detectClonedApp = it
                                    settingsRepository.persistDetectClonedApp(it)
                                },
                                onClonedAppUserIdChange = {
                                    clonedAppUserId = it
                                    settingsRepository.persistClonedAppUserId(it)
                                },
                                onMiuiIslandBypassRestrictionChange = {
                                    miuiIslandBypassRestriction = it
                                    settingsRepository.persistMiuiIslandBypassRestriction(it)
                                },
                                onJumpNotificationModeChange = {
                                    jumpNotificationMode = it
                                    settingsRepository.persistJumpNotificationMode(it.value)
                                    if (it != JumpNotificationMode.None && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onOpenTheme = { context.startActivity(Intent(context, ThemeSettingsActivity::class.java)) },
                                onStripTrackingParamsChange = {
                                    stripTrackingParams = it
                                    settingsRepository.persistStripTrackingParams(it)
                                },
                                onUsageOrderingChange = {
                                    usageOrdering = it
                                    settingsRepository.persistUsageOrdering(it)
                                },
                                onSmsCodeEnabledChange = { enabled ->
                                    smsCodeEnabled = enabled
                                    settingsRepository.persistSmsCodeEnabled(enabled)
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    if (enabled) smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                },
                                onSmsCodeAutoFillChange = {
                                    smsCodeAutoFill = it
                                    settingsRepository.persistSmsCodeAutoFill(it)
                                },
                                onSmsCodeClipboardChange = {
                                    smsCodeClipboard = it
                                    settingsRepository.persistSmsCodeClipboard(it)
                                },
                                onSmsCodeIslandChange = {
                                    smsCodeIsland = it
                                    settingsRepository.persistSmsCodeIsland(it)
                                },
                                onSmsCodeFillDelayChange = {
                                    smsCodeFillDelay = it
                                    settingsRepository.persistSmsCodeFillDelay(it)
                                },
                                onSmsCodeKeywordsChange = {
                                    smsCodeKeywords = it
                                    settingsRepository.persistSmsCodeKeywords(it)
                                },
                                onSmsCodePatternChange = {
                                    smsCodePattern = it
                                    settingsRepository.persistSmsCodePattern(it)
                                },
                                onSmsCodeBlockedAppsChange = {
                                    smsCodeBlockedApps = it
                                    settingsRepository.persistSmsCodeBlockedApps(it)
                                },
                                onSmsCodeNotifyMinutesChange = {
                                    smsCodeNotifyMinutes = it
                                    settingsRepository.persistSmsCodeNotifyMinutes(it)
                                },
                                onRequestSmsCodeNotifyPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS,
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        smsNotifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        // 权限有了但还是不弹，说明是被系统设置里关掉的，只能跳过去手动开
                                        openNotificationSettings(context)
                                    }
                                },
                                onMailCodeEnabledChange = { enabled ->
                                    mailCodeEnabled = enabled
                                    settingsRepository.persistMailCodeEnabled(enabled)
                                    // 关掉就把闹钟撤了；打开时顺带把退避清零，立刻按最勤的节奏排一轮
                                    if (enabled) {
                                        MailCodePoller.resetBackoff(context.applicationContext)
                                    } else {
                                        MailCodePoller.schedule(context.applicationContext)
                                    }
                                },
                                onOpenMailCode = {
                                    context.startActivity(Intent(context, MailCodeActivity::class.java))
                                },
                                onOpenSmsCodeGuard = { openSmsCodeGuard(context) },
                                onOpenDiagnostics = {
                                    context.startActivity(Intent(context, RuleDiagnosticsActivity::class.java))
                                },
                                onOpenAppList = { context.startActivity(Intent(context, AppListActivity::class.java)) },
                                onSettingsImported = { reloadSettings() },
                                topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
                                bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
                            )
                        }
                    }
                }
            }

            FloatingDock(
                tabs = DockTabs,
                selectedTab = selectedTab,
                onTabClick = { tab ->
                    selectedTab = tab
                    coroutineScope.launch { pagerState.animateScrollToPage(tabs.indexOf(tab)) }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            updateDialog?.let { dialog ->
                OverlayDialog(
                    title = dialog.title,
                    summary = dialog.message,
                    show = true,
                    onDismissRequest = { updateDialog = null },
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            text = stringResource(R.string.action_close),
                            onClick = { updateDialog = null },
                            modifier = Modifier.weight(1f),
                        )

                        if (dialog.showOpenButton && dialog.url != null) {
                            Spacer(Modifier.width(20.dp))
                            TextButton(
                                text = stringResource(R.string.action_open),
                                onClick = {
                                    updateDialog = null
                                    uriHandler.openUri(dialog.url)
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Context.findMainActivity(): MainActivity? = generateSequence(this) {
    (it as? ContextWrapper)?.baseContext
}.filterIsInstance<MainActivity>().firstOrNull()

private data class UpdateDialogState(
    val title: String,
    val message: String,
    val url: String? = null,
    val showOpenButton: Boolean = false,
)

/** 悬浮玻璃底栏：半透明渐变 + 高光描边 + 投影，内容从它下面穿过去。 */
@Composable
private fun FloatingDock(
    tabs: List<Tab>,
    selectedTab: Tab,
    onTabClick: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val scheme = MiuixTheme.colorScheme
    // 玻璃层太透，滚动时列表文字会与 Tab 标签叠印，观感很脏。
    // 保留一点渐变质感，但把不透明度拉到接近实底。
    val glassTop = if (dark) Color(0xFF303033).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.96f)
    val glassBottom = if (dark) Color(0xFF161618).copy(alpha = 0.98f) else Color(0xFFF4F4F8).copy(alpha = 0.99f)
    val borderTop = if (dark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.80f)
    val borderBottom = if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.22f)
    val shape = RoundedCornerShape(DockCornerRadius)

    Row(
        modifier = modifier
            .padding(start = SpacingLg, end = SpacingLg, top = SpacingSm, bottom = SpacingMd)
            .fillMaxWidth()
            .height(62.dp)
            .shadow(
                elevation = 12.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.20f),
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(glassTop, glassBottom)))
            .border(HairlineWidth, Brush.verticalGradient(listOf(borderTop, borderBottom)), shape)
            .padding(horizontal = SpacingSm, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab == selectedTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(DockTabCornerRadius))
                    .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onTabClick(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(IconSizeMd),
                )
                Text(
                    text = stringResource(tab.labelRes),
                    fontSize = TabLabelSize,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = SpacingXxs),
                )
            }
        }
    }
}

/**
 * 跳到本应用在系统里的权限页。
 *
 * HyperOS 没有独立的「验证码安全保护」总开关，它藏在应用权限里的「通知类短信」，
 * 所以优先走 MIUI 的应用权限编辑页（进去就能看到短信权限分组），不行再退回应用详情页。
 */
private fun openSmsCodeGuard(context: Context) {
    context.toastLong(R.string.sms_code_guard_hint)
    if (openMiuiPermissionEditor(context)) return
    openAppDetails(context)
}

/**
 * 验证码通知到底能不能弹出来：运行时权限和应用级通知开关都得开着。
 *
 * 只看权限不够——权限给了但用户在系统设置里把本应用的通知关掉，照样什么都看不到。
 * 应用级开关统一问 [areNotificationsEnabled]，省得这里再算一遍算岔。
 */
private fun smsCodeNotifyAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    ) {
        return false
    }
    return areNotificationsEnabled(context)
}

@Composable
fun appBackground(colorMode: AppColorMode = AppColorMode.System): Color {
    val dark = when (colorMode) {
        AppColorMode.System -> isSystemInDarkTheme()
        AppColorMode.Dark -> true
        AppColorMode.Light -> false
    }
    return if (dark) Color(0xFF101010) else Color(0xFFF5F5F7)
}
