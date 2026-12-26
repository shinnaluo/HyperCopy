package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.components.RuleTocRow

/**
 * 规则页里那些不依赖页面状态的零件：分组单元行、快筛档位、选中集合的加减、规则编辑入口。
 *
 * 它们原来挂在 1500 行的 RulesPage.kt 末尾，改一处要翻到底，这里单独放一份。
 */
/** 合并行（同一 App 的多条规则）在展开状态里用的唯一键。 */
internal fun groupCellKey(groupId: String, cell: RuleAppCell): String =
    "$groupId|${cell.packageName}|${cell.tier}"

/**
 * 合并行下面要不要画出子行：得真的展开着，而且这个 App 底下不止一条规则。
 *
 * 只看 `expanded` 不够：展开状态按「组 | 包名 | 层」记在页面里，用户在展开状态下把其中一条规则
 * 批量删掉之后，键还留在那儿，而这个 App 只剩一条规则了。这时候照旧画子行，同一条规则会出现
 * 两遍——合并行（编号 1）一遍，子行（编号 1.1）再来一遍，看着像规则重复了。
 */
internal fun showsChildRows(expanded: Boolean, ruleCount: Int): Boolean = expanded && ruleCount > 1

/** 合并行要么整条选中、要么整条取消，避免出现没法表达的半选状态。 */
internal fun toggleSelection(selected: Set<String>, ids: Set<String>): Set<String> =
    if (ids.all { it in selected }) selected - ids else selected + ids

internal fun openRuleEditor(context: Context, rule: RuleConfig) {
    context.startActivity(
        Intent(context, RuleEditorActivity::class.java)
            .putExtra(RuleEditorActivity.EXTRA_RULE_ID, rule.id)
            .putExtra(RuleEditorActivity.EXTRA_CATEGORY, rule.category.value),
    )
}

/**
 * 合并行是不是「部分停用」。
 *
 * 判定只认条数，不碰 Compose：一条都没有、全开、全停都不算，mixed 才算。
 * 之前这里只有一个 `any { it.enabled }`，全开和 mixed 在界面上完全一样。
 */
internal fun isPartiallyDisabled(enabledCount: Int, total: Int): Boolean =
    total > 1 && enabledCount in 1 until total

/**
 * 合并行是不是「部分选中」。
 *
 * 和「部分停用」一样只认条数：合并行的底色按「任一条选中」铺，不标出来就和整组选中长得一样，
 * 但点击的语义是全选才整组取消，半选时再点等于补齐，和视觉暗示的「取消」相反。
 */
internal fun isPartiallySelected(selectedCount: Int, total: Int): Boolean =
    total > 1 && selectedCount in 1 until total

/** 一行选中底色的两个外角：上一条也选中就把上角削平，下一条也选中就削下角。 */
internal data class SelectionCorners(val top: Boolean, val bottom: Boolean)

/**
 * 连续选中的几行要拼成一个圆角矩形，而不是几条各自圆角的色带排在一起。
 *
 * 每条都带 12dp 圆角时，相邻两行的接缝处会同时出现上下两个圆角，看起来是一排小凹口；
 * 只在整段的首行留上圆角、末行留下圆角，整段就变成一个干净的圆角矩形。
 */
internal fun selectionCorners(previousSelected: Boolean, nextSelected: Boolean): SelectionCorners =
    SelectionCorners(top = !previousSelected, bottom = !nextSelected)

/**
 * 合并行自己的两个角。
 *
 * 合并行下面是它的子规则（展开时）或者同一张卡里的下一条候选（折叠时），两者只会取一个：
 * 展开时看第一条子规则选没选中，折叠时看下一条候选选没选中。
 */
internal fun mergedRowCorners(
    previousSelected: Boolean,
    nextSelected: Boolean,
    expanded: Boolean,
    firstChildSelected: Boolean,
): SelectionCorners = SelectionCorners(
    top = !previousSelected,
    bottom = !(if (expanded) firstChildSelected else nextSelected),
)

/**
 * 同一张卡片里，紧挨着 [index] 这一行的上（`step = -1`）或下（`step = 1`）一行是否也选中。
 *
 * 卡片内部的行是紧贴着的，两行都选中时接缝处会冒出两个圆角，所以要把整段串起来。有两种情况
 * 不算「挨着」：跨到别的优先级层（中间隔着「第二优先级」这种小标题），以及已经走到卡片边上。
 * 往上看时，如果上一条候选是展开的合并行，真正紧贴在它下面的其实是它最后一条子规则。
 */
internal fun adjacentRowSelected(
    cells: List<RuleAppCell>,
    index: Int,
    step: Int,
    selectedIds: Set<String>,
    isExpanded: (RuleAppCell) -> Boolean,
): Boolean {
    val neighbourIndex = index + step
    if (neighbourIndex !in cells.indices || index !in cells.indices) return false
    val neighbour = cells[neighbourIndex]
    if (neighbour.tier != cells[index].tier) return false
    if (step < 0 && neighbour.rules.size > 1 && isExpanded(neighbour)) {
        return neighbour.rules.last().id in selectedIds
    }
    return neighbour.rules.any { it.id in selectedIds }
}

/**
 * 分组视图里的一行（可能代表同一 App 的多条规则）。
 *
 * 优先级链和「单 App 分组」卡片共用这一个实现，两种容器的行长得完全一样，
 * 展开子行、编号起算、开关口径不会因为换了容器而漂移。
 */
