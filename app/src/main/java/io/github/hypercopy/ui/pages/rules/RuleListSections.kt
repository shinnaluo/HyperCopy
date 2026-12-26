package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleCategoryDef
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupConfig
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.ui.activities.SystemLinkAppDetailActivity
import io.github.hypercopy.ui.components.EmptyRulesCard
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.RuleCard
import io.github.hypercopy.ui.components.RuleCategoryHeader
import io.github.hypercopy.ui.components.RuleGroupHeader
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleTierHeader
import io.github.hypercopy.ui.components.SystemLinkAppListCard
import io.github.hypercopy.ui.components.categoryDisplayName
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 规则页三大列表段：系统链接、分组视图（类别 → 分组 → 层）、详情列表（一条规则一张卡）。
 *
 * 原来这三段都塞在 `RulesPage` 那一个 LazyColumn 里，加上工具条、多选栏和九个弹窗，
 * 单文件顶到一千两百多行，改一处得先滚半天。这里只做渲染，状态仍留在页面：
 * 需要写状态的动作统一从 [RuleRowCallbacks] 拿，页面只负责接线。
 */
internal class RuleRowCallbacks(
    /** 勾选集合整体替换：行内勾、合并行整组勾都走这里。 */
    val onSelectionChange: (Set<String>) -> Unit,
    /** 展开/收起某个合并行；传空串表示全部收起。 */
    val onToggleExpand: (String) -> Unit,
    /** 合并行里这几条规则一起启停。 */
    val onRulesEnabledChange: (List<RuleConfig>, Boolean) -> Unit,
    /** 详情列表单条规则的开关。 */
    val onRuleEnabledChange: (String, Boolean) -> Unit,
    /** 长按 / 勾选框：在详情列表里切换单条选中。 */
    val onRuleSelectionToggle: (String) -> Unit,
    /** 点卡片进编辑页。 */
    val onEditRule: (RuleConfig) -> Unit,
    /** 分组标题上的「切换首选应用」。 */
    val onChangeAppClick: (String) -> Unit,
    /** 排序拖拽开始 / 位移 / 结束。 */
    val onDragStart: (String) -> Unit,
    val onDrag: (String, Float) -> Unit,
    val onDragEnd: () -> Unit,
    /** 卡片量到高度后回填，拖拽按被拖那条自己的真实行高算步长。 */
    val onItemHeightMeasured: (String, Float) -> Unit,
)

/** 系统链接接管：加载中/空态占位，以及每个已装应用一行。 */
internal fun LazyListScope.systemLinkItems(
    apps: List<SystemLinkApp>,
    loading: Boolean,
    userId: Int,
    context: Context,
    onAppEnabledChange: (SystemLinkApp, Boolean) -> Unit,
) {
    when {
        loading -> item { EmptyRulesCard(RulePageCategory.System) }
        apps.isEmpty() -> item { EmptyRulesCard(RulePageCategory.System) }
        else -> items(apps, key = { it.packageName }) { app ->
            SystemLinkAppListCard(
                app = app,
                onClick = {
                    context.startActivity(
                        Intent(context, SystemLinkAppDetailActivity::class.java)
                            .putExtra(SystemLinkAppDetailActivity.EXTRA_PACKAGE_NAME, app.packageName)
                            .putExtra(SystemLinkAppDetailActivity.EXTRA_USER_ID, userId)
                            .putExtra(SystemLinkAppDetailActivity.EXTRA_APP_LABEL, app.label),
                    )
                },
                onAppEnabledChange = { enabled -> onAppEnabledChange(app, enabled) },
            )
        }
    }
}

/**
 * 分组视图：类别 → 平台分组 → 组内按优先级分层。
 *
 * 层内同一个 App 的多条正则合并成一行（[buildAppCells]），编号按「同层第几个候选」重新起。
 * [categories] 由页面决定：菜单栏模式下只给当前大类，平铺模式给全部。
 */
