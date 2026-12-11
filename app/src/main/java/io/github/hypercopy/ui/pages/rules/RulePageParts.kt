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
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.toIntent
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.ui.activities.RuleBrowserActivity
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.activities.SystemLinkAppDetailActivity
import io.github.hypercopy.ui.components.EmptyRulesCard
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.GroupCategoryMenuBar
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
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipCornerRadius
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingMd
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
internal fun QuickFilterRow(selected: RuleQuickFilter, onSelect: (RuleQuickFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SpacingSm),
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
