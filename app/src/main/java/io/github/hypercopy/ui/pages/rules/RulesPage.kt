package io.github.hypercopy.ui.pages.rules

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import io.github.hypercopy.R
import io.github.hypercopy.HyperLog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.hypercopy.clipboard.handling.OneRedirectResolver
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.extractFirstInputUrl
import io.github.hypercopy.data.rules.findRule
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.rules.toIntent
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.ui.activities.RuleBrowserActivity
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.activities.SystemLinkAppDetailActivity
import io.github.hypercopy.ui.components.AddRuleMenu
import io.github.hypercopy.ui.components.EmptyRulesCard
import io.github.hypercopy.ui.components.HiddenWebViewResolver
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.RuleCard
import io.github.hypercopy.ui.components.RuleCategoryTabs
import io.github.hypercopy.ui.components.RuleEditBar
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.ui.components.GroupCategoryMenuBar
import io.github.hypercopy.ui.components.RuleCategoryHeader
import io.github.hypercopy.ui.components.RuleGroupHeader
import io.github.hypercopy.ui.components.RuleTierHeader
import io.github.hypercopy.ui.components.RuleTocRow
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleSelectionBar
import io.github.hypercopy.ui.components.SystemLinkAppListCard
import io.github.hypercopy.ui.components.SystemLinkHandlingCard
import io.github.hypercopy.ui.components.TestRuleCard
import io.github.hypercopy.ui.components.ruleActionLabelRes
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.components.titleRes
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.concurrent.thread
import kotlin.math.ceil
import kotlin.math.floor
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RulesPage(
    modifier: Modifier = Modifier,
    showImportDialog: Boolean = false,
    onDismissImportDialog: () -> Unit = {},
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
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repository = remember { RuleRepository(context.applicationContext) }
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
    var rules by remember { mutableStateOf(repository.readRules()) }
    var systemLinkHandling by remember { mutableStateOf(settingsRepository.readSystemLinkHandling()) }
    var systemLinkClearClipboardAfterJump by remember { mutableStateOf(settingsRepository.readSystemLinkClearClipboardAfterJump()) }
    var selectedCategory by remember { mutableStateOf(RulePageCategory.Detail) }
    var testInput by remember { mutableStateOf("") }
    var searchText by remember { mutableStateOf("") }
    val ruleResultWaiting = stringResource(R.string.rule_result_waiting)
    var resultText by remember(ruleResultWaiting) { mutableStateOf(ruleResultWaiting) }
    var systemLinkApps by remember { mutableStateOf<List<SystemLinkApp>>(emptyList()) }
    var systemLinkLoading by remember { mutableStateOf(false) }
    var resolvingUrl by remember { mutableStateOf<String?>(null) }
    var resolvingRule by remember { mutableStateOf<RuleConfig?>(null) }
    var selectedRuleIds by remember { mutableStateOf(emptySet<String>()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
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
                Toast.makeText(
                    context,
                    context.getString(R.string.rule_toast_exported_count, count),
                    Toast.LENGTH_SHORT,
                ).show()
            }.onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.rule_toast_export_failed, it.message.orEmpty()),
                    Toast.LENGTH_SHORT,
                ).show()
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
                    Toast.makeText(
                        context,
                        context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()),
                        Toast.LENGTH_SHORT,
                    ).show()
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
            if (event == Lifecycle.Event.ON_RESUME) rules = repository.readRules()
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
    val filteredCategoryRules = remember(displayedCategoryRules, sortMode, batchMode, searchText) {
        if (sortMode || batchMode) {
            displayedCategoryRules
        } else {
            displayedCategoryRules.filter { rule ->
                searchText.isBlank() || rule.name.contains(searchText, ignoreCase = true) ||
                    rule.target.packageName.contains(searchText, ignoreCase = true)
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
    val categoryNumbers = remember(sortedGroupCategories) {
        sortedGroupCategories
            .mapIndexed { index, category -> category.id to (index + 1).toString() }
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

    BackHandler(enabled = sortMode && selectedCategory != RulePageCategory.System) {
        onSortModeChange(false)
    }

    BackHandler(enabled = editMode && selectedCategory != RulePageCategory.System) {
        onEditModeChange(false)
    }

    BackHandler(enabled = selectedRuleIds.isNotEmpty() && !showDeleteDialog && !editMode && !sortMode) {
        selectedRuleIds = emptySet()
    }

    LaunchedEffect(selectedCategory, categoryRuleIds) {
        selectedRuleIds = selectedRuleIds.intersect(categoryRuleIds)
        if (selectedCategory == RulePageCategory.System) {
            onSortModeChange(false)
            onEditModeChange(false)
        }
        onRuleActionsAvailableChange(selectedCategory != RulePageCategory.System)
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
                    modifier = Modifier.padding(start = 12.dp, top = topContentPadding, end = 12.dp, bottom = 4.dp),
                    onCloseClick = { onSortModeChange(false) },
                )

                batchMode && selectedCategory != RulePageCategory.System -> RuleSelectionBar(
                    selectedCount = selectedRuleIds.size,
                    allSelected = visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds),
                    modifier = Modifier.padding(start = 12.dp, top = topContentPadding, end = 12.dp, bottom = 4.dp),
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
                )

                else -> RuleCategoryTabs(
                    selectedCategory = selectedCategory,
                    includeSystem = true,
                    onSelected = {
                        selectedCategory = it
                        resultText = ruleResultWaiting
                        selectedRuleIds = emptySet()
                        if (it == RulePageCategory.System) loadSystemLinks()
                    },
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = topContentPadding, end = 12.dp, bottom = 4.dp),
                    colors = TabRowDefaults.tabRowColors(
                        backgroundColor = MiuixTheme.colorScheme.surface,
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainerHigh,
                        selectedBackgroundColor = MiuixTheme.colorScheme.surfaceContainerHigh,
                        selectedContentColor = MiuixTheme.colorScheme.onSurface,
                    ),
                )
            }
            if (groupMenuMode && sortedGroupCategories.isNotEmpty()) {
                GroupCategoryMenuBar(
                    categories = sortedGroupCategories.map { it.id to it.name },
                    ordinals = categoryOrdinals,
                    selectedId = activeGroupCategory?.id,
                    counts = groupCounts,
                    onSelect = {
                        selectedGroupCategoryId = it
                        selectedRuleIds = emptySet()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 2.dp, end = 12.dp, bottom = 2.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    top = 4.dp,
                    end = 12.dp,
                    bottom = bottomContentPadding + 84.dp,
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
                item { EmptyRulesCard(selectedCategory) }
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
                        val categoryNumber = categoryNumbers[category.id] ?: "1"
                        // 类别下只有一个组时省掉组号，直接「1.1 第一优先级 / 1.1.1 云取」
                        val singleGroup = groupsHere.size == 1
                        if (!groupMenuMode) {
                            item(key = "cat_${category.id}") {
                                RuleCategoryHeader(
                                    name = (categoryOrdinals[category.id]?.let { "$it、" } ?: "") + category.name,
                                )
                            }
                        }
                        groupsHere.forEachIndexed { groupIndex, group ->
                            val groupRules = groupBuckets[group.id].orEmpty()
                            val tiers = groupRules.effectivePriorities()
                            // 同一层里指向同一个 App 的多条正则规则合并成一条显示
                            val cells = buildAppCells(groupRules, tiers) { rule -> appLabel(context, rule) }
                            val tierCount = cells.map { it.tier }.distinct().size
                            val firstTierCells = cells.filter { it.tier == 1 }
                            val groupNumber = if (singleGroup) categoryNumber else "$categoryNumber.${groupIndex + 1}"
                            val firstTierLabel = buildString {
                                append(firstTierCells.take(2).joinToString("、") { it.label })
                                if (firstTierCells.size > 2) append(" 等 ").append(firstTierCells.size).append(" 个")
                            }
                            item(key = "grp_${group.id}") {
                                RuleGroupHeader(
                                    number = if (singleGroup) null else groupNumber,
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
                            val tierCounters = mutableMapOf<Int, Int>()
                            cells.forEach { cell ->
                                val tier = cell.tier
                                val withinTier = (tierCounters[tier] ?: 0) + 1
                                tierCounters[tier] = withinTier
                                if (tier != lastTier) {
                                    lastTier = tier
                                    if (tierCount > 1) {
                                        val sameTierCount = cells.count { it.tier == tier }
                                        item(key = "tier_${group.id}_$tier") {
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
                                }
                                item(key = "row_${group.id}_${cell.rules.first().id}") {
                                    val representative = cell.rules.first()
                                    val cellSelected = cell.rules.any { it.id in selectedRuleIds }
                                    val cellKey = "${group.id}|${cell.packageName}|${cell.tier}"
                                    val cellExpanded = expandedCellKey == cellKey
                                    // 合并成一行的多条规则要么全选要么全不选，避免半选状态没法表达
                                    fun toggleCellSelection() {
                                        val cellIds = cell.rules.map { it.id }.toSet()
                                        selectedRuleIds = if (cellSelected) {
                                            selectedRuleIds - cellIds
                                        } else {
                                            selectedRuleIds + cellIds
                                        }
                                    }
                                    fun openRule(rule: RuleConfig) {
                                        context.startActivity(
                                            Intent(context, RuleEditorActivity::class.java)
                                                .putExtra(RuleEditorActivity.EXTRA_RULE_ID, rule.id)
                                                .putExtra(RuleEditorActivity.EXTRA_CATEGORY, rule.category.value),
                                        )
                                    }
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        RuleTocRow(
                                            numberLabel = when {
                                                cells.size == 1 -> ""
                                                tierCount > 1 -> "$groupNumber.$tier.$withinTier"
                                                else -> "$groupNumber.$withinTier"
                                            },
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
                                                ""
                                            },
                                            trailingHighlight = tier == 1,
                                            enabled = cell.rules.any { it.enabled },
                                            tierIndent = (tier - 1).coerceIn(0, 3),
                                            selected = cellSelected,
                                            selectionMode = batchMode,
                                            expandable = cell.rules.size > 1,
                                            expanded = cellExpanded,
                                            onClick = {
                                                // 合并行先展开看全部规则，展开后再点才进编辑
                                                if (cell.rules.size > 1) {
                                                    expandedCellKey = if (cellExpanded) "" else cellKey
                                                } else {
                                                    openRule(representative)
                                                }
                                            },
                                            onLongClick = { toggleCellSelection() },
                                            onSelectionToggle = { toggleCellSelection() },
                                            onEnabledChange = { enabled ->
                                                cell.rules.forEach { repository.setRuleEnabled(it.id, enabled) }
                                                rules = repository.readRules()
                                            },
                                        )
                                        if (cellExpanded) {
                                            cell.rules.forEachIndexed { index, child ->
                                                val childSelected = child.id in selectedRuleIds
                                                RuleTocRow(
                                                    numberLabel = if (cells.size == 1) {
                                                        ""
                                                    } else {
                                                        "$groupNumber.$withinTier.${index + 1}"
                                                    },
                                                    title = child.name,
                                                    // 同一 App 的多条规则靠触发正则区分，折成一行显示最容易认
                                                    supporting = child.triggerPatterns().firstOrNull().orEmpty(),
                                                    trailingLabel = "",
                                                    trailingHighlight = false,
                                                    enabled = child.enabled,
                                                    tierIndent = (tier - 1).coerceIn(0, 3) + 1,
                                                    selected = childSelected,
                                                    selectionMode = batchMode,
                                                    onClick = { openRule(child) },
                                                    onLongClick = {
                                                        selectedRuleIds = if (childSelected) {
                                                            selectedRuleIds - child.id
                                                        } else {
                                                            selectedRuleIds + child.id
                                                        }
                                                    },
                                                    onSelectionToggle = {
                                                        selectedRuleIds = if (childSelected) {
                                                            selectedRuleIds - child.id
                                                        } else {
                                                            selectedRuleIds + child.id
                                                        }
                                                    },
                                                    onEnabledChange = { enabled ->
                                                        repository.setRuleEnabled(child.id, enabled)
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

        if (selectedCategory != RulePageCategory.System && !sortMode && !batchMode) {
            AddRuleMenu(
                category = selectedCategory,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = bottomContentPadding + 24.dp),
                onBrowserClick = { context.startActivity(Intent(context, RuleBrowserActivity::class.java)) },
                onLinkRuleClick = {
                    context.startActivity(
                        Intent(context, RuleEditorActivity::class.java)
                            .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Link.value),
                    )
                },
                onTextRuleClick = {
                    context.startActivity(
                        Intent(context, RuleEditorActivity::class.java)
                            .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Text.value),
                    )
                },
                onExpressRuleClick = {
                    context.startActivity(
                        Intent(context, RuleEditorActivity::class.java)
                            .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Express.value),
                    )
                },
            )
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
                    Toast.makeText(context, R.string.rule_toast_page_loaded, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(320.dp),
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
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.rule_priority_hint),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp)) {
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
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                if (changed) R.string.rule_toast_priority_set else R.string.rule_toast_priority_already,
                                                cell.label,
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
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
            title = stringResource(R.string.rule_dialog_delete_title),
            summary = stringResource(R.string.rule_dialog_delete_summary, selectedRuleIds.size),
            show = showDeleteDialog,
            onDismissRequest = { showDeleteDialog = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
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
                    colors = ButtonDefaults.textButtonColors(textColor = Color(0xFFFF5A52)),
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
                    Toast.makeText(
                        context,
                        context.getString(
                            if (variant != null) R.string.rule_toast_variant_added else R.string.rule_toast_variant_exists,
                            pickedPackage,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    val changed = if (groupId != null) {
                        repository.replacePackageByGroup(groupId, pickedPackage)
                    } else {
                        repository.replaceTargetPackage(selectedRuleIds, pickedPackage)
                    }
                    rules = repository.readRules()
                    selectedRuleIds = emptySet()
                    Toast.makeText(
                        context,
                        context.getString(R.string.rule_toast_package_replaced, changed),
                        Toast.LENGTH_SHORT,
                    ).show()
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
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    dialogCategories.forEach { category ->
                        val picked = category.id == pickedCategoryId
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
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
                LazyColumn(modifier = Modifier.fillMaxWidth().height(260.dp)) {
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
                                .clip(RoundedCornerShape(10.dp))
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
                            Toast.makeText(
                                context,
                                context.getString(R.string.rule_toast_group_moved, targetName),
                                Toast.LENGTH_SHORT,
                            ).show()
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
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
                            val result = repository.importRules(plan.rules)
                            rules = repository.readRules()
                            importText = ""
                            onDismissImportDialog()
                            val message = if (plan.skipped.isEmpty()) {
                                context.getString(R.string.rule_toast_import_summary, result.added, result.updated)
                            } else {
                                context.getString(
                                    R.string.rule_toast_import_summary_skipped,
                                    result.added,
                                    result.updated,
                                    plan.skipped.size,
                                )
                            }
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }.onFailure {
                            Toast.makeText(context, context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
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
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.action_export_rules), content))
                    onDismissExportDialog()
                    Toast.makeText(context, R.string.rule_toast_exported, Toast.LENGTH_SHORT).show()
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
