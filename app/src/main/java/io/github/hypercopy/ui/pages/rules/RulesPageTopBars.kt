package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleCategoryDef
import io.github.hypercopy.ui.components.RuleEditBar
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleSelectionBar
import io.github.hypercopy.ui.components.categoryDisplayName
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.pageHeaderPadding

/**
 * 列表上方那两层：排序/批量浮动条，以及分类胶囊。
 *
 * 这两块原来和列表体、对话框并排挤在 `RulesPage` 一个函数里，移出来之后页面只剩
 * 「状态 + 列表 + 分支」，改条的样式不用再翻过整页。
 */
@Composable
internal fun RulesPageTopBars(
    sortMode: Boolean,
    batchMode: Boolean,
    editMode: Boolean,
    topContentPadding: Dp,
    selectedCategory: RulePageCategory,
    selectedRuleIds: Set<String>,
    visibleRuleIds: Set<String>,
    onSortModeChange: (Boolean) -> Unit,
    onEditModeChange: (Boolean) -> Unit,
    onSelectedRuleIdsChange: (Set<String>) -> Unit,
    onDeleteRequest: () -> Unit,
    onChangePackageRequest: () -> Unit,
    onMoveToGroupRequest: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onShare: () -> Unit,
    categoryMenuMode: Boolean,
    categories: List<RuleCategoryDef>,
    activeCategoryId: String?,
    groupCounts: Map<String, Int>,
    showCloud: Boolean,
    onSelectSystem: () -> Unit,
    onSelectCloud: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onManageGroups: (() -> Unit)?,
    quickFilter: RuleQuickFilter,
    quickFilters: List<RuleQuickFilter>,
    onQuickFilterChange: (RuleQuickFilter) -> Unit,
) {
    val context = LocalContext.current
    when {
        sortMode && selectedCategory != RulePageCategory.System -> RuleEditBar(
            modifier = Modifier.pageHeaderPadding(topContentPadding),
            onCloseClick = { onSortModeChange(false) },
        )

        batchMode && selectedCategory != RulePageCategory.System -> RuleSelectionBar(
            selectedCount = selectedRuleIds.size,
            allSelected = visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds),
            modifier = Modifier.pageHeaderPadding(topContentPadding),
            onCloseClick = {
                onSelectedRuleIdsChange(emptySet())
                if (editMode) onEditModeChange(false)
            },
            onSelectAllClick = {
                // 只对当前可见集合全选/反选，搜索态下不会连带选中看不见的规则
                onSelectedRuleIdsChange(
                    if (visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds)) {
                        selectedRuleIds - visibleRuleIds
                    } else {
                        selectedRuleIds + visibleRuleIds
                    },
                )
            },
            onDeleteClick = { if (selectedRuleIds.isNotEmpty()) onDeleteRequest() },
            onChangePackageClick = { if (selectedRuleIds.isNotEmpty()) onChangePackageRequest() },
            onMoveToGroupClick = { if (selectedRuleIds.isNotEmpty()) onMoveToGroupRequest() },
            onSetEnabledClick = { enabled -> if (selectedRuleIds.isNotEmpty()) onSetEnabled(enabled) },
            onShareClick = { onShare() },
        )

        // 详情 / 系统 原本是独立的一行 TabRow，和下面的分类胶囊重复了一层导航。
        // 现在「系统」并进分类胶囊行做首项，这里不再占位。
    }
    if (categoryMenuMode) {
        // 分类和快筛原来是两排横向滚动的胶囊，光顶栏就占三十多 dp，分类一多还得左右划。
        // 现在各收成一个「分类：xxx ▾」选择器，点开就在这一行下展开一张卡片列全部选项。
        // 系统 / 云规则仍然是从这里切，位置和原来一致，切过去的分支逻辑一个字没动
        var expandedPanel by remember { mutableStateOf(RuleFilterPanel.None) }
        val systemSelected = selectedCategory == RulePageCategory.System && !showCloud
        // 系统分区列的是应用清单，云规则是商店列表，两处都没有「启用状态」这一层，
        // 快筛摆在那里点了也不生效，索性不显示
        val showStatus = !showCloud && selectedCategory != RulePageCategory.System
        val categoryOptions = buildList {
            add(
                RuleFilterOption(
                    key = CategoryOptionSystem,
                    label = stringResource(R.string.category_system),
                    selected = systemSelected,
                ),
            )
            add(
                RuleFilterOption(
                    key = CategoryOptionCloud,
                    label = stringResource(R.string.tab_cloud_rules),
                    selected = showCloud,
                ),
            )
            categories.forEach { def ->
                add(
                    RuleFilterOption(
                        key = def.id,
                        label = categoryDisplayName(context, def),
                        count = groupCounts[def.id] ?: 0,
                        selected = !showCloud &&
                            selectedCategory == RulePageCategory.Detail &&
                            def.id == activeCategoryId,
                    ),
                )
            }
        }
        val selectedCategoryName = categoryOptions.firstOrNull { it.selected }?.label
            ?: stringResource(R.string.rule_filter_category_all)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = PagePadding,
                    top = if (sortMode || batchMode) 8.dp else topContentPadding,
                    end = PagePadding,
                    bottom = SpacingXxs,
                ),
        ) {
            RuleFilterBar(
                categoryValue = selectedCategoryName,
                statusValue = stringResource(quickFilter.labelRes),
                showStatus = showStatus,
                expandedPanel = expandedPanel,
                onTogglePanel = { panel ->
                    expandedPanel = if (expandedPanel == panel) RuleFilterPanel.None else panel
                },
                onManageGroups = onManageGroups,
            )
            if (expandedPanel == RuleFilterPanel.Category) {
                RuleFilterPanelCard(
                    options = categoryOptions,
                    onSelect = { option ->
                        expandedPanel = RuleFilterPanel.None
                        when (option.key) {
                            CategoryOptionSystem -> onSelectSystem()
                            CategoryOptionCloud -> onSelectCloud()
                            else -> onSelectCategory(option.key)
                        }
                    },
                    modifier = Modifier.padding(top = SpacingXs),
                )
            }
            if (expandedPanel == RuleFilterPanel.Status) {
                RuleFilterPanelCard(
                    options = quickFilters.map { filter ->
                        RuleFilterOption(
                            key = filter.name,
                            label = stringResource(filter.labelRes),
                            selected = filter == quickFilter,
                        )
                    },
                    onSelect = { option ->
                        expandedPanel = RuleFilterPanel.None
                        quickFilters.firstOrNull { it.name == option.key }?.let(onQuickFilterChange)
                    },
                    modifier = Modifier.padding(top = SpacingXs),
                )
            }
        }
    }
}
