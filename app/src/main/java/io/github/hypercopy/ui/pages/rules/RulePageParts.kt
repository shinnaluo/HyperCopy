package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.RuleTocRow
import io.github.hypercopy.ui.framework.SpacingSm

/**
 * 规则页里那些不依赖页面状态的零件：分组单元行、快速筛选行、选中集合的加减、规则编辑入口。
 *
 * 它们原来挂在 1500 行的 RulesPage.kt 末尾，改一处要翻到底，这里单独放一份。
 */
/** 合并行（同一 App 的多条规则）在展开状态里用的唯一键。 */
internal fun groupCellKey(groupId: String, cell: RuleAppCell): String =
    "$groupId|${cell.packageName}|${cell.tier}"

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

/**
 * 分组视图里的一行（可能代表同一 App 的多条规则）。
 *
 * 优先级链和「单 App 分组」卡片共用这一个实现，两种容器的行长得完全一样，
 * 缩进、点线、展开子行的行为不会因为换了容器而漂移。
 */
@Composable
internal fun GroupCellRow(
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
    // 合并行代表同一 App 的多条规则：只有部分停用时既不算全开、也不算全停，
    // 开关按「任一条启用」显示，行上必须另外标一枚「部分停用」，否则和全开长得一模一样
    val enabledCount = cell.rules.count { it.enabled }
    val selectedCount = cell.rules.count { it.id in selectedIds }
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
internal enum class RuleQuickFilter(val labelRes: Int) {
    All(R.string.rule_filter_all),
    Enabled(R.string.rule_filter_enabled),
    Disabled(R.string.rule_filter_disabled),
    Duplicated(R.string.rule_conflict_badge),
}

/**
 * 搜索框下面那排快筛胶囊。
 *
 * 直接复用 [CategoryChip]：这里以前另写了一套「主色底 + 百分比圆角」的胶囊，
 * 和正上方的分组胶囊一对比，高度差 2dp、配色也是两套语言。
 */
@Composable
internal fun QuickFilterRow(
    selected: RuleQuickFilter,
    onSelect: (RuleQuickFilter) -> Unit,
    filters: List<RuleQuickFilter> = RuleQuickFilter.entries,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SpacingSm),
    ) {
        filters.forEach { filter ->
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
