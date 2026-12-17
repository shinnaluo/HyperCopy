package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleCategoryDef
import io.github.hypercopy.ui.components.categoryDisplayName
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.ruleSkipPreview
import io.github.hypercopy.ui.framework.ChipCornerRadius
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
                            .padding(horizontal = SpacingMd, vertical = 6.dp),
                    ) {
                        Text(
                            text = categoryDisplayName(context, category),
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