internal fun LazyListScope.groupedRuleItems(
    categories: List<RuleCategoryDef>,
    groupConfig: RuleGroupConfig,
    groupBuckets: Map<String, List<RuleConfig>>,
    categoryOrdinals: Map<String, String>,
    context: Context,
    groupMenuMode: Boolean,
    hitCounts: Map<String, Int>,
    conflictRuleIds: Set<String>,
    batchMode: Boolean,
    selectedRuleIds: Set<String>,
    expandedCellKey: String,
    callbacks: RuleRowCallbacks,
) {
    categories.forEach { category ->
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
            if (!groupMenuMode) {
                item(key = "cat_${category.id}") {
                    RuleCategoryHeader(
                        name = (categoryOrdinals[category.id]?.let { "$it、" } ?: "") +
                            categoryDisplayName(context, category),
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
                // 标题上的「首选」只认第一层里还启用的那些：首选规则停用后实际打开的是下一层，
                // 标题再点名就是在骗人（整层都停用时列表为空，标题只报候选数）
                val firstTierCells = effectiveFirstTier(cells)
                // 「夸克、115 等 3 个」：清单本身用顿号，超出两个就补一句省略说明
                val listedApps = firstTierCells.take(2).joinToString("、") { it.label }
                val firstTierLabel = if (firstTierCells.size > 2) {
                    context.getString(R.string.rule_first_tier_more, listedApps, firstTierCells.size)
                } else {
                    listedApps
                }
                val singleApp = tierCount == 1 && cells.size == 1
                item(key = "blk_${group.id}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 组与组之间的间隔：原来是一个不在刻度上的 10dp。
                            // 卡片与卡片之间全 App 除了诊断页（那是 4dp 的紧凑流水账）都走
                            // SpacingMd=12，这里跟着走，规则页和首页/记录页的节奏才对得上。
                            .padding(top = if (groupIndex > 0) SpacingMd else 0.dp),
                    ) {
                        Card {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CardInnerPadding, vertical = SpacingSm),
                            ) {
                                if (!singleApp) {
                                    // 第一层只有一个候选时，下面第 1 行已经写着它的名字和包名，
                                    // 标题再报一次「首选 xxx」纯属重复，只留候选数
                                    val firstTierIsSole = firstTierCells.size == 1
                                    RuleGroupHeader(
                                        number = null,
                                        name = group.name,
                                        count = cells.size,
                                        firstTargetLabel = if (firstTierIsSole) "" else firstTierLabel,
                                        effectivePackage = if (firstTierIsSole) {
                                            ""
                                        } else {
                                            firstTierCells.firstOrNull()?.packageName.orEmpty()
                                        },
                                        onChangeAppClick = { callbacks.onChangeAppClick(group.id) },
                                    )
                                }
                                var lastTier = -1
                                // 编号按「同层第几个候选」走：每进一个新优先级层就从 1 重新起，
                                // 否则备选里的第一条会是 2，用户看不出这一层才是这一层的首选
                                val tierOrdinals = mutableMapOf<Int, Int>()
                                val expandedOf = { target: RuleAppCell ->
                                    expandedCellKey == groupCellKey(group.id, target)
                                }
                                cells.forEachIndexed { cellIndex, cell ->
                                    val tier = cell.tier
                                    val positionInTier = (tierOrdinals[tier] ?: 0) + 1
                                    tierOrdinals[tier] = positionInTier
                                    // 首选那层不再单独起标题：组标题已经写了「首选 云取」，
                                    // 只需要在下面这批备选前面点一句，层级就够清楚
                                    if (cells.size > 1 && tier != lastTier) {
                                        lastTier = tier
                                        if (tier > 1) {
                                            val sameTierCount = cells.count { it.tier == tier }
                                            // 以前这里一律写「备选」，三层链就会连着冒出两个「备选」，
                                            // 看不出谁在谁后面。层号本身就是信息，直接写「第二优先级」。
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
                                    GroupCellRow(
                                        ordinal = positionInTier,
                                        cell = cell,
                                        hitCountOf = { target -> hitCounts[target.id] ?: 0 },
                                        conflictLabel = if (cell.rules.any { it.id in conflictRuleIds }) {
                                            stringResource(R.string.rule_conflict_badge)
                                        } else {
                                            ""
                                        },
                                        batchMode = batchMode,
                                        selectedIds = selectedRuleIds,
                                        expanded = expandedOf(cell),
                                        // 一张卡里的行是紧贴着的：上下邻居也选中时接缝要削平，
                                        // 否则多选时相邻两行各带一个圆角，接缝处又是一排小凹口
                                        previousSelected = adjacentRowSelected(
                                            cells = cells,
                                            index = cellIndex,
                                            step = -1,
                                            selectedIds = selectedRuleIds,
                                            isExpanded = expandedOf,
                                        ),
                                        nextSelected = adjacentRowSelected(
                                            cells = cells,
                                            index = cellIndex,
                                            step = 1,
                                            selectedIds = selectedRuleIds,
                                            isExpanded = expandedOf,
                                        ),
                                        onToggleSelection = { ids ->
                                            callbacks.onSelectionChange(toggleSelection(selectedRuleIds, ids))
                                        },
                                        onToggleExpand = {
                                            val cellKey = groupCellKey(group.id, cell)
                                            callbacks.onToggleExpand(if (expandedCellKey == cellKey) "" else cellKey)
                                        },
                                        onOpenRule = { rule -> openRuleEditor(context, rule) },
                                        onEnabledRulesChange = { targetRules, enabled ->
                                            callbacks.onRulesEnabledChange(targetRules, enabled)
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
}

/** 详情列表：一条规则一张卡片。排序态下这张卡就是拖拽手柄。 */
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.ruleCardItems(
    rules: List<RuleConfig>,
    selectedRuleIds: Set<String>,
    batchMode: Boolean,
    sortMode: Boolean,
    hitCounts: Map<String, Int>,
    conflictRuleIds: Set<String>,
    draggingRuleId: String?,
    dragTotalOffsetY: Float,
    /** 已经越过的那些卡片的累计行高（含间距）：每张高度不同，所以不能拿「步数 × 单一步长」换算。 */
    dragMovedPx: Float,
    itemSpacingPx: Float,
    callbacks: RuleRowCallbacks,
) {
    items(rules, key = { it.id }) { rule ->
        RuleCard(
            rule = rule,
            selected = rule.id in selectedRuleIds,
            selectionMode = batchMode,
            sortMode = sortMode,
            hitCount = hitCounts[rule.id] ?: 0,
            badgeText = if (rule.id in conflictRuleIds) stringResource(R.string.rule_conflict_badge) else null,
            dragging = draggingRuleId == rule.id,
            // 位移 = 手指走过的距离 − 已经让出去的那些卡片占的高度，卡片才稳稳跟着手指（公式在 dragOffsetY 里）
            dragOffsetY = dragOffsetY(draggingRuleId, rule.id, dragTotalOffsetY, dragMovedPx),
            modifier = Modifier
                .onGloballyPositioned { coordinates ->
                    if (coordinates.size.height > 0) {
                        callbacks.onItemHeightMeasured(rule.id, coordinates.size.height + itemSpacingPx)
                    }
                }
                // 拖拽中的那张卡不能带位移动画，否则手指跟着卡片「漂」
                .let { cardModifier ->
                    if (draggingRuleId == rule.id) cardModifier else cardModifier.animateItem()
                },
            onEnabledChange = { enabled -> callbacks.onRuleEnabledChange(rule.id, enabled) },
            onEditClick = { callbacks.onEditRule(rule) },
            onLongClick = { callbacks.onRuleSelectionToggle(rule.id) },
            onSelectionToggle = { callbacks.onRuleSelectionToggle(rule.id) },
            onDragStart = { callbacks.onDragStart(rule.id) },
            onDrag = { deltaY -> callbacks.onDrag(rule.id, deltaY) },
            onDragEnd = { callbacks.onDragEnd() },
        )
    }
}

/**
 * 顶部工具条：搜索框、快筛、以及「重复」快筛时的提示条。
 *
 * 这三块只在「不在排序态、也不在多选态」时出现，条件判断留在页面，这里只管画。
 */
internal fun LazyListScope.ruleFilterItems(
    searchText: String,
    quickFilter: RuleQuickFilter,
    duplicateGroupCount: Int,
    duplicateExtraCount: Int,
    onSearchChange: (String) -> Unit,
    onOpenAudit: () -> Unit,
) {
    item {
        HyperSearchBar(
            query = searchText,
            onQueryChange = onSearchChange,
            label = stringResource(R.string.rule_search_hint),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    // 重复项在这里只标出来，处理统一去诊断页的「规则库体检」——出口只有一个。
    // 筛出来的条数（含每组保留的那条）和「多余几条」不是一个数，两个都要说清楚，
    // 否则用户看到筛出 5 条、提示「3 条重复」会以为筛错了。
    if (quickFilter == RuleQuickFilter.Duplicated && duplicateGroupCount > 0) {
        item {
            Text(
                text = stringResource(R.string.rule_duplicate_hint, duplicateGroupCount, duplicateExtraCount),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            // 说清「有几条多余」之后得给个去处：处理的唯一出口是诊断页的规则库体检，
            // 以前这里只有一行字，用户看完还得自己摸到诊断页
            TextButton(
                text = stringResource(R.string.rule_duplicate_open_audit),
                onClick = onOpenAudit,
                modifier = Modifier.padding(top = SpacingXs).fillMaxWidth(),
            )
        }
    }
}
