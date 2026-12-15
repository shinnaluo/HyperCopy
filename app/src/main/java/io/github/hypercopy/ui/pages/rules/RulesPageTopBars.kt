package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.data.rules.RuleCategoryDef
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.ui.components.GroupCategoryMenuBar
import io.github.hypercopy.ui.components.RuleEditBar
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleSelectionBar
import io.github.hypercopy.ui.components.categoryDisplayName
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.SpacingXs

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
    rules: List<RuleConfig>,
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
) {
    val context = LocalContext.current
    when {
        sortMode && selectedCategory != RulePageCategory.System -> RuleEditBar(
            modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = SpacingXs),
            onCloseClick = { onSortModeChange(false) },
        )

        batchMode && selectedCategory != RulePageCategory.System -> RuleSelectionBar(
            selectedCount = selectedRuleIds.size,
            allSelected = visibleRuleIds.isNotEmpty() && selectedRuleIds.containsAll(visibleRuleIds),
            modifier = Modifier.padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = SpacingXs),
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
        GroupCategoryMenuBar(
            categories = categories.map { it.id to categoryDisplayName(context, it) },
            selectedId = activeCategoryId,
            counts = groupCounts,
            systemSelected = selectedCategory == RulePageCategory.System && !showCloud,
            onSelectSystem = onSelectSystem,
            cloudSelected = showCloud,
            onSelectCloud = onSelectCloud,
            onSelect = onSelectCategory,
            onManage = onManageGroups,
            // 顶栏下方的浮动条（排序 / 批量）已经占掉了「避开折叠顶栏」的那段留白，
            // 分类胶囊再叠一次 topContentPadding 会空出七八十 dp，这里只留常规间距
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = PagePadding,
                    top = if (sortMode || batchMode) 8.dp else topContentPadding,
                    end = PagePadding,
                    bottom = SpacingXxs,
                ),
        )
    }
}
