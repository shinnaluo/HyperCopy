package io.github.hypercopy.ui.pages.rules

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.CloudIgnoreStore
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleGroupConfig
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.activities.RuleDiagnosticsActivity
import io.github.hypercopy.ui.components.EmptyRulesCard
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.SystemLinkHandlingCard
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.pageHeaderPadding
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.smsblock.SmsBlockSection
import io.github.hypercopy.ui.pages.smscode.SmsCodeRulesSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.unit.Dp

/** 规则页写日志用的标签，集中一处免得每个调用点各写一遍字符串。 */
private const val RulesLogTag = "RulesPage"

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JumpRulesPage(
    modifier: Modifier = Modifier,
    showImportDialog: Boolean = false,
    onDismissImportDialog: () -> Unit = {},
    /** 外部（分享 / 打开文件）送进来的规则文本，进页面时填到导入框里。 */
    initialImportText: String = "",
    sortMode: Boolean = false,
    onSortModeChange: (Boolean) -> Unit = {},
    editMode: Boolean = false,
    onEditModeChange: (Boolean) -> Unit = {},
    onRuleActionsAvailableChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
    systemLinkUserId: Int = 0,
    /** 上层在整包导入后加一，这里据此重读规则和分组，不用重启应用。 */
    refreshKey: Int = 0,
    /** 顶栏「更多 → 新建规则」加一，这里弹出新建入口。 */
    addRuleRequest: Int = 0,
    /** 顶栏「更多 → 清空规则库」加一，这里弹出清空确认框。 */
    clearAllRulesRequest: Int = 0,
    /** 顶栏「更多 → 清理已停用规则」加一，这里弹出清理确认框。 */
    clearDisabledRulesRequest: Int = 0,
    /** 顶栏「更多 → 恢复上次清空」加一，这里把清空前的快照合并回来。 */
    restoreClearedRulesRequest: Int = 0,
    /** 清空/清理/恢复之后告诉上层「现在还有没有可恢复的快照」，顶栏据此决定要不要显示恢复入口。 */
    onClearSnapshotAvailableChange: (Boolean) -> Unit = {},
    /** 顶栏「更多 → 撤回上一次修改」加一，这里把规则库写回上一次改动之前。 */
    undoLastChangeRequest: Int = 0,
    /** 云规则分区的数据源、刷新与批量下载开关，都由上层顶栏菜单驱动。 */
    cloudSource: String = Config.CLOUD_SOURCE_ACCELERATED,
    cloudRefreshTrigger: Int = 0,
    cloudDownloadInstalledTrigger: Int = 0,
    cloudShowInstalledOnly: Boolean = false,
    onCloudActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember { RuleRepository(context.applicationContext) }
    val cloudIgnoreStore = remember { CloudIgnoreStore(context.applicationContext) }
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
    // 首帧不给空列表：先放一个「读盘中」标记，规则从 IO 线程读完再一次性交给界面，
    // 免得进页面先闪一帧「没有规则」，也免得主线程在组合里同步读盘
    var rules by remember { mutableStateOf<List<RuleConfig>>(emptyList()) }
    var rulesLoaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 命中次数和主页活动记录同源：数的是活动记录里的 Matched 事件，进页面取一次、回到前台再取一次就够
    // 命中次数统一读 RuleUsageStore 的累计值：诊断页的「重置使用频率」和「按使用频率排序」用的都是这张表
    var hitCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var systemLinkHandling by remember { mutableStateOf(settingsRepository.readSystemLinkHandling()) }
    var systemLinkClearClipboardAfterJump by remember { mutableStateOf(settingsRepository.readSystemLinkClearClipboardAfterJump()) }
    var selectedCategory by remember { mutableStateOf(RulePageCategory.Detail) }
    var searchText by remember { mutableStateOf("") }
    // 快筛：只看停用的 / 只看重复的，翻规则时不用再一条条瞄开关
    var quickFilter by remember { mutableStateOf(RuleQuickFilter.All) }
    // 云规则分区：分类胶囊里的一档，和「系统」同级，选中后正文换成云端列表
    var showCloud by remember { mutableStateOf(false) }
    var systemLinkApps by remember { mutableStateOf<List<SystemLinkApp>>(emptyList()) }
    var systemLinkLoading by remember { mutableStateOf(false) }
    var selectedRuleIds by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showClearRulesDialog by remember { mutableStateOf(false) }
    var showClearDisabledDialog by remember { mutableStateOf(false) }
    var showGroupManage by remember { mutableStateOf(false) }
    val groupRepository = remember { RuleGroupRepository(context.applicationContext) }
    var groupConfig by remember {
        mutableStateOf(RuleGroupConfig(DefaultRuleGroups.categories, DefaultRuleGroups.defaultGroups()))
    }
    // 优先级目录 / 包名选择 / 移动到分组三个弹窗的状态与连线都在 RuleListDialogs 里
    val listDialogs = remember { RuleListDialogState() }
    // 大类菜单栏当前选中项（网盘类 / 媒体类 …），为空时自动落到第一个有规则的类别
    var selectedGroupCategoryId by remember { mutableStateOf<String?>(null) }
    // 分组视图里同一个 App 的多条规则会合并成一行；点开这一行能看到它下面全部规则
    var expandedCellKey by remember { mutableStateOf("") }
    // 新建规则的入口从悬浮按钮挪到了顶栏「更多」，这里只负责把类型选择弹出来
    var showAddRuleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(addRuleRequest) {
        if (addRuleRequest == 0) return@LaunchedEffect
        when (selectedCategory) {
            RulePageCategory.System -> Unit
            // 文本页只有一种新建方式，直接进编辑页，不用再选一次
            RulePageCategory.Text -> context.startActivity(
                Intent(context, RuleEditorActivity::class.java)
                    .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Text.value),
            )
            RulePageCategory.Link, RulePageCategory.Detail -> showAddRuleDialog = true
            // 短信只是云端关键词包，本地没有新建入口
            RulePageCategory.Sms -> Unit
        }
    }

    // 清空规则库：顶栏菜单只负责发信号，条数和二次确认都放在这里，规则已经空了就不弹
    LaunchedEffect(clearAllRulesRequest) {
        if (clearAllRulesRequest == 0) return@LaunchedEffect
        if (rules.isNotEmpty()) showClearRulesDialog = true
    }

    // 只删停用的那批：一条停用规则都没有时不弹框，免得弹一个「删除 0 条」
    LaunchedEffect(clearDisabledRulesRequest) {
        if (clearDisabledRulesRequest == 0) return@LaunchedEffect
        if (rules.any { !it.enabled }) showClearDisabledDialog = true
    }

    // 恢复上次清空：把快照增量合并回规则库，恢复完删快照，避免「再恢复一次」把删掉的又加一遍
    LaunchedEffect(restoreClearedRulesRequest) {
        if (restoreClearedRulesRequest == 0) return@LaunchedEffect
        val restored = withContext(Dispatchers.IO) {
            val count = repository.restoreClearSnapshot()
            // 回来的云规则不该还挂在「删过」名册里，否则云端仍会显示成「你删过这条」
            cloudIgnoreStore.forgetAll(repository.readRules().map { it.id })
            count
        }
        rules = withContext(Dispatchers.IO) { repository.readRules() }
        onClearSnapshotAvailableChange(repository.clearSnapshotSize() > 0)
        context.toast(
            context.getString(
                if (restored > 0) R.string.rule_restore_done else R.string.rule_restore_none,
                restored,
            ),
        )
    }

    // 撤回上一次修改：整库写回改动前的快照，撤销点随即删除（只留一层）
    LaunchedEffect(undoLastChangeRequest) {
        if (undoLastChangeRequest == 0) return@LaunchedEffect
        val label = withContext(Dispatchers.IO) { repository.undoAvailable() }
        val restored = withContext(Dispatchers.IO) { repository.undoLastChange() }
        rules = withContext(Dispatchers.IO) { repository.readRules() }
        // 退回来的云规则不该还挂在「删过」名册里，否则云端仍会显示成「你删过这条」
        cloudIgnoreStore.forgetAll(rules.map { it.id })
        context.toast(
            if (restored > 0) {
                context.getString(R.string.undo_done, label.orEmpty())
            } else {
                context.getString(R.string.undo_none)
            },
        )
    }

    // 首次进页面同步一次「有没有可恢复的快照」：上次清空后重启应用，恢复入口还得在
    LaunchedEffect(Unit) {
        val available = withContext(Dispatchers.IO) { repository.clearSnapshotSize() > 0 }
        onClearSnapshotAvailableChange(available)
    }

    // 整包导入会从外部改写规则和分组文件，这里跟着重读一次，别让用户看到导入前的列表
    LaunchedEffect(refreshKey) {
        if (refreshKey == 0) return@LaunchedEffect
        rules = withContext(Dispatchers.IO) { repository.readRules() }
        groupConfig = withContext(Dispatchers.IO) { groupRepository.read() }
    }

    // 首次进入：读规则、读分组、内置分类同步、网盘链补建、分组归位，全部在 IO 线程算完再交给界面。
    // 以前这几步直接写在首帧组合里，其中 normalizeBuiltinRules 还会同步写盘，规则一多就是几百毫秒白屏。
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            // 内置分类调整（如快递100 从工具类挪到购物类）同步到已有配置
            groupRepository.realignBuiltins()
            var config = groupRepository.read()
            // 网盘类合并成一条统一优先级链：云取 → 各官方网盘 → 浏览器
            if (config.groups.none { it.id == DefaultRuleGroups.NETDISK_CHAIN }) {
                config = config.copy(
                    groups = listOf(
                        RuleGroupDef(
                            DefaultRuleGroups.NETDISK_CHAIN,
                            context.getString(R.string.rule_group_netdisk_chain),
                            "netdisk",
                            -1,
                        ),
                    ) + config.groups,
                )
                groupRepository.persist(config)
            }
            // 补分组 / 回收下线规则 / 合并网盘链 / 分层归位 一次算完，最多只落一次盘
            repository.normalizeBuiltinRules()
            Triple(
                repository.readRules(),
                config,
                RuleUsageStore.counts(context.applicationContext),
            )
        }
        rules = loaded.first
        groupConfig = loaded.second
        hitCounts = loaded.third
        rulesLoaded = true
    }
    var sortedCategoryRules by remember { mutableStateOf<List<RuleConfig>?>(null) }
    // 拖拽的三个数（谁在被拖 / 手指走了多远 / 已让出多高）连同复位一起交给 RuleDragState：
    // 以前它们散在这里，拖拽开始、结束、退出排序态各要抄一遍清零，加字段时容易漏
    val dragState = remember { RuleDragState() }
    // 卡片之间的竖直间距由 LazyColumn 的 spacedBy(SpacingMd) 决定，这里必须跟着同一个 token 走，
    // 否则改了间距、拖拽换算的步长还按老数字算，手指移三行、列表只动两行
    val itemSpacingPx = remember(density) { with(density) { SpacingMd.toPx() } }
    // 卡片高度不是常数（命中次数那一行只有用过的规则才有），所以按规则 id 各存各的，
    // 拖谁就用谁的高度换算，别拿「最后量到的那张」当全局步长
    val ruleItemHeights = remember { mutableStateMapOf<String, Float>() }
    val fallbackRuleItemStepPx = remember(density) { with(density) { 84.dp.toPx() } }

    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            // 回到前台要重读规则和命中次数（编辑页可能改过），两次读盘都放到 IO，别在 ON_RESUME 里卡主线程
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    val refreshed = withContext(Dispatchers.IO) {
                        Triple(
                            repository.readRules(),
                            RuleUsageStore.counts(context.applicationContext),
                            repository.clearSnapshotSize() > 0,
                        )
                    }
                    rules = refreshed.first
                    hitCounts = refreshed.second
                    // 诊断页也能删规则（重复项），那边存下的快照要在这里把恢复入口亮出来
                    onClearSnapshotAvailableChange(refreshed.third)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(repository) {
        RuleRepository.changes.collect {
            rules = withContext(Dispatchers.IO) { repository.readRules() }
        }
    }

    // 多选态只有一个来源：已勾选若干条，或刚进入「编辑」。两者共用同一套勾选框/顶栏，不再各走一条分支
    val batchMode = selectedRuleIds.isNotEmpty() || editMode

    // 下面这些派生数据都 remember 住：搜索框每敲一个字、勾选变化都会重组，
    // 不缓存每次都把 70 多条规则重新过滤/分组/排序一遍
    val categoryRules = remember(rules, selectedCategory) {
        rules.filter { it.category in selectedCategory.ruleCategories() }
    }
    val displayedCategoryRules = if (sortMode) sortedCategoryRules ?: categoryRules else categoryRules
    // 冲突提示：id 重复，或「名称 + 目标包名 + 匹配正则」完全一样的两条，运行时只会有一条真正生效，
    // 与其让用户自己翻半天，不如在行上标一个「重复」。这里顺便当快筛的一档用，所以要先于过滤算出来。
    val conflictRuleIds = remember(rules) { RuleDuplicates.conflictingIds(rules) }
    // 搜索范围：名称、包名、匹配正则、参数正则、目标模板 / 动作，以及所属分组名。
    // 以前只认名称和包名，想按「bilibili://」「UTS」「网盘」这种词找规则基本搜不到。
    val groupNamesByKey = remember(groupConfig) {
        groupConfig.groups.associate { it.id to it.name }
    }
    // 每组重复只留最早建的那一条，其余是可以被清掉的「多余项」。
    // 判重实现收在 RuleDuplicates 里，诊断页的规则库体检用的是同一份。
    val duplicateExtras = remember(rules, conflictRuleIds) {
        RuleDuplicates.extras(rules, conflictRuleIds)
    }
    val filteredCategoryRules = remember(
        displayedCategoryRules,
        sortMode,
        batchMode,
        searchText,
        quickFilter,
        conflictRuleIds,
        groupNamesByKey,
    ) {
        if (sortMode) {
            displayedCategoryRules
        } else {
            visibleRules(
                rules = displayedCategoryRules,
                searchText = searchText,
                quickFilter = quickFilter,
                batchMode = batchMode,
                conflictRuleIds = conflictRuleIds,
                groupNameOf = { groupNamesByKey[it] },
            )
        }
    }
    val filteredSystemLinkApps = remember(systemLinkApps, searchText) {
        systemLinkApps.filter { app ->
            searchText.isBlank() || app.label.contains(searchText, ignoreCase = true) ||
                app.packageName.contains(searchText, ignoreCase = true)
        }
    }
    val categoryRuleIds = remember(categoryRules) { categoryRules.map { it.id }.toSet() }
    // 「全选」只作用于当前看得见的规则，搜索结果之外的不会被暗中选择
    val visibleRuleIds = remember(filteredCategoryRules) { filteredCategoryRules.map { it.id }.toSet() }

    val sortedGroupCategories = remember(groupConfig) { groupConfig.categories.sortedBy { it.sort } }
    val groupBuckets = remember(filteredCategoryRules, groupConfig) {
        filteredCategoryRules.groupBy { rule ->
            rule.groupKey?.takeIf { key -> groupConfig.groups.any { it.id == key } } ?: DefaultRuleGroups.UNGROUPED
        }
    }
    // 「详情」页用菜单栏按大类切换；搜索、排序时退回平铺分区。
    // 多选态保留当前分区，只叠加勾选框，避免一勾选就整页跳回平铺布局
    val groupMenuMode = selectedCategory == RulePageCategory.Detail &&
        !sortMode && searchText.isBlank()
    // 分类选择器（含「系统」首项）：系统页也要显示，否则切进去就切不回来。
    // 分组被删空时同样保留，靠这一行才能从系统页退回详情页。
    // 云规则里不摆：进云规则之后「分类：云规则」只是把当前位置再念一遍，
    // 那一层由云规则页自己的「类型」选择器接管，返回靠返回手势（已有 BackHandler）
    val categoryMenuMode = !showCloud && !sortMode &&
        (sortedGroupCategories.isNotEmpty() || selectedCategory == RulePageCategory.System)
    val activeGroupCategory = sortedGroupCategories.firstOrNull { it.id == selectedGroupCategoryId }
        ?: sortedGroupCategories.firstOrNull { category ->
            groupConfig.groups.any { it.categoryId == category.id && groupBuckets[it.id]?.isNotEmpty() == true }
        }
        ?: sortedGroupCategories.firstOrNull()

    // 论文式编号：类别用「一、二、三」，平台组用 1.1 / 1.2，组内目标用 1.1.1 / 1.1.2
    val categoryOrdinals = remember(sortedGroupCategories) {
        sortedGroupCategories
            .mapIndexed { index, category -> category.id to chineseOrdinal(index + 1) }
            .toMap()
    }
    // chip 上的计数按 App 去重，与合并后的列表一致
    val groupCounts = remember(sortedGroupCategories, groupBuckets, groupConfig) {
        sortedGroupCategories.associate { category ->
            category.id to groupConfig.groups
                .filter { it.categoryId == category.id }
                .sumOf { group ->
                    groupBuckets[group.id].orEmpty()
                        .map { it.target.packageName.ifBlank { it.id } }
                        .distinct()
                        .size
                }
        }
    }

    BackHandler(enabled = showCloud) {
        showCloud = false
    }

    BackHandler(enabled = sortMode && selectedCategory != RulePageCategory.System) {
        onSortModeChange(false)
    }

    BackHandler(enabled = editMode && selectedCategory != RulePageCategory.System) {
        // 编辑模式和多选是同一个「批量态」的两半：只关编辑模式、选中集留着，
        // 批量条会原地不动，用户按返回像没反应，得再按一次才退得出去
        selectedRuleIds = emptySet()
        onEditModeChange(false)
    }

    BackHandler(enabled = selectedRuleIds.isNotEmpty() && !showDeleteDialog && !editMode && !sortMode) {
        selectedRuleIds = emptySet()
    }

    // 云规则分区没有排序/编辑这些动作，顶栏据此换成「刷新 + 云端菜单」
    LaunchedEffect(showCloud) { onCloudActiveChange(showCloud) }

    // 选中集只能落在看得见的规则上：搜索词一改，被筛掉的选中项跟着退出，
    // 别让「批量停用」作用到屏幕上根本看不见的规则
    LaunchedEffect(visibleRuleIds) { selectedRuleIds = selectedRuleIds.intersect(visibleRuleIds) }

    LaunchedEffect(selectedCategory, categoryRuleIds, showCloud) {
        selectedRuleIds = selectedRuleIds.intersect(categoryRuleIds)
        if (selectedCategory == RulePageCategory.System || showCloud) {
            onSortModeChange(false)
            onEditModeChange(false)
        }
        onRuleActionsAvailableChange(selectedCategory != RulePageCategory.System && !showCloud)
    }

    LaunchedEffect(sortMode, selectedCategory, categoryRuleIds) {
        if (sortMode) {
            selectedRuleIds = emptySet()
            sortedCategoryRules = categoryRules
            if (selectedCategory == RulePageCategory.System) onSortModeChange(false)
        } else {
            sortedCategoryRules = null
            dragState.reset()
        }
    }

    // 进入多选态时「启用 / 停用」两档在界面上不再出现，值也一起归位，
    // 免得退出多选后列表莫名其妙只剩一半
    LaunchedEffect(batchMode) {
        if (batchMode && (quickFilter == RuleQuickFilter.Enabled || quickFilter == RuleQuickFilter.Disabled)) {
            quickFilter = RuleQuickFilter.All
        }
    }

    LaunchedEffect(editMode, selectedCategory) {
        // 点「编辑」不该把已经勾好的规则清掉：那本来就是同一件事，清空等于用户白选一遍
        if (editMode && selectedCategory == RulePageCategory.System) onEditModeChange(false)
    }

    /**
     * 规则改动的统一入口：改动本体和随后的回读都在 IO 线程做完，再把新列表一次性交给界面。
     *
     * 之前「启用/停用、删除、改优先级、换目标包名、归组、导入合并」十几个入口各自写一遍
     * `repository.xxx()` + `rules = repository.readRules()`：新增一个入口就得再抄一遍，抄漏了界面
     * 会停在旧列表上；这些调用又都发生在点击回调里，等于把落盘和解析都压在主线程。
     */
    fun mutateRules(block: () -> Unit) {
        scope.launch {
            val failure = withContext(Dispatchers.IO) {
                runCatching { block() }
                    .onFailure { HyperLog.d(RulesLogTag, "mutate rules failed", it) }
                    .exceptionOrNull()
            }
            rules = withContext(Dispatchers.IO) { repository.readRules() }
            // 写盘失败原来是纯静默的：界面回读成旧值，用户只看到「点了没反应」
            if (failure != null) context.toast(R.string.rule_toast_save_failed)
        }
    }

    /**
     * 需要拿改动结果的入口（「已设为第一优先级」「换了 3 条」这类提示）用这个：结果和回读一起回主线程。
     *
     * [onError] 不传就用通用提示：写盘失败必须出声。这里的默认值原来是空实现，于是批量换应用、
     * 删除/清空规则、点格子设首选这几个入口在写盘失败时一声不响——列表回读成旧值，用户只看到
     * 「点了没反应」，而同一条工具条上的「移动分组」「批量启停」已经会报「保存失败」。
     */
    fun <T> mutateRulesFor(
        block: () -> T,
        onError: ((Throwable) -> Unit)? = null,
        after: (T) -> Unit,
    ) {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { block() } }
            rules = withContext(Dispatchers.IO) { repository.readRules() }
            outcome
                .onSuccess(after)
                .onFailure {
                    HyperLog.d(RulesLogTag, "mutate rules failed", it)
                    (onError ?: { context.toast(R.string.rule_toast_save_failed) })(it)
                }
        }
    }

    fun moveSortingRule(ruleId: String, direction: Int): Boolean {
        val currentRules = sortedCategoryRules ?: categoryRules
        val fromIndex = currentRules.indexOfFirst { it.id == ruleId }
        if (fromIndex < 0) return false
        val toIndex = (fromIndex + direction).coerceIn(currentRules.indices)
        if (fromIndex == toIndex) return false
        sortedCategoryRules = currentRules.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        return true
    }

    /** 某张卡片的行距：实测高度 + 列表间距；还没量到时用兜底值。 */
    fun ruleStepPx(id: String): Float =
        ruleItemHeights[id]?.takeIf { it > 0f } ?: fallbackRuleItemStepPx

    /** 该方向上紧邻的那一条；到头了给 null。顺序以当前正在显示的那一批为准。 */
    fun neighborRuleId(ruleId: String, direction: Int): String? {
        val currentRules = sortedCategoryRules ?: categoryRules
        val index = currentRules.indexOfFirst { it.id == ruleId }
        if (index < 0) return null
        return currentRules.getOrNull(index + direction)?.id
    }

    fun dragRule(ruleId: String, deltaY: Float) {
        dragState.drag(ruleId, deltaY, ::neighborRuleId, ::ruleStepPx, ::moveSortingRule)
    }

    fun persistSorting() {
        val orderedIds = sortedCategoryRules?.map { it.id } ?: return
        val categories = selectedCategory.ruleCategories()
        scope.launch {
            val next = withContext(Dispatchers.IO) {
                repository.reorderRules(categories, orderedIds)
                repository.readRules()
            }
            rules = next
            sortedCategoryRules = next.filter { it.category in categories }
        }
    }

    // 三个列表段要用到的写操作统一打包传下去：它们只负责渲染，状态还归页面
    val rowCallbacks = RuleRowCallbacks(
        onSelectionChange = { selectedRuleIds = it },
        onToggleExpand = { expandedCellKey = it },
        onRulesEnabledChange = { targetRules, enabled ->
            // 整格批量开关：一次读、一次写。原来逐条 setRuleEnabled，选 20 条就是 20 次全量读写
            mutateRules { repository.setRulesEnabled(targetRules.map { it.id }.toSet(), enabled) }
        },
        onRuleEnabledChange = { ruleId, enabled ->
            mutateRules { repository.setRuleEnabled(ruleId, enabled) }
        },
        // 长按同一条可取消，不再只加不减
        onRuleSelectionToggle = { ruleId ->
            selectedRuleIds = if (ruleId in selectedRuleIds) {
                selectedRuleIds - ruleId
            } else {
                selectedRuleIds + ruleId
            }
        },
        onEditRule = { rule -> openRuleEditor(context, rule) },
        onChangeAppClick = { groupId ->
            listDialogs.openPriority(groupId)
        },
        onDragStart = { ruleId -> dragState.begin(ruleId) },
        onDrag = { ruleId, deltaY -> dragRule(ruleId, deltaY) },
        onDragEnd = {
            persistSorting()
            dragState.reset()
        },
        // onGloballyPositioned 每过一轮布局都会回调一次，值没变也写回等于每帧把这张快照表标脏；
        // 拖拽时组合里正读着它（dragMovedPx 的换算），脏一次就多重组一遍列表，卡顿感就来自这里
        onItemHeightMeasured = { ruleId, heightPx ->
            if (ruleItemHeights[ruleId] != heightPx) ruleItemHeights[ruleId] = heightPx
        },
    )

    // 页面外的小流程（导入）走这两个入口，和页面自己的改动同一条路
    val ruleMutator = object : RuleMutator {
        override fun mutate(block: () -> Unit) = mutateRules(block)
        override fun <T> mutateFor(
            block: () -> T,
            onError: ((Throwable) -> Unit)?,
            after: (T) -> Unit,
        ) = mutateRulesFor(block, onError, after)
    }
    val importFlow = remember { RuleImportFlow(context.applicationContext, scope, repository, ruleMutator) }
    // 分享/打开文件送进来的内容只负责填框，是否导入仍然由用户自己点
    LaunchedEffect(initialImportText) { importFlow.fill(initialImportText) }
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) importFlow.readFile(uri) }

    fun loadSystemLinks() {
        systemLinkLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { systemLinkRepository.readApps(systemLinkUserId) }
            }
            result.onSuccess { systemLinkApps = it }
                .onFailure {
                    HyperLog.d(RulesLogTag, "load system links failed", it)
                    context.toast(context.getString(R.string.rule_system_load_failed, it.message.orEmpty()))
                }
            systemLinkLoading = false
        }
    }

    LaunchedEffect(systemLinkUserId) {
        if (selectedCategory == RulePageCategory.System) loadSystemLinks()
    }

    // 规则还没从盘里读出来时只给一个进度圈：这一帧列表是空的，直接画页面会闪一下「没有规则」
    if (!rulesLoaded) {
        LoadingPage(modifier = modifier)
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            RulesPageTopBars(
                sortMode = sortMode,
                batchMode = batchMode,
                editMode = editMode,
                topContentPadding = topContentPadding,
                selectedCategory = selectedCategory,
                selectedRuleIds = selectedRuleIds,
                visibleRuleIds = visibleRuleIds,
                onSortModeChange = onSortModeChange,
                onEditModeChange = onEditModeChange,
                onSelectedRuleIdsChange = { selectedRuleIds = it },
                onDeleteRequest = { showDeleteDialog = true },
                onChangePackageRequest = { listDialogs.openPackagePicker(null) },
                onMoveToGroupRequest = { listDialogs.openMoveGroup() },
                onSetEnabled = { enabled ->
                    val ids = selectedRuleIds
                    selectedRuleIds = emptySet()
                    // 批量启用/停用原来是三种批量动作里唯一不给回执的：点了列表一收，
                    // 一条都没改（比如刚在诊断页停用过）也看不出来。改成报实际改动条数。
                    mutateRulesFor(
                        block = { repository.setRulesEnabled(ids, enabled) },
                        onError = { context.toast(R.string.rule_toast_save_failed) },
                    ) { changed ->
                        val message = when {
                            changed > 0 && enabled -> context.getString(R.string.rule_toast_enabled_count, changed)
                            changed > 0 -> context.getString(R.string.rule_toast_disabled_count, changed)
                            enabled -> context.getString(R.string.rule_toast_already_enabled_all)
                            else -> context.getString(R.string.rule_toast_already_disabled_all)
                        }
                        context.toast(message)
                    }
                },
                onShare = {
                    val chosen = rules.filter { it.id in selectedRuleIds }
                    if (chosen.isNotEmpty()) shareRules(context, chosen)
                },
                categoryMenuMode = categoryMenuMode,
                categories = sortedGroupCategories,
                activeCategoryId = activeGroupCategory?.id,
                groupCounts = groupCounts,
                onSelectSystem = {
                    showCloud = false
                    selectedCategory = RulePageCategory.System
                    selectedRuleIds = emptySet()
                    if (editMode) onEditModeChange(false)
                    loadSystemLinks()
                },
                onSelectCloud = {
                    showCloud = true
                    selectedRuleIds = emptySet()
                    if (editMode) onEditModeChange(false)
                    if (sortMode) onSortModeChange(false)
                },
                onSelectCategory = {
                    showCloud = false
                    selectedCategory = RulePageCategory.Detail
                    selectedGroupCategoryId = it
                    selectedRuleIds = emptySet()
                },
                onManageGroups = if (showCloud || selectedCategory == RulePageCategory.System) {
                    null
                } else {
                    { showGroupManage = true }
                },
                quickFilter = quickFilter,
                // 启停两档在多选态不生效（刚停用的规则会当场消失），所以干脆不摆出来
                quickFilters = if (batchMode) {
                    listOf(RuleQuickFilter.All, RuleQuickFilter.Duplicated)
                } else {
                    RuleQuickFilter.entries
                },
                onQuickFilterChange = { quickFilter = it },
            )
            if (showCloud) {
                // 云规则并进来当同层分区：顶栏、底栏、返回手势都不用换一套
                CloudRulesPage(
                    modifier = Modifier.weight(1f),
                    // 云规则里那条分类选择器已经不在了，顶部间距得由它自己吃
                    topContentPadding = topContentPadding,
                    bottomContentPadding = bottomContentPadding,
                    showInstalledOnly = cloudShowInstalledOnly,
                    cloudSource = cloudSource,
                    refreshTrigger = cloudRefreshTrigger,
                    downloadInstalledTrigger = cloudDownloadInstalledTrigger,
                )
                return@Column
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = pageContentPadding(top = SpacingXs, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(SpacingMd),
            ) {
                if (selectedCategory == RulePageCategory.System) {
                    item {
                        SystemLinkHandlingCard(
                            checked = systemLinkHandling,
                            clearClipboardAfterJump = systemLinkClearClipboardAfterJump,
                            onCheckedChange = {
                                systemLinkHandling = it
                                settingsRepository.persistSystemLinkHandling(it)
                            },
                            onClearClipboardAfterJumpChange = {
                                systemLinkClearClipboardAfterJump = it
                                settingsRepository.persistSystemLinkClearClipboardAfterJump(it)
                            },
                        )
                    }
                }
                // 多选态也留着搜索框：v1.144 之后搜索在批量操作里照常生效，
                // 把控件藏起来只剩一个看不见的过滤条件，用户没法清掉
                if (!sortMode) {
                    ruleFilterItems(
                        searchText = searchText,
                        quickFilter = quickFilter,
                        duplicateGroupCount = conflictRuleIds.size,
                        duplicateExtraCount = duplicateExtras.size,
                        onSearchChange = { searchText = it },
                        // 重复项的处理只在诊断页有一处出口，这里直接带过去
                        onOpenAudit = {
                            context.startActivity(Intent(context, RuleDiagnosticsActivity::class.java))
                        },
                    )
                }
                if (selectedCategory == RulePageCategory.System) {
                    systemLinkItems(
                        apps = filteredSystemLinkApps,
                        loading = systemLinkLoading,
                        userId = systemLinkUserId,
                        context = context,
                        onAppEnabledChange = { app, enabled ->
                            scope.launch {
                                systemLinkApps = toggleSystemLinkApp(
                                    repository = systemLinkRepository,
                                    userId = systemLinkUserId,
                                    app = app,
                                    enabled = enabled,
                                )
                            }
                        },
                    )
                } else if (filteredCategoryRules.isEmpty()) {
                    item {
                        // 空是因为「筛掉了」还是「本来没有」要分开说，否则像是规则丢了
                        // 搜索词筛空的也算「筛掉了」，别报「这一类还没有规则」
                        if (emptyReason(searchText, quickFilter) == RuleEmptyReason.NoRules) {
                            EmptyRulesCard(selectedCategory)
                        } else {
                            EmptyTextBlock(
                                title = stringResource(R.string.rule_filter_empty),
                                summary = stringResource(R.string.rule_filter_empty_hint),
                                // 被筛空时给一次「回到全部」，不然用户只能自己把搜索词删干净
                                actionLabel = stringResource(R.string.rule_filter_clear),
                                onAction = {
                                    searchText = ""
                                    quickFilter = RuleQuickFilter.All
                                },
                            )
                        }
                    }
                } else if (!sortMode) {
                    // 分组视图：类别 → 平台分组 → 组内规则（组内顺序即优先级，第一条生效）
                    // 菜单栏模式下只渲染当前大类，其余情况按大类优先级依次平铺
                    groupedRuleItems(
                        categories = if (groupMenuMode) listOfNotNull(activeGroupCategory) else sortedGroupCategories,
                        groupConfig = groupConfig,
                        groupBuckets = groupBuckets,
                        categoryOrdinals = categoryOrdinals,
                        context = context,
                        groupMenuMode = groupMenuMode,
                        hitCounts = hitCounts,
                        conflictRuleIds = conflictRuleIds,
                        batchMode = batchMode,
                        selectedRuleIds = selectedRuleIds,
                        expandedCellKey = expandedCellKey,
                        callbacks = rowCallbacks,
                    )
                } else {
                    ruleCardItems(
                        rules = filteredCategoryRules,
                        selectedRuleIds = selectedRuleIds,
                        batchMode = batchMode,
                        sortMode = sortMode,
                        hitCounts = hitCounts,
                        conflictRuleIds = conflictRuleIds,
                        draggingRuleId = dragState.draggingRuleId,
                        dragTotalOffsetY = dragState.totalOffsetY,
                        dragMovedPx = dragState.movedPx,
                        itemSpacingPx = itemSpacingPx,
                        callbacks = rowCallbacks,
                    )
                }
            }
        }

        RulesPageDialogHosts(
            wiring = RulesPageDialogWiring(
                context = context,
                selectedCategory = selectedCategory,
                rules = rules,
                groupConfig = groupConfig,
                selectedRuleIds = selectedRuleIds,
                listDialogs = listDialogs,
                importFlow = importFlow,
                repository = repository,
                groupRepository = groupRepository,
                scope = scope,
                activeCategoryId = activeGroupCategory?.id,
                showAddRuleDialog = showAddRuleDialog,
                onDismissAddRuleDialog = { showAddRuleDialog = false },
                showGroupManage = showGroupManage,
                onDismissGroupManage = { showGroupManage = false },
                showDeleteDialog = showDeleteDialog,
                onDismissDelete = { showDeleteDialog = false },
                showClearRulesDialog = showClearRulesDialog,
                onDismissClearAll = { showClearRulesDialog = false },
                showClearDisabledDialog = showClearDisabledDialog,
                onDismissClearDisabled = { showClearDisabledDialog = false },
                showImportDialog = showImportDialog,
                onDismissImport = onDismissImportDialog,
                onPickImportFile = {
                    importFileLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"),
                    )
                },
                onSelectedRuleIdsChange = { selectedRuleIds = it },
                onGroupConfigChange = { groupConfig = it },
                onClearSnapshotAvailableChange = onClearSnapshotAvailableChange,
            ),
            mutator = ruleMutator,
        )
    }
}

