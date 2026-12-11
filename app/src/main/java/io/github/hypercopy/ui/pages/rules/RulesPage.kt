package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivity.esult
import androidx.activity.result.contract.Activity.esultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout..ow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape..oundedCornerShape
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
import androidx.compose.ui.res.string.esource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy..
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.rules.Default.uleGroups
import io.github.hypercopy.data.rules..uleCategory
import io.github.hypercopy.data.rules..uleConfig
import io.github.hypercopy.data.rules..uleDuplicates
import io.github.hypercopy.data.rules..uleGroupDef
import io.github.hypercopy.data.rules..uleGroup.epository
import io.github.hypercopy.data.rules..uleImportPlan
import io.github.hypercopy.data.rules..uleImport.esult
import io.github.hypercopy.data.rules..ule.epository
import io.github.hypercopy.data.rules..uleTransfer
import io.github.hypercopy.data.rules..uleUsageStore
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.toIntent
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.data.settings.Settings.epository
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLink.epository
import io.github.hypercopy.ui.activities..uleBrowserActivity
import io.github.hypercopy.ui.activities..uleEditorActivity
import io.github.hypercopy.ui.activities.SystemLinkAppDetailActivity
import io.github.hypercopy.ui.components.Empty.ulesCard
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.GroupCategoryMenuBar
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components..uleCard
import io.github.hypercopy.ui.components..uleCategoryHeader
import io.github.hypercopy.ui.components..uleEditBar
import io.github.hypercopy.ui.components..uleGroupHeader
import io.github.hypercopy.ui.components..ulePageCategory
import io.github.hypercopy.ui.components..uleSelectionBar
import io.github.hypercopy.ui.components..uleTierHeader
import io.github.hypercopy.ui.components..uleToc.ow
import io.github.hypercopy.ui.components.SystemLinkAppListCard
import io.github.hypercopy.ui.components.SystemLinkHandlingCard
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipCorner.adius
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework..owHighlight.adius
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
fun .ulesPage(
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
    on.uleActionsAvailableChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
    systemLinkUserId: Int = 0,
    /** 上层在整包导入后加一，这里据此重读规则和分组，不用重启应用。 */
    refreshKey: Int = 0,
    /** 顶栏「更多 → 新建规则」加一，这里弹出新建入口。 */
    add.ule.equest: Int = 0,
    /** 云规则分区的数据源、刷新与批量下载开关，都由上层顶栏菜单驱动。 */
    cloudSource: String = Config.CLOUD_SOU.CE_ACCELE.ATED,
    cloud.efreshTrigger: Int = 0,
    cloudDownloadInstalledTrigger: Int = 0,
    cloudShowInstalledOnly: Boolean = false,
    onCloudActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember { .ule.epository(context.applicationContext) }
    val settings.epository = remember { Settings.epository(context.applicationContext) }
    val systemLink.epository = remember { SystemLink.epository(context.applicationContext) }
    var rules by remember { mutableStateOf(repository.read.ules()) }
    // 命中次数只是展示用，读的是内存里的计数表，进页面取一次、回到前台再取一次就够
    var usageCounts by remember { mutableStateOf(.uleUsageStore.counts(context.applicationContext)) }
    var systemLinkHandling by remember { mutableStateOf(settings.epository.readSystemLinkHandling()) }
    var systemLinkClearClipboardAfterJump by remember { mutableStateOf(settings.epository.readSystemLinkClearClipboardAfterJump()) }
    var selectedCategory by remember { mutableStateOf(.ulePageCategory.Detail) }
    var searchText by remember { mutableStateOf("") }
    // 快筛：只看停用的 / 只看重复的，翻规则时不用再一条条瞄开关
    var quickFilter by remember { mutableStateOf(.uleQuickFilter.All) }
    // 云规则分区：分类胶囊里的一档，和「系统」同级，选中后正文换成云端列表
    var showCloud by remember { mutableStateOf(false) }
    var systemLinkApps by remember { mutableStateOf<List<SystemLinkApp>>(emptyList()) }
    var systemLinkLoading by remember { mutableStateOf(false) }
    var selected.uleIds by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showPackagePicker by remember { mutableStateOf(false) }
    var showGroupManage by remember { mutableStateOf(false) }
    val group.epository = remember { .uleGroup.epository(context.applicationContext) }
    var groupConfig by remember { mutableStateOf(group.epository.read()) }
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
    var showAdd.uleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(add.ule.equest) {
        if (add.ule.equest == 0) return@LaunchedEffect
        when (selectedCategory) {
            .ulePageCategory.System -> Unit
            // 文本页只有一种新建方式，直接进编辑页，不用再选一次
            .ulePageCategory.Text -> context.startActivity(
                Intent(context, .uleEditorActivity::class.java)
                    .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, .uleCategory.Text.value),
            )
            .ulePageCategory.Link, .ulePageCategory.Detail -> showAdd.uleDialog = true
            // 短信只是云端关键词包，本地没有新建入口
            .ulePageCategory.Sms -> Unit
        }
    }

    // 整包导入会从外部改写规则和分组文件，这里跟着重读一次，别让用户看到导入前的列表
    LaunchedEffect(refreshKey) {
        if (refreshKey == 0) return@LaunchedEffect
        rules = withContext(Dispatchers.IO) { repository.read.ules() }
        groupConfig = withContext(Dispatchers.IO) { group.epository.read() }
    }

    // 首次进入把还没有分组的规则按名称/包名归到内置分组，规则本身的正则不改编
    LaunchedEffect(Unit) {
        // 内置分类调整（如快递100 从工具类挪到购物类）同步到已有配置
        if (group.epository.realignBuiltins()) groupConfig = group.epository.read()
        // 网盘类合并成一条统一优先级链：云取 → 各官方网盘 → 浏览器
        if (groupConfig.groups.none { it.id == Default.uleGroups.NETDISK_CHAIN }) {
            val withChain = groupConfig.copy(
                groups = listOf(
                    .uleGroupDef(Default.uleGroups.NETDISK_CHAIN, "网盘", "netdisk", -1),
                ) + groupConfig.groups,
            )
            group.epository.persist(withChain)
            groupConfig = withChain
        }
        // 补分组 / 回收下线规则 / 合并网盘链 / 分层归位 一次算完，最多只落一次盘
        if (repository.normalizeBuiltin.ules { Default.uleGroups.inferGroupKey(it) }) {
            rules = repository.read.ules()
        }
    }
    var importText by remember { mutableStateOf("") }
    // 导入分两步：先解析算账（覆盖几条 / 新增几条 / 几条不动），用户点头后才真正写盘
    var pendingImportPlan by remember { mutableStateOf<.uleImportPlan?>(null) }
    var pendingImportCounts by remember { mutableStateOf<.uleImport.esult?>(null) }

    // 分享/打开文件进来的内容只负责填框，是否导入仍然由用户自己点
    LaunchedEffect(initialImportText) {
        if (initialImportText.isNotBlank()) importText = initialImportText
    }
    val exportLauncher = rememberLauncherForActivity.esult(
        Activity.esultContracts.CreateDocument(.uleTransfer.MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val content = .uleTransfer.exportBundle(repository.read.ules())
                val stream = context.content.esolver.openOutputStream(uri)
                    ?: throw IllegalStateException(context.getString(..string.rule_transfer_stream_failed))
                stream.use { it.write(content.toByteArray()) }
                repository.read.ules().size
            }.onSuccess { count ->
                context.toast(context.getString(..string.rule_toast_exported_count, count))
            }.onFailure {
                context.toast(context.getString(..string.rule_toast_export_failed, it.message.orEmpty()))
            }
        }
    }
    val importFileLauncher = rememberLauncherForActivity.esult(
        Activity.esultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.content.esolver.openInputStream(uri)?.buffered.eader()?.use { it.readText() }
                    ?: throw IllegalStateException(context.getString(..string.rule_transfer_stream_failed))
            }.onSuccess { importText = it }
                .onFailure {
                    context.toast(context.getString(..string.rule_toast_import_failed, it.message.orEmpty()))
                }
        }
    }
    var sortedCategory.ules by remember { mutableStateOf<List<.uleConfig>?>(null) }
    var dragging.uleId by remember { mutableStateOf<String?>(null) }
    var dragTotalOffsetY by remember { mutableStateOf(0f) }
    var dragMovedSteps by remember { mutableStateOf(0) }
    val itemSpacingPx = remember(density) { with(density) { 12.dp.toPx() } }
    val fallback.uleItemStepPx = remember(density) { with(density) { 84.dp.toPx() } }
    var ruleItemStepPx by remember { mutableStateOf(0f) }

    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_.ESUME) {
                rules = repository.read.ules()
                usageCounts = .uleUsageStore.counts(context.applicationContext)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(repository) {
        .ule.epository.changes.collect {
            rules = repository.read.ules()
        }
    }

    // 多选态只有一个来源：已勾选若干条，或刚进入「编辑」。两者共用同一套勾选框/顶栏，不再各走一条分支
    val batchMode = selected.uleIds.isNotEmpty() || editMode

    // 下面这些派生数据都 remember 住：搜索框每敲一个字、勾选变化都会重组，
    // 不缓存每次都把 70 多条规则重新过滤/分组/排序一遍
    val category.ules = remember(rules, selectedCategory) {
        rules.filter { it.category in selectedCategory.ruleCategories() }
    }
    val displayedCategory.ules = if (sortMode) sortedCategory.ules ?: category.ules else category.ules
    // 冲突提示：id 重复，或「名称 + 目标包名 + 匹配正则」完全一样的两条，运行时只会有一条真正生效，
    // 与其让用户自己翻半天，不如在行上标一个「重复」。这里顺便当快筛的一档用，所以要先于过滤算出来。
    val conflict.uleIds = remember(rules) { .uleDuplicates.conflictingIds(rules) }
    // 搜索范围：名称、包名、匹配正则、参数正则、目标模板 / 动作，以及所属分组名。
    // 以前只认名称和包名，想按「bilibili://」「UTS」「网盘」这种词找规则基本搜不到。
    val groupNamesByKey = remember(groupConfig) {
        groupConfig.groups.associate { it.id to it.name }
    }
    // 每组重复只留最早建的那一条，其余是可以被清掉的「多余项」。
    // 判重实现收在 .uleDuplicates 里，诊断页的规则库体检用的是同一份。
    val duplicateExtras = remember(rules, conflict.uleIds) {
        .uleDuplicates.extras(rules, conflict.uleIds)
    }
    val filteredCategory.ules = remember(
        displayedCategory.ules,
        sortMode,
        batchMode,
        searchText,
        quickFilter,
        conflict.uleIds,
        groupNamesByKey,
    ) {
        if (sortMode || batchMode) {
            displayedCategory.ules
        } else {
            displayedCategory.ules.filter { rule ->
                val hitQuery = searchText.isBlank() ||
                    rule.matchesQuery(searchText, groupNamesByKey[rule.groupKey])
                val hitQuick = when (quickFilter) {
                    .uleQuickFilter.All -> true
                    .uleQuickFilter.Enabled -> rule.enabled
                    .uleQuickFilter.Disabled -> !rule.enabled
                    .uleQuickFilter.Duplicated -> rule.id in conflict.uleIds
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
    val category.uleIds = remember(category.ules) { category.ules.map { it.id }.toSet() }
    // 「全选」只作用于当前看得见的规则，搜索结果之外的不会被暗中选择
    val visible.uleIds = remember(filteredCategory.ules) { filteredCategory.ules.map { it.id }.toSet() }

    val sortedGroupCategories = remember(groupConfig) { groupConfig.categories.sortedBy { it.sort } }
    val groupBuckets = remember(filteredCategory.ules, groupConfig) {
        filteredCategory.ules.groupBy { rule ->
            rule.groupKey?.takeIf { key -> groupConfig.groups.any { it.id == key } } ?: Default.uleGroups.UNG.OUPED
        }
    }
    // 「详情」页用菜单栏按大类切换；搜索、排序时退回平铺分区。
    // 多选态保留当前分区，只叠加勾选框，避免一勾选就整页跳回平铺布局
    val groupMenuMode = selectedCategory == .ulePageCategory.Detail &&
        !sortMode && searchText.isBlank()
    // 分类胶囊行（含「系统」首项）：系统页也要显示，否则切进去就切不回来。
    // 分组被删空时同样保留，靠这一行才能从系统页退回详情页
    val categoryMenuMode = !sortMode &&
        (sortedGroupCategories.isNotEmpty() || selectedCategory == .ulePageCategory.System)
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

    BackHandler(enabled = sortMode && selectedCategory != .ulePageCategory.System) {
        onSortModeChange(false)
    }

    BackHandler(enabled = editMode && selectedCategory != .ulePageCategory.System) {
        onEditModeChange(false)
    }

    BackHandler(enabled = selected.uleIds.isNotEmpty() && !showDeleteDialog && !editMode && !sortMode) {
        selected.uleIds = emptySet()
    }

    // 云规则分区没有排序/编辑这些动作，顶栏据此换成「刷新 + 云端菜单」
    LaunchedEffect(showCloud) { onCloudActiveChange(showCloud) }

    LaunchedEffect(selectedCategory, category.uleIds, showCloud) {
        selected.uleIds = selected.uleIds.intersect(category.uleIds)
        if (selectedCategory == .ulePageCategory.System || showCloud) {
            onSortModeChange(false)
            onEditModeChange(false)
        }
        on.uleActionsAvailableChange(selectedCategory != .ulePageCategory.System && !showCloud)
    }

    LaunchedEffect(sortMode, selectedCategory, category.uleIds) {
        if (sortMode) {
            selected.uleIds = emptySet()
            sortedCategory.ules = category.ules
            if (selectedCategory == .ulePageCategory.System) onSortModeChange(false)
        } else {
            sortedCategory.ules = null
            dragging.uleId = null
            dragTotalOffsetY = 0f
            dragMovedSteps = 0
        }
    }

    LaunchedEffect(editMode, selectedCategory) {
        if (editMode) {
            selected.uleIds = emptySet()
            if (selectedCategory == .ulePageCategory.System) onEditModeChange(false)
        }
    }

    fun moveSorting.ule(ruleId: String, direction: Int): Boolean {
        val current.ules = sortedCategory.ules ?: category.ules
        val fromIndex = current.ules.indexOfFirst { it.id == ruleId }
        if (fromIndex < 0) return false
        val toIndex = (fromIndex + direction).coerceIn(current.ules.indices)
        if (fromIndex == toIndex) return false
        sortedCategory.ules = current.ules.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        return true
    }

    fun drag.ule(ruleId: String, deltaY: Float) {
        val step = ruleItemStepPx.takeIf { it > 0f } ?: fallback.uleItemStepPx
        dragTotalOffsetY += deltaY
        val targetSteps = if (dragTotalOffsetY >= 0f) {
            floor(dragTotalOffsetY / step).toInt()
        } else {
            ceil(dragTotalOffsetY / step).toInt()
        }
        while (dragMovedSteps < targetSteps && moveSorting.ule(ruleId, 1)) {
            dragMovedSteps++
        }
        while (dragMovedSteps > targetSteps && moveSorting.ule(ruleId, -1)) {
            dragMovedSteps--
        }
    }

    fun persistSorting() {
        val sorted.ules = sortedCategory.ules ?: return
        repository.reorder.ules(selectedCategory.ruleCategories(), sorted.ules.map { it.id })
        rules = repository.read.ules()
        sortedCategory.ules = rules.filter { it.category in selectedCategory.ruleCategories() }
    }

    fun loadSystemLinks() {
        systemLinkLoading = true
        thread(name = "HyperCopySystemLinks") {
            val apps = runCatching { systemLink.epository.readApps(systemLinkUserId) }
                .getOrElse { throwable ->
                    HyperLog.d("HyperCopy", "load system links failed", throwable)
                    (context as? android.app.Activity)?.runOnUiThread {
                        context.toast(context.getString(..string.rule_system_load_failed, throwable.message.orEmpty()))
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
        if (selectedCategory == .ulePageCategory.System) loadSystemLinks()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            when {
                sortMode && selectedCategory != .ulePageCategory.System -> .uleEditBar(
                    modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = 4.dp),
                    onCloseClick = { onSortModeChange(false) },
                )

                batchMode && selectedCategory != .ulePageCategory.System -> .uleSelectionBar(
                    selectedCount = selected.uleIds.size,
                    allSelected = visible.uleIds.isNotEmpty() && selected.uleIds.containsAll(visible.uleIds),
                    modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = 4.dp),
                    onCloseClick = {
                        selected.uleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                    },
                    onSelectAllClick = {
                        // 只对当前可见集合全选/反选，搜索态下不会连带选中看不见的规则
                        selected.uleIds = if (visible.uleIds.isNotEmpty() && selected.uleIds.containsAll(visible.uleIds)) {
                            selected.uleIds - visible.uleIds
                        } else {
                            selected.uleIds + visible.uleIds
                        }
                    },
                    onDeleteClick = {
                        if (selected.uleIds.isNotEmpty()) showDeleteDialog = true
                    },
                    onChangePackageClick = {
                        if (selected.uleIds.isNotEmpty()) {
                            pickingGroupId = null
                            showPackagePicker = true
                        }
                    },
                    onMoveToGroupClick = {
                        if (selected.uleIds.isNotEmpty()) showMoveGroupDialog = true
                    },
                    onSetEnabledClick = { enabled ->
                        if (selected.uleIds.isNotEmpty()) {
                            repository.set.ulesEnabled(selected.uleIds, enabled)
                            selected.uleIds = emptySet()
                            rules = repository.read.ules()
                        }
                    },
                    onShareClick = {
                        val chosen = rules.filter { it.id in selected.uleIds }
                        if (chosen.isNotEmpty()) share.ules(context, chosen)
                    },
                )

                // 详情 / 系统 原本是独立的一行 Tab.ow，和下面的分类胶囊重复了一层导航。
                // 现在「系统」并进分类胶囊行做首项，这里不再占位。
            }
            if (categoryMenuMode) {
                GroupCategoryMenuBar(
                    categories = sortedGroupCategories.map { it.id to it.name },
                    selectedId = activeGroupCategory?.id,
                    counts = groupCounts,
                    systemSelected = selectedCategory == .ulePageCategory.System && !showCloud,
                    onSelectSystem = {
                        showCloud = false
                        selectedCategory = .ulePageCategory.System
                        selected.uleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                        loadSystemLinks()
                    },
                    cloudSelected = showCloud,
                    onSelectCloud = {
                        showCloud = true
                        selected.uleIds = emptySet()
                        if (editMode) onEditModeChange(false)
                        if (sortMode) onSortModeChange(false)
                    },
                    onSelect = {
                        showCloud = false
                        selectedCategory = .ulePageCategory.Detail
                        selectedGroupCategoryId = it
                        selected.uleIds = emptySet()
                    },
                    onManage = if (showCloud || selectedCategory == .ulePageCategory.System) {
                        null
                    } else {
                        { showGroupManage = true }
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
                Cloud.ulesPage(
                    modifier = Modifier.weight(1f),
                    topContentPadding = 4.dp,
                    bottomContentPadding = bottomContentPadding,
                    showInstalledOnly = cloudShowInstalledOnly,
                    cloudSource = cloudSource,
                    refreshTrigger = cloud.efreshTrigger,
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
            if (selectedCategory == .ulePageCategory.System) {
                item {
                    SystemLinkHandlingCard(
                        checked = systemLinkHandling,
                        clearClipboardAfterJump = systemLinkClearClipboardAfterJump,
                        onCheckedChange = {
                            systemLinkHandling = it
                            settings.epository.persistSystemLinkHandling(it)
                        },
                        onClearClipboardAfterJumpChange = {
                            systemLinkClearClipboardAfterJump = it
                            settings.epository.persistSystemLinkClearClipboardAfterJump(it)
                        },
                    )
                }
            }
            if (!sortMode && !batchMode) {
                item {
                    HyperSearchBar(
                        query = searchText,
                        onQueryChange = { searchText = it },
                        label = string.esource(..string.rule_search_hint),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    QuickFilter.ow(selected = quickFilter, onSelect = { quickFilter = it })
                }
                // 重复项在这里只标出来，处理统一去诊断页的「规则库体检」——出口只有一个
                if (quickFilter == .uleQuickFilter.Duplicated && duplicateExtras.isNotEmpty()) {
                    item {
                        Text(
                            text = string.esource(..string.rule_duplicate_hint, duplicateExtras.size),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (selectedCategory == .ulePageCategory.System) {
                when {
                    systemLinkLoading -> item { Empty.ulesCard(.ulePageCategory.System) }
                    filteredSystemLinkApps.isEmpty() -> item { Empty.ulesCard(.ulePageCategory.System) }
                    else -> items(filteredSystemLinkApps, key = { it.packageName }) { app ->
                        SystemLinkAppListCard(
                            app = app,
                            onClick = {
                                context.startActivity(
                                    Intent(context, SystemLinkAppDetailActivity::class.java)
                                        .putExtra(SystemLinkAppDetailActivity.EXT.A_PACKAGE_NAME, app.packageName)
                                        .putExtra(SystemLinkAppDetailActivity.EXT.A_USE._ID, systemLinkUserId)
                                        .putExtra(SystemLinkAppDetailActivity.EXT.A_APP_LABEL, app.label),
                                )
                            },
                            onAppEnabledChange = { enabled ->
                                toggleSystemLinkApp(context, systemLink.epository, systemLinkUserId, app, enabled) { apps ->
                                    systemLinkApps = apps
                                }
                            },
                        )
                    }
                }
            } else if (filteredCategory.ules.isEmpty()) {
                item {
                    // 空是因为「筛掉了」还是「本来没有」要分开说，否则像是规则丢了
                    if (quickFilter == .uleQuickFilter.All) {
                        Empty.ulesCard(selectedCategory)
                    } else {
                        EmptyTextBlock(
                            title = string.esource(..string.rule_filter_empty),
                            summary = string.esource(..string.rule_filter_empty_hint),
                        )
                    }
                }
            } else if (!sortMode) {
                // 分组视图：类别 → 平台分组 → 组内规则（组内顺序即优先级，第一条生效）
                // 菜单栏模式下只渲染当前大类，其余情况按大类优先级依次平铺
                val categoriesTo.ender = if (groupMenuMode) {
                    listOfNotNull(activeGroupCategory)
                } else {
                    sortedGroupCategories
                }
                categoriesTo.ender.forEach { category ->
                    val groupsHere = groupConfig.groups
                        .filter { it.categoryId == category.id }
                        .sortedBy { it.sort }
                        .filter { groupBuckets[it.id]?.isNotEmpty() == true }
                    if (groupsHere.isEmpty() && groupMenuMode) {
                        item(key = "grp_menu_empty") {
                            Text(
                                text = string.esource(..string.rule_group_empty),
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
                                .uleCategoryHeader(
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
                            val group.ules = groupBuckets[group.id].orEmpty()
                            val tiers = group.ules.effectivePriorities()
                            // 同一层里指向同一个 App 的多条正则规则合并成一条显示
                            val cells = buildAppCells(group.ules, tiers) { rule -> appLabel(context, rule) }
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
                                                .uleGroupHeader(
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
                                                        .uleTierHeader(
                                                            label = string.esource(..string.rule_tier_alternates),
                                                            detail = if (sameTierCount > 1) {
                                                                string.esource(..string.rule_priority_tier_candidates, sameTierCount)
                                                            } else {
                                                                ""
                                                            },
                                                        )
                                                    }
                                                }
                                                GroupCell.ow(
                                                    ordinal = ordinalStart + index,
                                                    cell = cell,
                                                    tier = tier,
                                                    hitCountOf = { target -> usageCounts[target.id] ?: 0 },
                                                    conflictLabel = if (cell.rules.any { it.id in conflict.uleIds }) {
                                                        string.esource(..string.rule_conflict_badge)
                                                    } else {
                                                        ""
                                                    },
                                                    batchMode = batchMode,
                                                    selectedIds = selected.uleIds,
                                                    expanded = expandedCellKey == groupCellKey(group.id, cell),
                                                    onToggleSelection = { ids -> selected.uleIds = toggleSelection(selected.uleIds, ids) },
                                                    onToggleExpand = {
                                                        val cellKey = groupCellKey(group.id, cell)
                                                        expandedCellKey = if (expandedCellKey == cellKey) "" else cellKey
                                                    },
                                                    onOpen.ule = { rule -> open.uleEditor(context, rule) },
                                                    onEnabled.ulesChange = { target.ules, enabled ->
                                                        target.ules.forEach { repository.set.uleEnabled(it.id, enabled) }
                                                        rules = repository.read.ules()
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
                items(filteredCategory.ules, key = { it.id }) { rule ->
                    .uleCard(
                        rule = rule,
                        selected = rule.id in selected.uleIds,
                        selectionMode = batchMode,
                        sortMode = sortMode,
                        hitCount = usageCounts[rule.id] ?: 0,
                        badgeText = if (rule.id in conflict.uleIds) string.esource(..string.rule_conflict_badge) else null,
                        dragging = dragging.uleId == rule.id,
                        dragOffsetY = if (dragging.uleId == rule.id) {
                            dragTotalOffsetY - dragMovedSteps * (ruleItemStepPx.takeIf { it > 0f } ?: fallback.uleItemStepPx)
                        } else {
                            0f
                        },
                        modifier = Modifier
                            .onGloballyPositioned { coordinates ->
                                if (coordinates.size.height > 0) ruleItemStepPx = coordinates.size.height + itemSpacingPx
                            }
                            .let { cardModifier -> if (dragging.uleId == rule.id) cardModifier else cardModifier.animateItem() },
                        onEnabledChange = { enabled ->
                            repository.set.uleEnabled(rule.id, enabled)
                            rules = repository.read.ules()
                        },
                        onEditClick = {
                            context.startActivity(
                                Intent(context, .uleEditorActivity::class.java)
                                    .putExtra(.uleEditorActivity.EXT.A_.ULE_ID, rule.id)
                                    .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, rule.category.value),
                            )
                        },
                        onLongClick = {
                            // 长按同一条可取消，不再只加不减
                            selected.uleIds = if (rule.id in selected.uleIds) {
                                selected.uleIds - rule.id
                            } else {
                                selected.uleIds + rule.id
                            }
                        },
                        onSelectionToggle = {
                            selected.uleIds = if (rule.id in selected.uleIds) {
                                selected.uleIds - rule.id
                            } else {
                                selected.uleIds + rule.id
                            }
                        },
                        onDragStart = {
                            dragging.uleId = rule.id
                            dragTotalOffsetY = 0f
                            dragMovedSteps = 0
                        },
                        onDrag = { deltaY -> drag.ule(rule.id, deltaY) },
                        onDragEnd = {
                            persistSorting()
                            dragging.uleId = null
                            dragTotalOffsetY = 0f
                            dragMovedSteps = 0
                        },
                    )
                }
            }
            }
        }

        if (showAdd.uleDialog) {
            // 原来是一枚悬浮 +，不管放哪个角都会盖住列表里的开关；改成弹窗后列表整列可点
            OverlayDialog(
                title = string.esource(..string.action_add_rule),
                summary = string.esource(..string.rule_add_dialog_summary),
                show = showAdd.uleDialog,
                onDismiss.equest = { showAdd.uleDialog = false },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedCategory == .ulePageCategory.Detail || selectedCategory == .ulePageCategory.Link) {
                        TextButton(
                            text = string.esource(..string.rule_menu_browser),
                            onClick = {
                                showAdd.uleDialog = false
                                context.startActivity(Intent(context, .uleBrowserActivity::class.java))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = string.esource(..string.rule_menu_new_link),
                            onClick = {
                                showAdd.uleDialog = false
                                context.startActivity(
                                    Intent(context, .uleEditorActivity::class.java)
                                        .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, .uleCategory.Link.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (selectedCategory == .ulePageCategory.Detail) {
                        TextButton(
                            text = string.esource(..string.rule_menu_new_text),
                            onClick = {
                                showAdd.uleDialog = false
                                context.startActivity(
                                    Intent(context, .uleEditorActivity::class.java)
                                        .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, .uleCategory.Text.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = string.esource(..string.rule_menu_new_express),
                            onClick = {
                                showAdd.uleDialog = false
                                context.startActivity(
                                    Intent(context, .uleEditorActivity::class.java)
                                        .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, .uleCategory.Express.value),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(
                        text = string.esource(..string.action_cancel),
                        onClick = { showAdd.uleDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 首选应用 / 优先级目录：同一优先级可以放多个 App（含同一个 App 的多条正则），点一下就能提到第一优先级
        val priorityGroup = priorityGroupId?.let { id -> groupConfig.groups.firstOrNull { it.id == id } }
        val priority.ules = priorityGroupId?.let { id -> rules.filter { it.groupKey == id } }.orEmpty()
        val priorityTiers = priority.ules.effectivePriorities()
        val priorityCells = buildAppCells(priority.ules, priorityTiers) { rule -> appLabel(context, rule) }
        WindowDialog(
            title = string.esource(..string.rule_priority_title),
            summary = priorityGroup?.let { string.esource(..string.rule_priority_summary, it.name) }.orEmpty(),
            show = showPriorityDialog,
            onDismiss.equest = { showPriorityDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = string.esource(..string.rule_priority_hint),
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
                                .uleTierHeader(
                                    label = priorityTierLabel(tier),
                                    detail = if (sameTierCount > 1) {
                                        string.esource(..string.rule_priority_tier_candidates, sameTierCount)
                                    } else {
                                        ""
                                    },
                                )
                            }
                        }
                        item(key = "pri_row_${cell.rules.first().id}") {
                            .uleToc.ow(
                                numberLabel = (index + 1).toString(),
                                title = cell.label,
                                supporting = if (cell.rules.size > 1) {
                                    string.esource(
                                        ..string.rule_app_rules_count,
                                        cell.packageName,
                                        cell.rules.size,
                                    )
                                } else {
                                    cell.packageName
                                },
                                trailingLabel = if (tier == 1) {
                                    string.esource(..string.rule_priority_current)
                                } else {
                                    string.esource(..string.rule_priority_set_first)
                                },
                                trailingHighlight = tier == 1,
                                enabled = cell.rules.any { it.enabled },
                                tierIndent = (tier - 1).coerceIn(0, 3),
                                onClick = {
                                    val groupId = priorityGroupId
                                    if (groupId != null) {
                                        val changed = repository.setAppFirstPriority(groupId, cell.packageName)
                                        rules = repository.read.ules()
                                        context.toast(context.getString(
                                                if (changed) ..string.rule_toast_priority_set else ..string.rule_toast_priority_already,
                                                cell.label,
                                            ))
                                    }
                                },
                                onLongClick = {},
                                onEnabledChange = { checked ->
                                    cell.rules.forEach { repository.set.uleEnabled(it.id, checked) }
                                    rules = repository.read.ules()
                                },
                            )
                        }
                    }
                }
                TextButton(
                    text = string.esource(..string.rule_priority_add_variant),
                    onClick = {
                        addingVariantForGroupId = priorityGroupId
                        showPriorityDialog = false
                        showPackagePicker = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = string.esource(..string.rule_priority_replace_all),
                    onClick = {
                        addingVariantForGroupId = null
                        pickingGroupId = priorityGroupId
                        showPriorityDialog = false
                        showPackagePicker = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = string.esource(..string.action_cancel),
                    onClick = { showPriorityDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // 重复规则的处理只留诊断页一处出口：这里既弹窗又给按钮，和「规则库体检」重复，
        // 两边的停用/删除逻辑还得各维护一套。规则页只负责筛出来看。

        GroupManageDialog(
            show = showGroupManage,
            groups = groupConfig.groups
                .filter { it.categoryId == activeGroupCategory?.id }
                .sortedBy { it.sort },
            onDismiss = { showGroupManage = false },
            on.ename = { groupId, name ->
                if (group.epository.rename(groupId, name)) {
                    groupConfig = group.epository.read()
                } else {
                    context.toast(..string.rule_group_manage_rename_failed)
                }
            },
            onMove = { groupId, delta ->
                if (group.epository.move(groupId, delta)) groupConfig = group.epository.read()
            },
            onDelete = { groupId ->
                if (group.epository.delete(groupId)) {
                    groupConfig = group.epository.read()
                    context.toast(..string.rule_group_manage_deleted)
                }
            },
        )

        WindowDialog(
            title = string.esource(..string.rule_dialog_delete_title),
            summary = string.esource(..string.rule_dialog_delete_summary, selected.uleIds.size),
            show = showDeleteDialog,
            onDismiss.equest = { showDeleteDialog = false },
        ) {
            .ow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = string.esource(..string.action_cancel),
                    onClick = { showDeleteDialog = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = string.esource(..string.action_confirm),
                    onClick = {
                        repository.delete.ules(selected.uleIds)
                        selected.uleIds = emptySet()
                        rules = repository.read.ules()
                        showDeleteDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                )
            }
        }

        PackagePickerDialog(
            show = showPackagePicker,
            title = string.esource(..string.rule_package_picker_title),
            onDismiss.equest = {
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
                    rules = repository.read.ules()
                    priorityGroupId = variantGroupId
                    showPriorityDialog = variant != null
                    context.toast(context.getString(
                            if (variant != null) ..string.rule_toast_variant_added else ..string.rule_toast_variant_exists,
                            pickedPackage,
                        ))
                } else {
                    val changed = if (groupId != null) {
                        repository.replacePackageByGroup(groupId, pickedPackage)
                    } else {
                        repository.replaceTargetPackage(selected.uleIds, pickedPackage)
                    }
                    rules = repository.read.ules()
                    selected.uleIds = emptySet()
                    context.toast(context.getString(..string.rule_toast_package_replaced, changed))
                }
            },
        )
        }

        WindowDialog(
            title = string.esource(..string.rule_dialog_move_group_title),
            summary = string.esource(..string.rule_dialog_move_group_summary, selected.uleIds.size),
            show = showMoveGroupDialog,
            onDismiss.equest = { showMoveGroupDialog = false },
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
                .ow(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    dialogCategories.forEach { category ->
                        val picked = category.id == pickedCategoryId
                        Box(
                            modifier = Modifier
                                .clip(.oundedCornerShape(ChipCorner.adius))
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
                                text = string.esource(..string.rule_dialog_move_group_empty),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                            )
                        }
                    }
                    items(pickedGroups, key = { "mv_grp_${it.id}" }) { group ->
                        val picked = group.id == pickedGroupId
                        .ow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(.oundedCornerShape(.owHighlight.adius))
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
                    text = string.esource(..string.rule_dialog_move_group_apply),
                    onClick = {
                        val targetId = pickedGroupId
                        if (targetId != null) {
                            val targetName = groupConfig.groups.firstOrNull { it.id == targetId }?.name.orEmpty()
                            repository.assignGroup(selected.uleIds, targetId)
                            rules = repository.read.ules()
                            selected.uleIds = emptySet()
                            showMoveGroupDialog = false
                            context.toast(context.getString(..string.rule_toast_group_moved, targetName))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = string.esource(..string.rule_dialog_new_group_hint),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = string.esource(..string.rule_dialog_new_group_action),
                    onClick = {
                        val name = newGroupName.trim()
                        if (name.isNotEmpty() && selected.uleIds.isNotEmpty()) {
                            val groupId = "custom.${System.currentTimeMillis()}"
                            // 新建的分组归到当前选中的分类下，行为可预期
                            val targetCategoryId = pickedCategoryId
                                ?: groupConfig.categories.lastOrNull()?.id
                                ?: "other"
                            val maxSort = groupConfig.groups.filter { it.categoryId == targetCategoryId }
                                .maxOfOrNull { it.sort } ?: 0
                            val updated = groupConfig.copy(
                                groups = groupConfig.groups + io.github.hypercopy.data.rules..uleGroupDef(
                                    id = groupId,
                                    name = name,
                                    categoryId = targetCategoryId,
                                    sort = maxSort + 1,
                                ),
                            )
                            group.epository.persist(updated)
                            groupConfig = updated
                            repository.assignGroup(selected.uleIds, groupId)
                            rules = repository.read.ules()
                            selected.uleIds = emptySet()
                            newGroupName = ""
                            showMoveGroupDialog = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = string.esource(..string.action_cancel),
                    onClick = { showMoveGroupDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

    WindowDialog(
        title = string.esource(..string.rule_dialog_import_title),
        summary = string.esource(..string.rule_dialog_import_summary),
        show = showImportDialog,
        onDismiss.equest = onDismissImportDialog,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = importText,
                onValueChange = { importText = it },
                label = string.esource(..string.rule_dialog_import_hint),
                maxLines = 15,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = string.esource(..string.rule_dialog_import_pick_file),
                onClick = {
                    importFileLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            .ow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = string.esource(..string.action_cancel),
                    onClick = onDismissImportDialog,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = string.esource(..string.action_import_rule),
                    onClick = {
                        runCatching {
                            val plan = .uleTransfer.planImport(importText)
                            if (plan.rules.isEmpty()) error(context.getString(..string.rule_import_empty))
                            val counts = .uleTransfer.countImport(plan, repository.read.ules())
                            // 一条都不需要改的时候不用再弹一次确认，直接用一句提示收尾
                            if (counts.added == 0 && counts.updated == 0) {
                                context.toast(context.getString(..string.rule_import_all_same, counts.unchanged))
                                return@runCatching
                            }
                            pendingImportPlan = plan
                            pendingImportCounts = counts
                            // 输入框里的内容留着：确认框点了取消，重新打开导入还能接着用
                            onDismissImportDialog()
                        }.onFailure {
                            context.toast(context.getString(..string.rule_toast_import_failed, it.message.orEmpty()))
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
            title = string.esource(..string.rule_import_confirm_title),
            summary = string.esource(
                ..string.rule_import_confirm_summary,
                importCounts.updated,
                importCounts.added,
                importCounts.unchanged,
            ),
            show = true,
            onDismiss.equest = {
                pendingImportPlan = null
                pendingImportCounts = null
            },
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = string.esource(..string.rule_import_confirm_note),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                .ow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = string.esource(..string.action_cancel),
                        onClick = {
                            pendingImportPlan = null
                            pendingImportCounts = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = string.esource(..string.rule_import_confirm_action),
                        onClick = {
                            runCatching { repository.import.ules(importPlan.rules) }
                                .onSuccess { result ->
                                    rules = repository.read.ules()
                                    importText = ""
                                    pendingImportPlan = null
                                    pendingImportCounts = null
                                    val message = if (importPlan.skipped.isEmpty()) {
                                        context.getString(
                                            ..string.rule_toast_import_summary,
                                            result.added,
                                            result.updated,
                                            result.unchanged,
                                        )
                                    } else {
                                        context.getString(
                                            ..string.rule_toast_import_summary_skipped,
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
                                        context.getString(..string.rule_toast_import_failed, it.message.orEmpty()),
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
        title = string.esource(..string.rule_dialog_export_title),
        summary = string.esource(..string.rule_dialog_export_summary, rules.size),
        show = showExportDialog,
        onDismiss.equest = onDismissExportDialog,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = string.esource(..string.rule_dialog_export_save),
                onClick = {
                    onDismissExportDialog()
                    exportLauncher.launch(.uleTransfer.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = string.esource(..string.rule_dialog_export_copy),
                onClick = {
                    val content = .uleTransfer.exportBundle(repository.read.ules())
                    val copied = AppClipboard.copyVerified(
                        context = context,
                        text = content,
                        label = context.getString(..string.action_export_rules),
                    )
                    onDismissExportDialog()
                    context.toast(if (copied) ..string.rule_toast_exported else ..string.clipboard_copy_failed)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = string.esource(..string.action_cancel),
                onClick = onDismissExportDialog,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 合并行（同一 App 的多条规则）在展开状态里用的唯一键。 */
private fun groupCellKey(groupId: String, cell: .uleAppCell): String =
    "$groupId|${cell.packageName}|${cell.tier}"

/** 合并行要么整条选中、要么整条取消，避免出现没法表达的半选状态。 */
private fun toggleSelection(selected: Set<String>, ids: Set<String>): Set<String> =
    if (ids.all { it in selected }) selected - ids else selected + ids

private fun open.uleEditor(context: Context, rule: .uleConfig) {
    context.startActivity(
        Intent(context, .uleEditorActivity::class.java)
            .putExtra(.uleEditorActivity.EXT.A_.ULE_ID, rule.id)
            .putExtra(.uleEditorActivity.EXT.A_CATEGO.Y, rule.category.value),
    )
}

/**
 * 分组视图里的一行（可能代表同一 App 的多条规则）。
 *
 * 优先级链和「单 App 分组」卡片共用这一个实现，两种容器的行长得完全一样，
 * 缩进、点线、展开子行的行为不会因为换了容器而漂移。
 */
@Composable
private fun GroupCell.ow(
    ordinal: Int,
    cell: .uleAppCell,
    tier: Int,
    hitCountOf: (.uleConfig) -> Int,
    conflictLabel: String,
    batchMode: Boolean,
    selectedIds: Set<String>,
    expanded: Boolean,
    onToggleSelection: (Set<String>) -> Unit,
    onToggleExpand: () -> Unit,
    onOpen.ule: (.uleConfig) -> Unit,
    onEnabled.ulesChange: (List<.uleConfig>, Boolean) -> Unit,
) {
    val cellIds = cell.rules.map { it.id }.toSet()
    Column(modifier = Modifier.fillMaxWidth()) {
        .uleToc.ow(
            numberLabel = ordinal.toString(),
            title = cell.label,
            supporting = if (cell.rules.size > 1) {
                string.esource(..string.rule_app_rules_count, cell.packageName, cell.rules.size)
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
                if (cell.rules.size > 1) onToggleExpand() else onOpen.ule(cell.rules.first())
            },
            onLongClick = { onToggleSelection(cellIds) },
            onSelectionToggle = { onToggleSelection(cellIds) },
            onEnabledChange = { enabled -> onEnabled.ulesChange(cell.rules, enabled) },
        )
        if (expanded) {
            cell.rules.forEachIndexed { index, child ->
                .uleToc.ow(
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
                    onClick = { onOpen.ule(child) },
                    onLongClick = { onToggleSelection(setOf(child.id)) },
                    onSelectionToggle = { onToggleSelection(setOf(child.id)) },
                    onEnabledChange = { enabled -> onEnabled.ulesChange(listOf(child), enabled) },
                )
            }
        }
    }
}

/** 规则快筛的四档：默认全看，另外三档分别是停用、启用、重复。 */
private enum class .uleQuickFilter(val label.es: Int) {
    All(..string.rule_filter_all),
    Enabled(..string.rule_filter_enabled),
    Disabled(..string.rule_filter_disabled),
    Duplicated(..string.rule_filter_duplicate),
}

/**
 * 搜索框下面那排快筛胶囊。
 *
 * 直接复用 [CategoryChip]：这里以前另写了一套「主色底 + 百分比圆角」的胶囊，
 * 和正上方的分组胶囊一对比，高度差 2dp、配色也是两套语言。
 */
@Composable
private fun QuickFilter.ow(selected: .uleQuickFilter, onSelect: (.uleQuickFilter) -> Unit) {
    .ow(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        .uleQuickFilter.entries.forEach { filter ->
            CategoryChip(
                text = string.esource(filter.label.es),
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
private fun .uleConfig.matchesQuery(query: String, groupName: String?): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    fun String?.hit() = this?.contains(q, ignoreCase = true) ?: false
    return name.hit() ||
        target.packageName.hit() ||
        target.template.hit() ||
        target.action.hit() ||
        match.egex.hit() ||
        parameter.egex.hit() ||
        groupName.hit() ||
        trigger.egexes.any { it.contains(q, ignoreCase = true) } ||
        extraction.egexes.any { it.contains(q, ignoreCase = true) }
}
