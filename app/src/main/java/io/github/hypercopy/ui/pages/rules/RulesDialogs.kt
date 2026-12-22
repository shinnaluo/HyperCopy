package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleCategoryDef
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.ruleSkipPreview
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.categoryDisplayName
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 规则页里自绘的三个对话框：移动分组、导入、导入确认。
 *
 * 它们原来直接写在 `RulesPage` 的列表渲染中间，和页面状态挤在同一个一千多行的函数里，
 * 改一句弹窗文案要往回翻几百行确认它依赖哪几个临时变量。这里只收「值进、回调出」的弹窗，
 * 真正的状态和仓储调用仍留在页面，弹窗本身不碰数据。
 */

/** 移动分组：一级选分类、二级选分组，底部还能就地新建分组。 */
@Composable
internal fun RuleMoveGroupDialog(
    show: Boolean,
    categories: List<RuleCategoryDef>,
    groups: List<RuleGroupDef>,
    selectedCount: Int,
    newGroupName: String,
    onNewGroupNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onApply: (groupId: String) -> Unit,
    onCreateGroup: (categoryId: String?, name: String) -> Unit,
) {
    WindowDialog(
        title = stringResource(R.string.rule_dialog_move_group_title),
        summary = stringResource(R.string.rule_dialog_move_group_summary, selectedCount),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        val context = LocalContext.current
        // 只列真的还有分组的分类：空分类点进去是一片空白，等于给用户挖坑
        val dialogCategories = remember(categories, groups) {
            categories.sortedBy { it.sort }.filter { category -> groups.any { it.categoryId == category.id } }
        }
        // 一级选分类，二级选分组；两级都要有可见的选中反馈，不能点的东西保持匿名文本
        var pickedCategoryId by remember(show) { mutableStateOf(dialogCategories.firstOrNull()?.id) }
        var pickedGroupId by remember(show) { mutableStateOf<String?>(null) }
        val pickedGroups = groups.filter { it.categoryId == pickedCategoryId }.sortedBy { it.sort }

        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(SpacingSm),
            ) {
                dialogCategories.forEach { category ->
                    // 和规则页快筛、分类胶囊同一套：以前这里手搓了一版「主色底 + 6dp 竖距」的胶囊，
                    // 高度 30dp 而别处 32dp，选中色是主色而别处是中性底，同一个 App 里两套胶囊语言
                    CategoryChip(
                        text = categoryDisplayName(context, category),
                        selected = category.id == pickedCategoryId,
                        // 换分类要顺手清掉二级选择：上一个分类里的分组继续挂在那儿是错的
                        onClick = {
                            pickedCategoryId = category.id
                            pickedGroupId = null
                        },
                    )
                }
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = DialogListMaxHeight)) {
                if (pickedGroups.isEmpty()) {
                    item(key = "mv_empty") {
                        Text(
                            text = stringResource(R.string.rule_dialog_move_group_empty),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = SpacingXs, top = SpacingMd),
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
                            .padding(start = SpacingSm, end = SpacingXs, top = SpacingXs, bottom = SpacingXs),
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
                onClick = { pickedGroupId?.let(onApply) },
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = newGroupName,
                onValueChange = onNewGroupNameChange,
                label = stringResource(R.string.rule_dialog_new_group_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.rule_dialog_new_group_action),
                onClick = { onCreateGroup(pickedCategoryId, newGroupName) },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 导入：一个多行输入框 + 选文件 + 确认。解析和合并都由页面做，这里只负责收文本。 */
@Composable
internal fun RuleImportDialog(
    show: Boolean,
    importText: String,
    onImportTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit,
    onImport: () -> Unit,
) {
    WindowDialog(
        title = stringResource(R.string.rule_dialog_import_title),
        summary = stringResource(R.string.rule_dialog_import_summary),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            TextField(
                value = importText,
                onValueChange = onImportTextChange,
                label = stringResource(R.string.rule_dialog_import_hint),
                maxLines = 15,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.rule_dialog_import_pick_file),
                onClick = onPickFile,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_import_rule),
                    onClick = onImport,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

/**
 * 「这些条目会被跳过」清单：确认框里把原因摆出来。
 *
 * 只有计数的时候，用户点「导入」才知道有几条要丢，事后也没处回看是哪几条；
 * 这里最多摆 [RULE_IMPORT_SKIP_PREVIEW] 行，剩下只报个数，免得按钮被挤出屏幕。
 */
@Composable
internal fun RuleImportSkippedBlock(skipped: List<String>) {
    if (skipped.isEmpty()) return
    val preview = ruleSkipPreview(skipped)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
        Text(
            text = stringResource(R.string.rule_import_skipped_title, skipped.size),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        preview.lines.forEach { line ->
            Text(
                text = "· $line",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (preview.rest > 0) {
            Text(
                text = stringResource(R.string.rule_import_skipped_rest, preview.rest),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 包里带了本地没有的分组时多说一句。
 *
 * 分组是规则「按组换目标」的前提，用户得知道这次导入不只是加几条规则，
 * 还会在自己的分组表里建几个新组——不写清楚，导入后凭空多出几个组会显得很莫名。
 */
@Composable
internal fun RuleImportGroupsLine(count: Int) {
    if (count <= 0) return
    Text(
        text = stringResource(R.string.rule_import_confirm_groups, count),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/** 增量导入的确认框：把「覆盖 / 新增 / 不动」三个数字先摆出来，再让用户决定。 */
@Composable
internal fun RuleImportConfirmDialog(
    plan: RuleImportPlan,
    counts: RuleImportResult,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    WindowDialog(
        title = stringResource(R.string.rule_import_confirm_title),
        summary = stringResource(
            R.string.rule_import_confirm_summary,
            counts.updated,
            counts.added,
            counts.unchanged,
        ),
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
            Text(
                text = stringResource(R.string.rule_import_confirm_note),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            RuleImportGroupsLine(counts.groupsAdded)
            RuleImportSkippedBlock(plan.skipped)
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.rule_import_confirm_action),
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}