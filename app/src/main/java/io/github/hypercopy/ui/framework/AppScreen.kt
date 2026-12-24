package io.github.hypercopy.ui.framework

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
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
import io.github.hypercopy.data.update.isSameVersion
import io.github.hypercopy.data.update.UpdateRepository
import io.github.hypercopy.R
import io.github.hypercopy.ui.activities.RuleDiagnosticsActivity
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.ui.pages.home.HomePage
import io.github.hypercopy.ui.pages.rules.RuleViewKind
import io.github.hypercopy.ui.pages.rules.RulesPage
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Import
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.overlay.OverlayDialog

@Composable
fun AppScreen(
    colorMode: AppColorMode = AppColorMode.System,
    /** 外部（分享 / 打开 json 文件）送进来的规则文本；消费后由 onSharedImportConsumed 清空。 */
    sharedImportText: String = "",
    onSharedImportConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val updateRepository = remember { UpdateRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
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
    // 设置项状态统一收在这个类里：声明与「整体重读」只有一份清单（见 AppSettingsState）
    val settingsState = remember { AppSettingsState(settingsRepository) }
    var clonedAppUsers by remember { mutableStateOf<List<AndroidUser>>(emptyList()) }
    var updateDialog by remember { mutableStateOf<UpdateDialogState?>(null) }
    // 通知被关掉时，验证码通知（连同「填入」按钮）根本不会出现，得在设置页里显式提示
    var smsCodeNotifyGranted by remember { mutableStateOf(smsCodeNotifyAllowed(context)) }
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
        settingsState.reload()
        settingsRepository.applyDerivedSettings()
        dataVersion++
    }

    DisposableEffect(Unit) {
        val listener: (XposedService?) -> Unit = { service -> xposedService = service }
        App.addServiceListener(listener)
        onDispose { App.removeServiceListener(listener) }
    }

    // 从系统设置里回来时刷新一次：用户可能刚在那边把通知打开或关掉
    // 邮箱验证码还要对齐一次开关：详情页那一页也能关它，不补读的话设置卡会停在旧值
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                smsCodeNotifyGranted = smsCodeNotifyAllowed(context)
                settingsState.syncMailCodeEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pagerState.settledPage) {
        selectedTab = tabs[pagerState.settledPage]
    }

    LaunchedEffect(Unit) {
        if (settingsState.autoCheckUpdate) {
            val result = withContext(Dispatchers.IO) { updateRepository.checkLatestRelease() }
            // 跳过过的版本不再弹：以前弹窗只有「关闭」，关掉下一次冷启动照样弹同一个版本，
            // 用户不想升级就只能连自动检查一起关掉，等于把新版本提醒也丢了
            val skipped = settingsRepository.readSkippedUpdateVersion()
            // 和「有没有新版本」一样按数字段比：tag 少个 v 或补成 v1.252.0 时，不能把跳过过的那一版又弹一次
            if (result is UpdateCheckResult.HasUpdate && !isSameVersion(result.release.version, skipped)) {
                updateDialog = UpdateDialogState(
                    title = context.getString(R.string.update_new_version),
                    message = context.getString(
                        R.string.update_current_latest_version,
                        result.currentVersion,
                        result.release.version,
                    ),
                    url = result.release.url,
                    version = result.release.version,
                    showOpenButton = true,
                )
            }
        }
    }

    // 用户列表进这一屏时读一次：下拉里要列「主用户 / 分身名（user N）」
    LaunchedEffect(Unit) {
        clonedAppUsers = withContext(Dispatchers.IO) { systemLinkRepository.readUsers() }
    }

    // 配的分身被删掉：把设置改回「自动」，别让下拉显示「自动」而存着一个用不了的用户号。
    // 这个校验以前挂在「剪贴板监听模式」的变化上——改个监听方式就会顺手重置分身设置，
    // 而真正该触发它的「用户被删」反而不触发。
    LaunchedEffect(clonedAppUsers) {
        val existing = clonedAppUsers.map { it.id }.toSet()
        if (clonedAppUsers.isEmpty()) return@LaunchedEffect
        val configured = settingsState.clonedAppUserId
        if (configured == Config.CLONED_APP_USER_AUTO || configured == 0) return@LaunchedEffect
        if (configured !in existing) {
            settingsState.clonedAppUserId = Config.CLONED_APP_USER_AUTO
            settingsRepository.persistClonedAppUserId(Config.CLONED_APP_USER_AUTO)
        }
    }

    val backgroundColor = appBackground(colorMode)

    // 剪贴板监听模式首页和设置页都能改，切换逻辑只留这一份
    val applyClipboardMonitorMode: (ClipboardMonitorMode) -> Unit = { mode ->
        settingsState.clipboardMonitorMode = mode
        settingsRepository.persistClipboardMonitorMode(mode.value)
        if (mode == ClipboardMonitorMode.Shizuku && notificationPermissionNeeded(context)) {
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
                    Tab.Home -> AppTabScaffold(R.string.tab_home) { pagePadding, scrollModifier ->
                        HomePage(
                            modifier = scrollModifier,
                            xposedService = xposedService,
                            clipboardMonitorMode = settingsState.clipboardMonitorMode,
                            onClipboardMonitorModeChange = applyClipboardMonitorMode,
                            topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
                            bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
                        )
                    }

                    Tab.Rules -> {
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
                        // 「撤回上一次修改」只发信号；有没有可撤的内容由规则页读盘判断（没有就提示一句）
                        var undoRulesRequest by remember { mutableIntStateOf(0) }
                        var systemLinkUserId by remember { mutableStateOf(settingsRepository.readSystemLinkUserId()) }
                        // 云规则已经是规则页里的一个分区：状态留在这里，只给顶栏菜单用
                        var cloudActive by remember { mutableStateOf(false) }
                        var showCloudMenu by remember { mutableStateOf(false) }
                        var showCloudSourcePopup by remember { mutableStateOf(false) }
                        var cloudShowInstalledOnly by remember { mutableStateOf(false) }
                        var cloudSource by remember { mutableStateOf(settingsRepository.readCloudSource()) }
                        var cloudRefreshTrigger by remember { mutableIntStateOf(0) }
                        var cloudDownloadInstalledTrigger by remember { mutableIntStateOf(0) }
                        // 规则页顶层的三个分区。状态放这里是因为顶栏那排动作只对跳转规则有意义，
                        // 切到验证码/拦截分区时要把它们收起来（否则点了改的是看不见的规则）
                        var ruleView by remember { mutableStateOf(RuleViewKind.CopyJump) }
                        AppTabScaffold(
                            titleRes = R.string.tab_rules,
                            actions = {
                                if (ruleView != RuleViewKind.CopyJump) {
                                    // 验证码 / 拦截分区没有顶栏动作：新建、排序、导入、云规则都只作用于跳转规则，
                                    // 在这一页给它们留个空位比留一排点了会改错东西的按钮好
                                } else if (cloudActive) {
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
                                                        // 改错了能退一步：比「恢复上次清空」覆盖面大得多，所以排在它前面
                                                        DropdownItem(
                                                            text = stringResource(R.string.action_undo_last_change),
                                                            selected = false,
                                                            onClick = {
                                                                showRulesMenu = false
                                                                undoRulesRequest++
                                                            },
                                                        ),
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
                                                            // 名称空着就只写「用户 999」；名称非空才用括号带上 id。
                                                            // 原来手拼 " user 999"，中文界面中英混排、空名时 id 还会出现两遍。
                                                            text = if (user.name.isBlank()) {
                                                                context.getString(R.string.cloned_app_user_fallback, user.id)
                                                            } else {
                                                                context.getString(R.string.cloned_app_user_format, user.name, user.id)
                                                            },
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
                                if (!ruleActionsAvailable && !cloudActive && ruleView == RuleViewKind.CopyJump) {
                                    IconButton(onClick = { showImportDialog = true }) {
                                        Icon(
                                            imageVector = MiuixIcons.Import,
                                            contentDescription = stringResource(R.string.action_import_rule),
                                        )
                                    }
                                }
                            },
                        ) { pagePadding, scrollModifier ->
                            RulesPage(
                                modifier = scrollModifier,
                                view = ruleView,
                                onViewChange = { ruleView = it },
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
                                undoLastChangeRequest = undoRulesRequest,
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

                    Tab.Settings -> AppTabScaffold(R.string.tab_settings) { pagePadding, scrollModifier ->
                        AppSettingsTab(
                            settingsState = settingsState,
                            settingsRepository = settingsRepository,
                            clonedAppUsers = clonedAppUsers,
                            smsCodeNotifyGranted = smsCodeNotifyGranted,
                            onClipboardMonitorModeChange = applyClipboardMonitorMode,
                            onSmsCodeNotifyGrantedChange = { smsCodeNotifyGranted = it },
                            onSettingsImported = { reloadSettings() },
                            pagePadding = pagePadding,
                            modifier = scrollModifier,
                        )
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
                    Column {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SpacingSm),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(
                                text = stringResource(R.string.action_close),
                                onClick = { updateDialog = null },
                                modifier = Modifier.weight(1f),
                            )

                            if (dialog.showOpenButton && dialog.url != null) {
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

                        // 「关闭」只管这一次，下次冷启动还会提醒；不想升级又不想被反复打断就得有这一档
                        dialog.version?.let { version ->
                            TextButton(
                                text = stringResource(R.string.update_skip_version),
                                onClick = {
                                    settingsRepository.persistSkippedUpdateVersion(version)
                                    updateDialog = null
                                    context.toast(context.getString(R.string.update_skipped, version))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun Context.findMainActivity(): MainActivity? = generateSequence(this) {
    (it as? ContextWrapper)?.baseContext
}.filterIsInstance<MainActivity>().firstOrNull()

private data class UpdateDialogState(
    val title: String,
    val message: String,
    val url: String? = null,
    /** 这一版到底是不是哪个版本：点「跳过此版本」时按它记账，为空就不显示那一档。 */
    val version: String? = null,
    val showOpenButton: Boolean = false,
)

/**
 * 跳到本应用在系统里的权限页。
 *
 * HyperOS 没有独立的「验证码安全保护」总开关，它藏在应用权限里的「通知类短信」，
 * 所以优先走 MIUI 的应用权限编辑页（进去就能看到短信权限分组），不行再退回应用详情页。
 */
internal fun openSmsCodeGuard(context: Context) {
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
internal fun smsCodeNotifyAllowed(context: Context): Boolean =
    !notificationPermissionNeeded(context) && areNotificationsEnabled(context)