@Composable
internal fun GroupCellRow(
    ordinal: Int,
    cell: RuleAppCell,
    hitCountOf: (RuleConfig) -> Int,
    conflictLabel: String,
    batchMode: Boolean,
    selectedIds: Set<String>,
    expanded: Boolean,
    /** 同一张卡片里紧挨着的上一条候选是否也选中（跨层、卡边都算 false）。 */
    previousSelected: Boolean,
    /** 同一张卡片里紧挨着的下一条候选是否也选中（跨层、卡边都算 false）。 */
    nextSelected: Boolean,
    onToggleSelection: (Set<String>) -> Unit,
    onToggleExpand: () -> Unit,
    onOpenRule: (RuleConfig) -> Unit,
    onEnabledRulesChange: (List<RuleConfig>, Boolean) -> Unit,
) {
    val cellIds = cell.rules.map { it.id }.toSet()
    // 合并行代表同一 App 的多条规则：只有部分停用时既不算全开、也不算全停，
    // 开关按「任一条启用」显示，行上必须另外标一枚「部分停用」，否则和全开长得一模一样
    val enabledCount = cell.rules.count { it.enabled }
    val selectedCount = cell.rules.count { it.id in selectedIds }
    // 展开后子行紧跟在下面：整段一起选中时，合并行只有上角是圆的。
    // 子行真的画出来才算数（见 [showsChildRows]）：删到只剩一条规则时下面没有子行，
    // 下角得看同一张卡里的下一条候选，否则这一行会顶着一个削平的下角。
    val childSelected = cell.rules.map { it.id in selectedIds }
    val childRows = showsChildRows(expanded, cell.rules.size)
    val corners = mergedRowCorners(
        previousSelected = previousSelected,
        nextSelected = nextSelected,
        expanded = childRows,
        firstChildSelected = childSelected.firstOrNull() == true,
    )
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
            enabled = enabledCount > 0,
            partiallyDisabled = isPartiallyDisabled(enabledCount, cell.rules.size),
            hitCount = cell.rules.sumOf(hitCountOf),
            // 不再按层级缩进：包名本来就长，右移 26dp 只会让它更早被截断，顺序交给编号
            tierIndent = 0,
            selected = selectedCount > 0,
            selectionMode = batchMode,
            partiallySelected = isPartiallySelected(selectedCount, cell.rules.size),
            selectedTopRounded = corners.top,
            selectedBottomRounded = corners.bottom,
            expandable = cell.rules.size > 1,
            expanded = childRows,
            onExpandToggle = if (cell.rules.size > 1) onToggleExpand else null,
            onClick = {
                // 合并行先展开看全部规则，展开后再点才进编辑
                if (cell.rules.size > 1) onToggleExpand() else onOpenRule(cell.rules.first())
            },
            onLongClick = { onToggleSelection(cellIds) },
            onSelectionToggle = { onToggleSelection(cellIds) },
            onEnabledChange = { enabled -> onEnabledRulesChange(cell.rules, enabled) },
        )
        if (childRows) {
            cell.rules.forEachIndexed { index, child ->
                val corners = selectionCorners(
                    previousSelected = if (index == 0) selectedCount > 0 else childSelected[index - 1],
                    // 末条子规则下面紧贴着的是同一张卡里的下一条候选（有的话），不是卡片边
                    nextSelected = childSelected.getOrNull(index + 1) ?: nextSelected,
                )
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
                    selectedTopRounded = corners.top,
                    selectedBottomRounded = corners.bottom,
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
internal enum class RuleQuickFilter(val labelRes: Int) {
    All(R.string.rule_filter_all),
    Enabled(R.string.rule_filter_enabled),
    Disabled(R.string.rule_filter_disabled),
    Duplicated(R.string.rule_conflict_badge),
}

/**
 * 规则是否命中搜索词。
 *
 * 只比名称和包名太窄：用户想找「bilibili://」这种链接格式、想按「网盘」整组找，
 * 或者只记得目标动作，都得能搜出来。
 */
internal fun RuleConfig.matchesQuery(query: String, groupName: String?): Boolean {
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

/**
 * 当前这一屏实际显示的规则（搜索词 + 快筛四档）。
 *
 * 多选态下「启用 / 停用」两档快筛不再生效：刚停用的那几条会当场从列表里消失，
 * 勾选框跟着页面一起跳，后面的批量动作就落到看不见的规则上了。
 *
 * 但搜索词和「重复」两档跟启停无关，多选态照常过滤——原来整块过滤在多选态下被跳过，
 * 一勾选整页就从搜索结果变回全部分类的规则，看着像页面自己刷新了一遍，
 * 「全选」也就从「选搜索结果」悄悄变成了「选整个分类」。
 */
internal fun visibleRules(
    rules: List<RuleConfig>,
    searchText: String,
    quickFilter: RuleQuickFilter,
    batchMode: Boolean,
    conflictRuleIds: Set<String>,
    groupNameOf: (String?) -> String?,
): List<RuleConfig> = rules.filter { rule ->
    val hitQuery = rule.matchesQuery(searchText, groupNameOf(rule.groupKey))
    val hitQuick = when (quickFilter) {
        RuleQuickFilter.All -> true
        RuleQuickFilter.Duplicated -> rule.id in conflictRuleIds
        RuleQuickFilter.Enabled -> batchMode || rule.enabled
        RuleQuickFilter.Disabled -> batchMode || !rule.enabled
    }
    hitQuery && hitQuick
}

/** 列表空着的原因：本来就没有规则，还是被搜索 / 快筛滤掉了。 */
internal enum class RuleEmptyReason { NoRules, Filtered }

/**
 * 空态分两种说法，混在一起就会「搜索没结果却告诉我这一类没有规则」，
 * 看着像规则丢了。快筛四档里只有「全部」且没写搜索词才算真的没有。
 */
internal fun emptyReason(searchText: String, quickFilter: RuleQuickFilter): RuleEmptyReason =
    if (quickFilter == RuleQuickFilter.All && searchText.isBlank()) {
        RuleEmptyReason.NoRules
    } else {
        RuleEmptyReason.Filtered
    }