/**
 * 规则页：三类规则共用一页。
 *
 * 跳转规则原来是这一页的唯一内容，验证码规则库和短信拦截规则各自藏在设置里。
 * 三件事都是「模块碰到这段内容该怎么办」，分成三个入口只是历史原因；
 * 现在顶部一条分档条把它们并到一处，改哪一类都在同一个位置找。
 *
 * 分区状态放在上层（[view] / [onViewChange]）：顶栏那排「新建 / 排序 / 导入」
 * 只对跳转规则有意义，切到别的分区时得靠上层把它们收起来。
 */
@Composable
fun RulesPage(
    modifier: Modifier = Modifier,
    view: RuleViewKind = RuleViewKind.CopyJump,
    onViewChange: (RuleViewKind) -> Unit = {},
    showImportDialog: Boolean = false,
    onDismissImportDialog: () -> Unit = {},
    initialImportText: String = "",
    sortMode: Boolean = false,
    onSortModeChange: (Boolean) -> Unit = {},
    editMode: Boolean = false,
    onEditModeChange: (Boolean) -> Unit = {},
    onRuleActionsAvailableChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
    systemLinkUserId: Int = 0,
    refreshKey: Int = 0,
    addRuleRequest: Int = 0,
    clearAllRulesRequest: Int = 0,
    clearDisabledRulesRequest: Int = 0,
    restoreClearedRulesRequest: Int = 0,
    onClearSnapshotAvailableChange: (Boolean) -> Unit = {},
    undoLastChangeRequest: Int = 0,
    cloudSource: String = Config.CLOUD_SOURCE_ACCELERATED,
    cloudRefreshTrigger: Int = 0,
    cloudDownloadInstalledTrigger: Int = 0,
    cloudShowInstalledOnly: Boolean = false,
    onCloudActiveChange: (Boolean) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        RuleViewTabs(
            selected = view,
            onSelect = onViewChange,
            topPadding = topContentPadding,
        )
        when (view) {
            RuleViewKind.CopyJump -> JumpRulesPage(
                // 顶栏那层留白已经被分档条占掉了，这里只留常规间距
                modifier = Modifier.weight(1f),
                topContentPadding = SpacingXs,
                showImportDialog = showImportDialog,
                onDismissImportDialog = onDismissImportDialog,
                initialImportText = initialImportText,
                sortMode = sortMode,
                onSortModeChange = onSortModeChange,
                editMode = editMode,
                onEditModeChange = onEditModeChange,
                onRuleActionsAvailableChange = onRuleActionsAvailableChange,
                bottomContentPadding = bottomContentPadding,
                systemLinkUserId = systemLinkUserId,
                refreshKey = refreshKey,
                addRuleRequest = addRuleRequest,
                clearAllRulesRequest = clearAllRulesRequest,
                clearDisabledRulesRequest = clearDisabledRulesRequest,
                restoreClearedRulesRequest = restoreClearedRulesRequest,
                onClearSnapshotAvailableChange = onClearSnapshotAvailableChange,
                undoLastChangeRequest = undoLastChangeRequest,
                cloudSource = cloudSource,
                cloudRefreshTrigger = cloudRefreshTrigger,
                cloudDownloadInstalledTrigger = cloudDownloadInstalledTrigger,
                cloudShowInstalledOnly = cloudShowInstalledOnly,
                onCloudActiveChange = onCloudActiveChange,
            )

            RuleViewKind.CodeExtract -> SmsCodeRulesSection(
                modifier = Modifier.weight(1f),
                topContentPadding = SpacingSm,
                bottomContentPadding = bottomContentPadding,
            )

            RuleViewKind.SmsBlock -> SmsBlockSection(
                modifier = Modifier.weight(1f),
                topContentPadding = SpacingSm,
                bottomContentPadding = bottomContentPadding,
            )

            RuleViewKind.MailExtract -> MailExtractSection(
                modifier = Modifier.weight(1f),
                topContentPadding = SpacingSm,
                bottomContentPadding = bottomContentPadding,
            )
        }
    }
}

/** 顶部分档条：四选一，样式和规则编辑页里的分段控件一致。 */
@Composable
private fun RuleViewTabs(
    selected: RuleViewKind,
    onSelect: (RuleViewKind) -> Unit,
    topPadding: Dp,
) {
    val tabs = RuleViewKinds.map { stringResource(it.labelRes) }
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = RuleViewKinds.indexOf(selected).coerceAtLeast(0),
        onTabSelected = { index -> RuleViewKinds.getOrNull(index)?.let(onSelect) },
        // 左右留白走框架里那一套，别在这里另拼一次
        modifier = Modifier
            .fillMaxWidth()
            .pageHeaderPadding(topPadding),
    )
}
