package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.handling.OneRedirectResolver
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.extractFirstInputUrl
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.toIntent
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.ui.activities.RuleBrowserActivity
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.activities.SystemLinkAppDetailActivity
import io.github.hypercopy.ui.pages.cloudrules.CloudRulesPage
import io.github.hypercopy.ui.components.EmptyRulesCard
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.GroupCategoryMenuBar
import io.github.hypercopy.ui.components.HiddenWebViewResolver
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.RuleCard
import io.github.hypercopy.ui.components.RuleCategoryHeader
import io.github.hypercopy.ui.components.RuleEditBar
import io.github.hypercopy.ui.components.RuleGroupHeader
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleSelectionBar
import io.github.hypercopy.ui.components.RuleTierHeader
import io.github.hypercopy.ui.components.RuleTocRow
import io.github.hypercopy.ui.components.SystemLinkAppListCard
import io.github.hypercopy.ui.components.SystemLinkHandlingCard
import io.github.hypercopy.ui.components.TestRuleCard
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipCornerRadius
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RulesPage(
    modifier: Modifier = Modifier,
    showImportDialog: Boolean = false,
    onDismissImportDialog: () -> Unit = {},
    /** 外部（分享 / 打开文件）送进来的规则文本，进页面时填到导入框里。 */
    initialImportText: String = "",
    showExportDialog: Boolean = false,
    onDismissExportDialog: () -> Unit = {},
    sortMode: Boolean = false,
    onSortModeChange: (Boolean) -> Unit = {},
    editMode: Boolean = false,
    onEditModeChange: (Boolean) -> Unit = {},
    onRuleActionsAvailableChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
    systemLinkUserId: Int = 0,
    /** 上层在整包导入后加一，这里据此重读规则和分组，不用重启应用。 */
    refreshKey: Int = 0,
    /** 顶栏「更多 → 新建规则」加一，这里弹出新建入口。 */
    addRuleRequest: Int = 0,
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
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
    var rules by remember { mutableStateOf(repository.readRules()) }
    // 命中次数只是展示用，读的是内存里的计数表，进页面取一次、回到前台再取一次就够
    var usageCounts by remember { mutableStateOf(RuleUsageStore.counts(context.applicationContext)) }
    var systemLinkHandling by remember { mutableStateOf(settingsRepository.readSystemLinkHandling()) }
    var systemLinkClearClipboardAfterJump by remember { mutableStateOf(settingsRepository.readSystemLinkClearClipboardAfterJump()) }
    var selectedCategory by remember { mutableStateOf(RulePageCategory.Detail) }
    var testInput by remember { mutableStateOf("") }
    var searchText by remember { mutableStateOf("") }
    // 快筛：只看停用的 / 只看重复的，翻规则时不用再一条条瞄开关
    var quickFilter by remember { mutableStateOf(RuleQuickFilter.All) }
    // 云规则分区：分类胶囊里的一档，和「系统」同级，选中后正文换成云端列表
    var showCloud by remember { mutableStateOf(false) }
    val ruleResultWaiting = stringResource(R.string.rule_result_waiting)
    var resultText by remember(ruleResultWaiting) { mutableStateOf(ruleResultWaiting) }
    var systemLinkApps by remember { mutableStateOf<List<SystemLinkApp>>(emptyList()) }
    var systemLinkLoading by remember { mutableStateOf(false) }
    var resolvingUrl by remember { mutableStateOf<String?>(null) }
    var resolvingRule by remember { mutableStateOf<RuleConfig?>(null) }
    var selectedRuleIds by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var showPackagePicker by remember { mutableStateOf(false) }
    val groupRepository = remember { RuleGroupRepository(context.applicationContext) }
    var groupConfig by remember { mutableStateOf(groupRepository.read()) }
    var pickingGroupId by remember { mutableStateOf<String?>(null) }
    var showMoveGroupDialog by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    // 分组「首选应用」弹窗：查看组内优先级列表、设为首先、补充其他应用
    var showPriorityDialog by remember { mutableStateOf(false) }
    var priorityGroupId by remember { mutableStateOf<String?>(null) }
    var addingVariantForGroupId by remember { mutableStateOf<String?>(null) }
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
        }
    }

    // 整包导入会从外部改写规则和分组文件，这里跟着重读一次，别让用户看到导入前的列表
    LaunchedEffect(refreshKey) {
        if (refreshKey == 0) return@LaunchedEffect
        rules = withContext(Dispatchers.IO) { repository.readRules() }
        groupConfig = withContext(Dispatchers.IO) { groupRepository.read() }
    }

    // 首次进入把还没有分组的规则按名称/包名归到内置分组，规则本身的正则不改编
    LaunchedEffect(Unit) {
        // 内置分类调整（如快递100 从工具类挪到购物类）同步到已有配置
        if (groupRepository.realignBuiltins()) groupConfig = groupRepository.read()
        // 网盘类合并成一条统一优先级链：云取 → 各官方网盘 → 浏览器
        if (groupConfig.groups.none { it.id == DefaultRuleGroups.NETDISK_CHAIN }) {
            val withChain = groupConfig.copy(
                groups = listOf(
                    RuleGroupDef(DefaultRuleGroups.NETDISK_CHAIN, "网盘", "netdisk", -1),
                ) + groupConfig.groups,
            )
            groupRepository.persist(withChain)
            groupConfig = withChain
        }
        // 补分组 / 回收下线规则 / 合并网盘链 / 分层归位 一次算完，最多只落一次盘
        if (repository.normalizeBuiltinRules { DefaultRuleGroups.inferGroupKey(it) }) {
            rules = repository.readRules()
        }
    }
    var importText by remember { mutableStateOf("") }
    // 导入分两步：先解析算账（覆盖几条 / 新增几条 / 几条不动），用户点头后才真正写盘
    var pendingImportPlan by remember { mutableStateOf<RuleImportPlan?>(null) }
    var pendingImportCounts by remember { mutableStateOf<RuleImportResult?>(null) }

    // 分享/打开文件进来的内容只负责填框，是否导入仍然由用户自己点
    LaunchedEffect(initialImportText) {
        if (initialImportText.isNotBlank()) importText = initialImportText
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(RuleTransfer.MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val content = RuleTransfer.exportBundle(repository.readRules())
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException(context.getString(R.string.rule_transfer_stream_failed))
                stream.use { it.write(content.toByteArray()) }
                repository.readRules().size
            }.onSuccess { count ->
                context.toast(context.getString(R.string.rule_toast_exported_count, count))
            }.onFailure {
                context.toast(context.getString(R.string.rule_toast_export_failed, it.message.orEmpty()))
            }
        }
    }
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException(context.getString(R.string.rule_transfer_stream_failed))
            }.onSuccess { importText = it }
                .onFailure {
                    context.toast(context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()))
                }
        }
    }
    var sortedCategoryRules by remember { mutableStateOf<List<RuleConfig>?>(null) }
    var draggingRuleId by remember { mutableStateOf<String?>(null) }
    var dragTotalOffsetY by remember { mutableStateOf(0f) }
    var dragMovedSteps by remember { mutableStateOf(0) }
    val itemSpacingPx = remember(density) { with(density) { 12.dp.toPx() } }
    val fallbackRuleItemStepPx = remember(density) { with(density) { 84.dp.toPx() } }
    var ruleItemStepPx by remember { mutableStateOf(0f) }

    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                rules = repository.readRules()
                usageCounts = RuleUsageStore.counts(context.applicationContext)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(repository) {
        RuleRepository.changes.collect {
            rules = repository.readRules()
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
    val conflictRuleIds = remember(rules) {
        val sameId = rules.groupBy { it.id }.filterValues { it.size > 1 }.keys
        val sameBody = rules
            .groupBy { "${it.name}\u0000${it.target.packageName}\u0000${it.matchRegex}" }
            .values
            .filter { it.size > 1 }
            .flatMap { group -> group.map { it.id } }
        sameId.toSet() + sameBody
    }
    // 搜索范围：名称、包名、匹配正则、参数正则、目标模板 / 动作，以及所属分组名。
    // 以前只认名称和包名，想按「bilibili://」「UTS」「网盘」这种词找规则基本搜不到。
    val groupNamesByKey = remember(groupConfig) {
        groupConfig.groups.associate { it.id to it.name }
    }
    // 每组重复只留最早建的那一条，其余是可以被清掉的「多余项」。
    // 删掉规则不可恢复，所以清理动作默认只停用，删除单独给一个红色按钮。
    val duplicateExtras = remember(rules, conflictRuleIds) {
        if (conflictRuleIds.isEmpty()) {
            emptySet()
        } else {
            val keep = rules
                .filter { it.id in conflictRuleIds }
                .groupBy { "${it.id}\u0000${it.target.packageName}\u0000${it.matchRegex}" }
                .values
                .mapNotNull { group -> group.minByOrNull { if (it.createdAt > 0) it.createdAt else Long.MAX_VALUE } }
                .map { it.id }
                .toSet()
            conflictRuleIds - keep
        }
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
        if (sortMode || batchMode) {
            displayedCategoryRules
        } else {
            displayedCategoryRules.filter { rule ->
                val hitQuery = searchText.isBlank() ||
                    rule.matchesQuery(searchText, groupNamesByKey[rule.groupKey])
                val hitQuick = when (quickFilter) {
                    RuleQuickFilter.All -> true
                    RuleQuickFilter.Enabled -> rule.enabled
                    RuleQuickFilter.Disabled -> !rule.enabled
                    RuleQuickFilter.Duplicated -> rule.id in conflictRuleIds
                }
                hitQuery && hitQuick
            }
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
    // 分类胶囊行（含「系统」首项）：系统页也要显示，否则切进去就切不回来。
    // 分组被删空时同样保留，靠这一行才能从系统页退回详情页
    val categoryMenuMode = !sortMode &&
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
        onEditModeChange(false)
    }

    BackHandler(enabled = selectedRuleIds.isNotEmpty() && !showDeleteDialog && !editMode && !sortMode) {
        selectedRuleIds = emptySet()
    }

    // 云规则分区没有排序/编辑这些动作，顶栏据此换成「刷新 + 云端菜单」
    LaunchedEffect(showCloud) { onCloudActiveChange(showCloud) }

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
            draggingRuleId = null
            dragTotalOffsetY = 0f
            dragMovedSteps = 0
        }
    }

    LaunchedEffect(editMode, selectedCategory) {
        if (editMode) {
            selectedRuleIds = emptySet()
            if (selectedCategory == RulePageCategory.System) onEditModeChange(false)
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

    fun dragRule(ruleId: String, deltaY: Float) {
        val step = ruleItemStepPx.takeIf { it > 0f } ?: fallbackRuleItemStepPx
        dragTotalOffsetY += deltaY
        val targetSteps = if (dragTotalOffsetY >= 0f) {
            floor(dragTotalOffsetY / step).toInt()
        } else {
            ceil(dragTotalOffsetY / step).toInt()
        }
        while (dragMovedSteps < targetSteps && moveSortingRule(ruleId, 1)) {
            dragMovedSteps++
        }
        while (dragMovedSteps > targetSteps && moveSortingRule(ruleId, -1)) {
            dragMovedSteps--
        }
    }

    fun persistSorting() {
        val sortedRules = sortedCategoryRules ?: return
        repository.reorderRules(selectedCategory.ruleCategories(), sortedRules.map { it.id })
        rules = repository.readRules()
        sortedCategoryRules = rules.filter { it.category in selectedCategory.ruleCategories() }
    }

    fun loadSystemLinks() {
        systemLinkLoading = true
        thread(name = "HyperCopySystemLinks") {
            val apps = runCatching { systemLinkRepository.readApps(systemLinkUserId) }
                .getOrElse { throwable ->
                    HyperLog.d("HyperCopy", "load system links failed", throwable)
                    (context as? android.app.Activity)?.runOnUiThread {
                        resultText = context.getString(R.string.rule_system_load_failed, throwable.message.orEmpty())
                    }
                    emptyList()
                }
            (context as? android.app.Activity)?.runOnUiThread {
                systemLinkApps = apps
                systemLinkLoading = false
            }
        }
    }

    LaunchedEffect(systemLinkUserId) {
        if (selectedCategory == RulePageCategory.System) loadSystemLinks()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            when {
                sortMode && selectedCategory != RulePageCategory.System -> RuleEditBar(
                    modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = 4.dp),
                    onCloseClick = { onSortModeChange(false) },
                )

                batchMode && selectedCategory != RulePageCategory.System -> RuleSelectionBar(
                    selectedCount = selectedRuleIds.size,
                    allSelected = visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds),
                    modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = 4.dp),
                    onCloseClick = {
                        selectedRuleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                    },
                    onSelectAllClick = {
                        // 只对当前可见集合全选/反选，搜索态下不会连带选中看不见的规则
                        selectedRuleIds = if (visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds)) {
                            selectedRuleIds - visibleRuleIds
                        } else {
                            selectedRuleIds + visibleRuleIds
                        }
                    },
                    onDeleteClick = {
                        if (selectedRuleIds.isNotEmpty()) showDeleteDialog = true
                    },
                    onChangePackageClick = {
                        if (selectedRuleIds.isNotEmpty()) {
                            pickingGroupId = null
                            showPackagePicker = true
                        }
                    },
                    onMoveToGroupClick = {
                        if (selectedRuleIds.isNotEmpty()) showMoveGroupDialog = true
                    },
                    onSetEnabledClick = { enabled ->
                        if (selectedRuleIds.isNotEmpty()) {
                            repository.setRulesEnabled(selectedRuleIds, enabled)
                            selectedRuleIds = emptySet()
                            rules = repository.readRules()
                        }
                    },
                )

                // 详情 / 系统 原本是独立的一行 TabRow，和下面的分类胶囊重复了一层导航。
                // 现在「系统」并进分类胶囊行做首项，这里不再占位。
            }
            if (categoryMenuMode) {
                GroupCategoryMenuBar(
                    categories = sortedGroupCategories.map { it.id to it.name },
                    selectedId = activeGroupCategory?.id,
                    counts = groupCounts,
                    systemSelected = selectedCategory == RulePageCategory.System && !showCloud,
                    onSelectSystem = {
                        showCloud = false
                        selectedCategory = RulePageCategory.System
                        selectedRuleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                        loadSystemLinks()
                    },
                    cloudSelected = showCloud,
                    onSelectCloud = {
                        showCloud = true
                        selectedRuleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                        if (sortMode) onSortModeChange(false)
                    },
                    onSelect = {
                        showCloud = false
                        selectedCategory = RulePageCategory.Detail
                        selectedGroupCategoryId = it
                        selectedRuleIds = emptySet()
                        resultText = ruleResultWaiting
                    },
                    // 顶栏下方的浮动条（排序 / 批量）已经占掉了「避开折叠顶栏」的那段留白，
                    // 分类胶囊再叠一次 topContentPadding 会空出七八十 dp，这里只留常规间距
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = PagePadding,
                            top = if (sortMode || batchMode) 8.dp else topContentPadding,
                            end = PagePadding,
                            bottom = 2.dp,
                        ),
                )
            }
            if (showCloud) {
                // 云规则并进来当同层分区：顶栏、底栏、返回手势都不用换一套
                CloudRulesPage(
                    modifier = Modifier.weight(1f),
                    topContentPadding = 4.dp,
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
                contentPadding = PaddingValues(
                    start = PagePadding,
                    top = 4.dp,
                    end = PagePadding,
                    bottom = bottomContentPadding + 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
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
            if (!sortMode && !batchMode) {
                item {
                    TestRuleCard(
                        category = selectedCategory,
                        value = testInput,
                        resultText = resultText,
                        onValueChange = { testInput = it },
                        onExecute = {
                            if (selectedCategory == RulePageCategory.System) {
                                resultText = context.getString(R.string.rule_system_test_running, systemLinkUserId)
                                thread(name = "HyperCopySystemLinkTest") {
                                    val inputUrl = extractFirstInputUrl(testInput)
                                    val success = inputUrl?.let { systemLinkRepository.openLink(systemLinkUserId, it) } == true
                                    (context as? android.app.Activity)?.runOnUiThread {
                                        resultText = context.getString(
                                            if (success) R.string.rule_system_test_started else R.string.rule_result_launch_failed,
                                            if (success) systemLinkUserId.toString() else "no url found",
                                        )
                                    }
                                }
                            } else {
                                resultText = executeRuleTest(
                                    context = context,
                                    input = testInput,
                                    rules = categoryRules,
                                    category = selectedCategory,
                                    onStartWebViewResolve = { url, rule ->
                                        resolvingUrl = url
                                        resolvingRule = rule
                                    },
                                    onStartRedirectParse = { url, rule ->
                                        resultText = context.getString(R.string.rule_result_match_redirect_parse, rule.name)
                                        thread(name = "HyperCopyRedirectTest") {
                                            val redirectedUrl = OneRedirectResolver.resolve(url)
                                            val intent = rule.parseIntent(
                                                redirectedUrl,
                                                requireMatch = false,
                                                extraParameters = mapOf("input" to testInput.trim(), "redirectUrl" to redirectedUrl),
                                            )
                                            (context as? android.app.Activity)?.runOnUiThread {
                                                if (intent == null) {
                                                    resultText = context.getString(R.string.rule_result_redirect_parse_no_param, redirectedUrl)
                                                } else {
                                                    resultText = runCatching { context.startActivity(intent) }
                                                        .fold(
                                                            onSuccess = { context.getString(R.string.rule_result_match_parse_open, rule.name, intent.data) },
                                                            onFailure = { context.getString(R.string.rule_result_launch_failed, it.message) },
                                                        )
                                                }
                                            }
                                        }
                                    },
                                    onStartActivity = { context.startActivity(it) },
                                )
                            }
                        },
                    )
                }
                item {
                    HyperSearchBar(
                        query = searchText,
                        onQueryChange = { searchText = it },
                        label = stringResource(R.string.rule_search_hint),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    QuickFilterRow(selected = quickFilter, onSelect = { quickFilter = it })
                }
                // 只标黄不给出口等于没解决：筛到重复时直接给一个清理入口
                if (quickFilter == RuleQuickFilter.Duplicated && duplicateExtras.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.rule_duplicate_hint, duplicateExtras.size),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.rule_duplicate_clean),
                                onClick = { showDuplicateDialog = true },
                            )
                        }
                    }
                }
            }
            if (selectedCategory == RulePageCategory.System) {
                when {
                    systemLinkLoading -> item { EmptyRulesCard(RulePageCategory.System) }
                    filteredSystemLinkApps.isEmpty() -> item { EmptyRulesCard(RulePageCategory.System) }
                    else -> items(filteredSystemLinkApps, key = { it.packageName }) { app ->
                        SystemLinkAppListCard(
                            app = app,
                            onClick = {
                                context.startActivity(
                                    Intent(context, SystemLinkAppDetailActivity::class.java)
                                        .putExtra(SystemLinkAppDetailActivity.EXTRA_PACKAGE_NAME, app.packageName)
                                        .putExtra(SystemLinkAppDetailActivity.EXTRA_USER_ID, systemLinkUserId)
                                        .putExtra(SystemLinkAppDetailActivity.EXTRA_APP_LABEL, app.label),
                                )
                            },
                            onAppEnabledChange = { enabled ->
                                toggleSystemLinkApp(context, systemLinkRepository, systemLinkUserId, app, enabled) { apps ->
                                    systemLinkApps = apps
                                }
                            },
                        )
                    }
                }
            } else if (filteredCategoryRules.isEmpty()) {
                item {
                    // 空是因为「筛掉了」还是「本来没有」要分开说，否则像是规则丢了
                    if (quickFilter == RuleQuickFilter.All) {
                        EmptyRulesCard(selectedCategory)
                    } else {
                        EmptyTextBlock(
                            title = stringResource(R.string.rule_filter_empty),
                            summary = stringResource(R.string.rule_filter_empty_hint),
                        )
                    }
                }
            } else if (!sortMode) {
                // 分组视图：类别 → 平台分组 → 组内规则（组内顺序即优先级，第一条生效）
                // 菜单栏模式下只渲染当前大类，其余情况按大类优先级依次平铺
                val categoriesToRender = if (groupMenuMode) {
                    listOfNotNull(activeGroupCategory)
                } else {
                    sortedGroupCategories
                }
                categoriesToRender.forEach { category ->
                    val groupsHere = groupConfig.groups
                        .filter { it.categoryId == category.id }
                        .sortedBy { it.sort }
                        .filter { groupBuckets[it.id]?.isNotEmpty() == true }
                    if (groupsHere.isEmpty() && groupMenuMode) {
                        item(key = "grp_menu_empty") {
                            Text(
                                text = stringResource(R.string.rule_group_empty),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                            )
                        }
                    }
                    if (groupsHere.isNotEmpty()) {
                        var ruleOrdinal = 0
                        if (!groupMenuMode) {
                            item(key = "cat_${category.id}") {
                                RuleCategoryHeader(
                                    name = (categoryOrdinals[category.id]?.let { "$it、" } ?: "") + category.name,
                                )
                            }
                        }
                        // 有优先级链的分组排在前面，单 App 的分组排在后面；
                        // 每个分组占一张卡片，块与块之间留空隙，这样一屏里能看清「哪几行是一件事」
                        val orderedGroups = groupsHere
                            .map { group -> group to groupBuckets[group.id].orEmpty().effectivePriorities().size }
                            .sortedByDescending { it.second }
                            .map { it.first }
                        orderedGroups.forEachIndexed { groupIndex, group ->
                            val groupRules = groupBuckets[group.id].orEmpty()
                            val tiers = groupRules.effectivePriorities()
                            // 同一层里指向同一个 App 的多条正则规则合并成一条显示
                            val cells = buildAppCells(groupRules, tiers) { rule -> appLabel(context, rule) }
                            val tierCount = cells.map { it.tier }.distinct().size
                            val firstTierCells = cells.filter { it.tier == 1 }
                            val firstTierLabel = buildString {
                                append(firstTierCells.take(2).joinToString("、") { it.label })
                                if (firstTierCells.size > 2) append(" 等 ").append(firstTierCells.size).append(" 个")
                            }
                            val singleApp = tierCount == 1 && cells.size == 1
                            // 编号在块外先算好：块内的组合发生在懒加载阶段，读同一个 var 会全读成最终值
                            val ordinalStart = ruleOrdinal + 1
                            ruleOrdinal += cells.size
                            item(key = "blk_${group.id}") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (groupIndex > 0) 10.dp else 0.dp),
                                ) {
                                    Card {
                                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = CardInnerPadding, vertical = 8.dp)) {
                                            if (!singleApp) {
                                                RuleGroupHeader(
                                                    number = null,
                                                    name = group.name,
                                                    count = cells.size,
                                                    firstTargetLabel = firstTierLabel,
                                                    effectivePackage = firstTierCells.firstOrNull()?.packageName.orEmpty(),
                                                    onChangeAppClick = {
                                                        priorityGroupId = group.id
                                                        showPriorityDialog = true
                                                    },
                                                )
                                            }
                                            var lastTier = -1
                                            cells.forEachIndexed { index, cell ->
                                                val tier = cell.tier
                                                // 首选那层不再单独起标题：组标题已经写了「首选 云取」，
                                                // 只需要在下面这批备选前面点一句，层级就够清楚
                                                if (cells.size > 1 && tier != lastTier) {
                                                    lastTier = tier
                                                    if (tier > 1) {
                                                        val sameTierCount = cells.count { it.tier == tier }
                                                        RuleTierHeader(
                                                            label = stringResource(R.string.rule_tier_alternates),
                                                            detail = if (sameTierCount > 1) {
                                                                stringResource(R.string.rule_priority_tier_candidates, sameTierCount)
                                                            } else {
                                                                ""
                                                            },
                                                        )
                                                    }
                                                }
                                                GroupCellRow(
                                                    ordinal = ordinalStart + index,
                                                    cell = cell,
                                                    tier = tier,
                                                    hitCountOf = { target -> usageCounts[target.id] ?: 0 },
                                                    conflictLabel = if (cell.rules.any { it.id in conflictRuleIds }) {
                                                        stringResource(R.string.rule_conflict_badge)
                                                    } else {
                                                        ""
                                                    },
                                                    batchMode = batchMode,
                                                    selectedIds = selectedRuleIds,
                                                    expanded = expandedCellKey == groupCellKey(group.id, cell),
                                                    onToggleSelection = { ids -> selectedRuleIds = toggleSelection(selectedRuleIds, ids) },
                                                    onToggleExpand = {
                                                        val cellKey = groupCellKey(group.id, cell)
                                                        expandedCellKey = if (expandedCellKey == cellKey) "" else cellKey
                                                    },
                                                    onOpenRule = { rule -> openRuleEditor(context, rule) },
                                                    onEnabledRulesChange = { targetRules, enabled ->
                                                        targetRules.forEach { repository.setRuleEnabled(it.id, enabled) }
                                                        rules = repository.readRules()
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredCategoryRules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        selected = rule.id in selectedRuleIds,
                        selectionMode = batchMode,
                        sortMode = sortMode,
                        hitCount = usageCounts[rule.id] ?: 0,
                        badgeText = if (rule.id in conflictRuleIds) stringResource(R.string.rule_conflict_badge) else null,
                        dragging = draggingRuleId == rule.id,
                        dragOffsetY = if (draggingRuleId == rule.id) {
                            dragTotalOffsetY - dragMovedSteps * (ruleItemStepPx.takeIf { it > 0f } ?: fallbackRuleItemStepPx)
                        } else {
                            0f
                        },
                        modifier = Modifier
                            .onGloballyPositioned { coordinates ->
                                if (coordinates.size.height > 0) ruleItemStepPx = coordinates.size.height + itemSpacingPx
                            }
                            .let { cardModifier -> if (draggingRuleId == rule.id) cardModifier else cardModifier.animateItem() },
                        onEnabledChange = { enabled ->
                            repository.setRuleEnabled(rule.id, enabled)
                            rules = repository.readRules()
                        },
                        onEditClick = {
                            context.startActivity(
                                Intent(context, RuleEditorActivity::class.java)
                                    .putExtra(RuleEditorActivity.EXTRA_RULE_ID, rule.id)
                                    .putExtra(RuleEditorActivity.EXTRA_CATEGORY, rule.category.value),
                            )
                        },
                        onLongClick = {
                            // 长按同一条可取消，不再只加不减
                            selectedRuleIds = if (rule.id in selectedRuleIds) {
                                selectedRuleIds - rule.id
                            } else {
                                selectedRuleIds + rule.id
                            }
                        },
                        onSelectionToggle = {
                            selectedRuleIds = if (rule.id in selectedRuleIds) {
                                selectedRuleIds - rule.id
                            } else {
                                selectedRuleIds + rule.id
                            }
                        },
                        onDragStart = {
                            draggingRuleId = rule.id
                            dragTotalOffsetY = 0f
                            dragMovedSteps = 0
                        },
                        onDrag = { deltaY -> dragRule(rule.id, deltaY) },
                        onDragEnd = {
                            persistSorting()
                            draggingRuleId = null
                            dragTotalOffsetY = 0f
                            dragMovedSteps = 0
                        },
                    )
                }
            }
            }
        }

        if (showAddRuleDialog) {
            // 原来是一枚悬浮 +，不管放哪个角都会盖住列表里的开关；改成弹窗后列表整列可点
            OverlayDialog(
                title = stringResource(R.string.action_add_rule),
                summary = stringResource(R.string.rule_add_dialog_summary),
                show = showAddRuleDialog,
                onDismissRequest = { showAddRuleDialog = false },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedCategory == RulePageCategory.Detail || selectedCategory == RulePageCategory.Link) {
                        TextButton(
                            text = stringResource(R.string.rule_menu_browser),
                            onClick = {
                                showAddRuleDialog = false
                                context.startActivity(Intent(context, RuleBrowserActivity::class.java))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = stringResource(R.string.rule_menu_new_link),
                            onClick = {
                                showAddRuleDialog = false
                                context.startActivity(
                                    Intent(context, RuleEditorActivity::class.java)
                                        .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Link.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (selectedCategory == RulePageCategory.Detail) {
                        TextButton(
                            text = stringResource(R.string.rule_menu_new_text),
                            onClick = {
                                showAddRuleDialog = false
                                context.startActivity(
                                    Intent(context, RuleEditorActivity::class.java)
                                        .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Text.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = stringResource(R.string.rule_menu_new_express),
                            onClick = {
                                showAddRuleDialog = false
                                context.startActivity(
                                    Intent(context, RuleEditorActivity::class.java)
                                        .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Express.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showAddRuleDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        resolvingUrl?.let { url ->
            HiddenWebViewResolver(
                url = url,
                onResolved = { resolvedUrl ->
                    resolvingUrl = null
                    val rule = resolvingRule
                    resolvingRule = null
                    val intent = RuleTarget(
                        type = if (resolvedUrl.startsWith("intent://", true)) RuleTargetType.Intent else RuleTargetType.Url,
                        template = resolvedUrl,
                        packageName = if (resolvedUrl.startsWith("intent://", true)) "" else rule?.target?.packageName.orEmpty(),
                    ).toIntent(emptyMap())
                    resultText = context.getString(R.string.rule_result_webview_resolved, resolvedUrl)
                    runCatching { context.startActivity(intent) }
                        .onFailure { resultText = context.getString(R.string.rule_result_launch_failed, it.message) }
                },
                onTimeout = {
                    val rule = resolvingRule
                    resolvingUrl = null
                    resolvingRule = null
                    if (rule == null) {
                        resultText = context.getString(R.string.rule_result_webview_no_jump)
                    } else {
                        val intent = RuleTarget(
                            type = RuleTargetType.Url,
                            template = url,
                            packageName = rule.target.packageName,
                        ).toIntent(emptyMap())
                        resultText = context.getString(R.string.rule_result_webview_fallback, intent.data)
                        runCatching { context.startActivity(intent) }
                            .onFailure { resultText = context.getString(R.string.rule_result_launch_failed, it.message) }
                    }
                },
                onPageLoaded = {
                    context.toast(R.string.rule_toast_page_loaded)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
            )
        }

        // 首选应用 / 优先级目录：同一优先级可以放多个 App（含同一个 App 的多条正则），点一下就能提到第一优先级
        val priorityGroup = priorityGroupId?.let { id -> groupConfig.groups.firstOrNull { it.id == id } }
        val priorityRules = priorityGroupId?.let { id -> rules.filter { it.groupKey == id } }.orEmpty()
        val priorityTiers = priorityRules.effectivePriorities()
        val priorityCells = buildAppCells(priorityRules, priorityTiers) { rule -> appLabel(context, rule) }
        WindowDialog(
            title = stringResource(R.string.rule_priority_title),
            summary = priorityGroup?.let { stringResource(R.string.rule_priority_summary, it.name) }.orEmpty(),
            show = showPriorityDialog,
            onDismissRequest = { showPriorityDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.rule_priority_hint),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    var lastTier = -1
                    priorityCells.forEachIndexed { index, cell ->
                        val tier = cell.tier
                        if (tier != lastTier) {
                            lastTier = tier
                            val sameTierCount = priorityCells.count { it.tier == tier }
                            item(key = "pri_tier_$tier") {
                                RuleTierHeader(
                                    label = priorityTierLabel(tier),
                                    detail = if (sameTierCount > 1) {
                                        stringResource(R.string.rule_priority_tier_candidates, sameTierCount)
                                    } else {
                                        ""
                                    },
                                )
                            }
                        }
                        item(key = "pri_row_${cell.rules.first().id}") {
                            RuleTocRow(
                                numberLabel = (index + 1).toString(),
                                title = cell.label,
                                supporting = if (cell.rules.size > 1) {
                                    stringResource(
                                        R.string.rule_app_rules_count,
                                        cell.packageName,
                                        cell.rules.size,
                                    )
                                } else {
                                    cell.packageName
                                },
                                trailingLabel = if (tier == 1) {
                                    stringResource(R.string.rule_priority_current)
                                } else {
                                    stringResource(R.string.rule_priority_set_first)
                                },
                                trailingHighlight = tier == 1,
                                enabled = cell.rules.any { it.enabled },
                                tierIndent = (tier - 1).coerceIn(0, 3),
                                onClick = {
                                    val groupId = priorityGroupId
                                    if (groupId != null) {
                                        val changed = repository.setAppFirstPriority(groupId, cell.packageName)
                                        rules = repository.readRules()
                                        context.toast(context.getString(
                                                if (changed) R.string.rule_toast_priority_set else R.string.rule_toast_priority_already,
                                                cell.label,
                                            ))
                                    }
                                },
                                onLongClick = {},
                                onEnabledChange = { checked ->
                                    cell.rules.forEach { repository.setRuleEnabled(it.id, checked) }
                                    rules = repository.readRules()
                                },
                            )
                        }
                    }
                }
                TextButton(
                    text = stringResource(R.string.rule_priority_add_variant),
                    onClick = {
                        addingVariantForGroupId = priorityGroupId
                        showPriorityDialog = false
                        showPackagePicker = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = stringResource(R.string.rule_priority_replace_all),
                    onClick = {
                        addingVariantForGroupId = null
                        pickingGroupId = priorityGroupId
                        showPriorityDialog = false
                        showPackagePicker = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showPriorityDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        WindowDialog(
            title = stringResource(R.string.rule_duplicate_dialog_title),
            summary = stringResource(R.string.rule_duplicate_dialog_summary, duplicateExtras.size),
            show = showDuplicateDialog,
            onDismissRequest = { showDuplicateDialog = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showDuplicateDialog = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.rule_duplicate_disable),
                    onClick = {
                        // 先取快照：停用后 duplicateExtras 会立刻重算成空集，toast 就没数字了
                        val target = duplicateExtras
                        repository.setRulesEnabled(target, false)
                        rules = repository.readRules()
                        showDuplicateDialog = false
                        context.toast(context.getString(R.string.rule_duplicate_disabled, target.size))
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = stringResource(R.string.rule_duplicate_delete),
                    onClick = {
                        val target = duplicateExtras
                        repository.deleteRules(target)
                        rules = repository.readRules()
                        showDuplicateDialog = false
                        context.toast(context.getString(R.string.rule_duplicate_deleted, target.size))
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                )
            }
        }

        WindowDialog(
            title = stringResource(R.string.rule_dialog_delete_title),
            summary = stringResource(R.string.rule_dialog_delete_summary, selectedRuleIds.size),
            show = showDeleteDialog,
            onDismissRequest = { showDeleteDialog = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showDeleteDialog = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_confirm),
                    onClick = {
                        repository.deleteRules(selectedRuleIds)
                        selectedRuleIds = emptySet()
                        rules = repository.readRules()
                        showDeleteDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                )
            }
        }

        PackagePickerDialog(
            show = showPackagePicker,
            title = stringResource(R.string.rule_package_picker_title),
            onDismissRequest = {
                showPackagePicker = false
                pickingGroupId = null
            },
            onPick = { pickedPackage ->
                val variantGroupId = addingVariantForGroupId
                val groupId = pickingGroupId
                showPackagePicker = false
                pickingGroupId = null
                addingVariantForGroupId = null
                if (variantGroupId != null) {
                    // 补充候选应用：复制组首规则的匹配条件，只换目标包名，插到第一优先级末尾
                    val groupName = groupConfig.groups.firstOrNull { it.id == variantGroupId }?.name.orEmpty()
                    val shortPackage = pickedPackage.substringAfterLast('.')
                    val variantName = if (groupName.isBlank()) shortPackage else "$groupName（$shortPackage）"
                    val variant = repository.addGroupVariant(variantGroupId, pickedPackage, variantName)
                    rules = repository.readRules()
                    priorityGroupId = variantGroupId
                    showPriorityDialog = variant != null
                    context.toast(context.getString(
                            if (variant != null) R.string.rule_toast_variant_added else R.string.rule_toast_variant_exists,
                            pickedPackage,
                        ))
                } else {
                    val changed = if (groupId != null) {
                        repository.replacePackageByGroup(groupId, pickedPackage)
                    } else {
                        repository.replaceTargetPackage(selectedRuleIds, pickedPackage)
                    }
                    rules = repository.readRules()
                    selectedRuleIds = emptySet()
                    context.toast(context.getString(R.string.rule_toast_package_replaced, changed))
                }
            },
        )
        }

        WindowDialog(
            title = stringResource(R.string.rule_dialog_move_group_title),
            summary = stringResource(R.string.rule_dialog_move_group_summary, selectedRuleIds.size),
            show = showMoveGroupDialog,
            onDismissRequest = { showMoveGroupDialog = false },
        ) {
            val dialogCategories = remember(groupConfig) {
                groupConfig.categories.sortedBy { it.sort }.filter { category ->
                    groupConfig.groups.any { it.categoryId == category.id }
                }
            }
            // 一级选分类，二级选分组；两级都要有可见的选中反馈，不能点的东西保持匿名文本
            var pickedCategoryId by remember(showMoveGroupDialog) {
                mutableStateOf(dialogCategories.firstOrNull()?.id)
            }
            var pickedGroupId by remember(showMoveGroupDialog) { mutableStateOf<String?>(null) }
            val pickedGroups = groupConfig.groups
                .filter { it.categoryId == pickedCategoryId }
                .sortedBy { it.sort }
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    dialogCategories.forEach { category ->
                        val picked = category.id == pickedCategoryId
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(ChipCornerRadius))
                                .background(
                                    if (picked) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    },
                                )
                                .clickable {
                                    pickedCategoryId = category.id
                                    pickedGroupId = null
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = category.name,
                                style = MiuixTheme.textStyles.body2,
                                color = if (picked) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    if (pickedGroups.isEmpty()) {
                        item(key = "mv_empty") {
                            Text(
                                text = stringResource(R.string.rule_dialog_move_group_empty),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                            )
                        }
                    }
                    items(pickedGroups, key = { "mv_grp_${it.id}" }) { group ->
                        val picked = group.id == pickedGroupId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(RowHighlightRadius))
                                .background(
                                    if (picked) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { pickedGroupId = if (picked) null else group.id }
                                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = group.name,
                                style = MiuixTheme.textStyles.headline1,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Checkbox(
                                state = if (picked) ToggleableState.On else ToggleableState.Off,
                                onClick = { pickedGroupId = if (picked) null else group.id },
                            )
                        }
                    }
                }
                TextButton(
                    text = stringResource(R.string.rule_dialog_move_group_apply),
                    onClick = {
                        val targetId = pickedGroupId
                        if (targetId != null) {
                            val targetName = groupConfig.groups.firstOrNull { it.id == targetId }?.name.orEmpty()
                            repository.assignGroup(selectedRuleIds, targetId)
                            rules = repository.readRules()
                            selectedRuleIds = emptySet()
                            showMoveGroupDialog = false
                            context.toast(context.getString(R.string.rule_toast_group_moved, targetName))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = stringResource(R.string.rule_dialog_new_group_hint),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.rule_dialog_new_group_action),
                    onClick = {
                        val name = newGroupName.trim()
                        if (name.isNotEmpty() && selectedRuleIds.isNotEmpty()) {
                            val groupId = "custom.${System.currentTimeMillis()}"
                            // 新建的分组归到当前选中的分类下，行为可预期
                            val targetCategoryId = pickedCategoryId
                                ?: groupConfig.categories.lastOrNull()?.id
                                ?: "other"
                            val maxSort = groupConfig.groups.filter { it.categoryId == targetCategoryId }
                                .maxOfOrNull { it.sort } ?: 0
                            val updated = groupConfig.copy(
                                groups = groupConfig.groups + io.github.hypercopy.data.rules.RuleGroupDef(
                                    id = groupId,
                                    name = name,
                                    categoryId = targetCategoryId,
                                    sort = maxSort + 1,
                                ),
                            )
                            groupRepository.persist(updated)
                            groupConfig = updated
                            repository.assignGroup(selectedRuleIds, groupId)
                            rules = repository.readRules()
                            selectedRuleIds = emptySet()
                            newGroupName = ""
                            showMoveGroupDialog = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showMoveGroupDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

    WindowDialog(
        title = stringResource(R.string.rule_dialog_import_title),
        summary = stringResource(R.string.rule_dialog_import_summary),
        show = showImportDialog,
        onDismissRequest = onDismissImportDialog,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = importText,
                onValueChange = { importText = it },
                label = stringResource(R.string.rule_dialog_import_hint),
                maxLines = 15,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.rule_dialog_import_pick_file),
                onClick = {
                    importFileLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissImportDialog,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_import_rule),
                    onClick = {
                        runCatching {
                            val plan = RuleTransfer.planImport(importText)
                            if (plan.rules.isEmpty()) error(context.getString(R.string.rule_import_empty))
                            val counts = RuleTransfer.countImport(plan, repository.readRules())
                            // 一条都不需要改的时候不用再弹一次确认，直接用一句提示收尾
                            if (counts.added == 0 && counts.updated == 0) {
                                context.toast(context.getString(R.string.rule_import_all_same, counts.unchanged))
                                return@runCatching
                            }
                            pendingImportPlan = plan
                            pendingImportCounts = counts
                            // 输入框里的内容留着：确认框点了取消，重新打开导入还能接着用
                            onDismissImportDialog()
                        }.onFailure {
                            context.toast(context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 增量导入的确认框：把「覆盖 / 新增 / 不动」三个数字先摆出来，再让用户决定
    val importPlan = pendingImportPlan
    val importCounts = pendingImportCounts
    if (importPlan != null && importCounts != null) {
        WindowDialog(
            title = stringResource(R.string.rule_import_confirm_title),
            summary = stringResource(
                R.string.rule_import_confirm_summary,
                importCounts.updated,
                importCounts.added,
                importCounts.unchanged,
            ),
            show = true,
            onDismissRequest = {
                pendingImportPlan = null
                pendingImportCounts = null
            },
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.rule_import_confirm_note),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = {
                            pendingImportPlan = null
                            pendingImportCounts = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.rule_import_confirm_action),
                        onClick = {
                            runCatching { repository.importRules(importPlan.rules) }
                                .onSuccess { result ->
                                    rules = repository.readRules()
                                    importText = ""
                                    pendingImportPlan = null
                                    pendingImportCounts = null
                                    val message = if (importPlan.skipped.isEmpty()) {
                                        context.getString(
                                            R.string.rule_toast_import_summary,
                                            result.added,
                                            result.updated,
                                            result.unchanged,
                                        )
                                    } else {
                                        context.getString(
                                            R.string.rule_toast_import_summary_skipped,
                                            result.added,
                                            result.updated,
                                            result.unchanged,
                                            importPlan.skipped.size,
                                        )
                                    }
                                    context.toastLong(message)
                                }
                                .onFailure {
                                    pendingImportPlan = null
                                    pendingImportCounts = null
                                    context.toast(
                                        context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()),
                                    )
                                }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    WindowDialog(
        title = stringResource(R.string.rule_dialog_export_title),
        summary = stringResource(R.string.rule_dialog_export_summary, rules.size),
        show = showExportDialog,
        onDismissRequest = onDismissExportDialog,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = stringResource(R.string.rule_dialog_export_save),
                onClick = {
                    onDismissExportDialog()
                    exportLauncher.launch(RuleTransfer.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = stringResource(R.string.rule_dialog_export_copy),
                onClick = {
                    val content = RuleTransfer.exportBundle(repository.readRules())
                    val copied = AppClipboard.copyVerified(
                        context = context,
                        text = content,
                        label = context.getString(R.string.action_export_rules),
                    )
                    onDismissExportDialog()
                    context.toast(if (copied) R.string.rule_toast_exported else R.string.clipboard_copy_failed)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismissExportDialog,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 合并行（同一 App 的多条规则）在展开状态里用的唯一键。 */
private fun groupCellKey(groupId: String, cell: RuleAppCell): String =
    "$groupId|${cell.packageName}|${cell.tier}"

/** 合并行要么整条选中、要么整条取消，避免出现没法表达的半选状态。 */
private fun toggleSelection(selected: Set<String>, ids: Set<String>): Set<String> =
    if (ids.all { it in selected }) selected - ids else selected + ids

private fun openRuleEditor(context: Context, rule: RuleConfig) {
    context.startActivity(
        Intent(context, RuleEditorActivity::class.java)
            .putExtra(RuleEditorActivity.EXTRA_RULE_ID, rule.id)
            .putExtra(RuleEditorActivity.EXTRA_CATEGORY, rule.category.value),
    )
}

/**
 * 分组视图里的一行（可能代表同一 App 的多条规则）。
 *
 * 优先级链和「单 App 分组」卡片共用这一个实现，两种容器的行长得完全一样，
 * 缩进、点线、展开子行的行为不会因为换了容器而漂移。
 */
@Composable
private fun GroupCellRow(
    ordinal: Int,
    cell: RuleAppCell,
    tier: Int,
    hitCountOf: (RuleConfig) -> Int,
    conflictLabel: String,
    batchMode: Boolean,
    selectedIds: Set<String>,
    expanded: Boolean,
    onToggleSelection: (Set<String>) -> Unit,
    onToggleExpand: () -> Unit,
    onOpenRule: (RuleConfig) -> Unit,
    onEnabledRulesChange: (List<RuleConfig>, Boolean) -> Unit,
) {
    val cellIds = cell.rules.map { it.id }.toSet()
    Column(modifier = Modifier.fillMaxWidth()) {
        RuleTocRow(
            numberLabel = ordinal.toString(),
            title = cell.label,
            supporting = if (cell.rules.size > 1) {
                stringResource(R.string.rule_app_rules_count, cell.packageName, cell.rules.size)
            } else {
                cell.packageName
            },
            // 组标题已经写了「首选 云取」，这一行不再重复标一遍：编号 1 就是它的顺序
            trailingLabel = conflictLabel,
            trailingHighlight = false,
            enabled = cell.rules.any { it.enabled },
            hitCount = cell.rules.sumOf(hitCountOf),
            // 不再按层级缩进：包名本来就长，右移 26dp 只会让它更早被截断，顺序交给编号
            tierIndent = 0,
            selected = cell.rules.any { it.id in selectedIds },
            selectionMode = batchMode,
            expandable = cell.rules.size > 1,
            expanded = expanded,
            onClick = {
                // 合并行先展开看全部规则，展开后再点才进编辑
                if (cell.rules.size > 1) onToggleExpand() else onOpenRule(cell.rules.first())
            },
            onLongClick = { onToggleSelection(cellIds) },
            onSelectionToggle = { onToggleSelection(cellIds) },
            onEnabledChange = { enabled -> onEnabledRulesChange(cell.rules, enabled) },
        )
        if (expanded) {
            cell.rules.forEachIndexed { index, child ->
                RuleTocRow(
                    numberLabel = "$ordinal.${index + 1}",
                    title = child.name,
                    // 同一 App 的多条规则靠触发正则区分，折成一行显示最容易认
                    supporting = child.triggerPatterns().firstOrNull().orEmpty(),
                    trailingLabel = "",
                    trailingHighlight = false,
                    enabled = child.enabled,
                    hitCount = hitCountOf(child),
                    tierIndent = 0,
                    selected = child.id in selectedIds,
                    selectionMode = batchMode,
                    onClick = { onOpenRule(child) },
                    onLongClick = { onToggleSelection(setOf(child.id)) },
                    onSelectionToggle = { onToggleSelection(setOf(child.id)) },
                    onEnabledChange = { enabled -> onEnabledRulesChange(listOf(child), enabled) },
                )
            }
        }
    }
}

/** 规则快筛的四档：默认全看，另外三档分别是停用、启用、重复。 */
private enum class RuleQuickFilter(val labelRes: Int) {
    All(R.string.rule_filter_all),
    Enabled(R.string.rule_filter_enabled),
    Disabled(R.string.rule_filter_disabled),
    Duplicated(R.string.rule_filter_duplicate),
}

/**
 * 搜索框下面那排快筛胶囊。
 *
 * 直接复用 [CategoryChip]：这里以前另写了一套「主色底 + 百分比圆角」的胶囊，
 * 和正上方的分组胶囊一对比，高度差 2dp、配色也是两套语言。
 */
@Composable
private fun QuickFilterRow(selected: RuleQuickFilter, onSelect: (RuleQuickFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RuleQuickFilter.entries.forEach { filter ->
            CategoryChip(
                text = stringResource(filter.labelRes),
                selected = filter == selected,
                onClick = { onSelect(filter) },
            )
        }
    }
}
/**
 * 规则是否命中搜索词。
 *
 * 只比名称和包名太窄：用户想找「bilibili://」这种链接格式、想按「网盘」整组找，
 * 或者只记得目标动作，都得能搜出来。
 */
private fun RuleConfig.matchesQuery(query: String, groupName: String?): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    fun String?.hit() = this?.contains(q, ignoreCase = true) ?: false
    return name.hit() ||
        target.packageName.hit() ||
        target.template.hit() ||
        target.action.hit() ||
        matchRegex.hit() ||
        parameterRegex.hit() ||
        groupName.hit() ||
        triggerRegexes.any { it.contains(q, ignoreCase = true) } ||
        extractionRegexes.any { it.contains(q, ignoreCase = true) }
}