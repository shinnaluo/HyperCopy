package io.github.hypercopy.ui.components

/**
 * 规则页的工具条与分类胶囊：多选条、排序条、分类菜单、小图标按钮、分类标题。
 *
 * 这些只在页面顶部出现，和正文里的卡片/行分开后，改一处不用再翻整个组件文件。
 */
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.CapsuleShape
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipCornerRadius
import io.github.hypercopy.ui.framework.ChipHeight
import io.github.hypercopy.ui.framework.ChipLabelSize
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.RuleGroupTitleSize
import io.github.hypercopy.ui.framework.RuleTitleSize
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.TocRowVerticalPadding
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.hypercopy.ui.framework.IconSizeLg

@Composable
internal fun RuleSelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    modifier: Modifier = Modifier,
    onCloseClick: () -> Unit,
    onSelectAllClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onChangePackageClick: (() -> Unit)? = null,
    onMoveToGroupClick: (() -> Unit)? = null,
    onSetEnabledClick: ((Boolean) -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
) {
    // 一行放不下八个控件：之前所有动作挤在单 Row 里，标题被挤成一字一行的竖排。
    // 现在拆成「标题行 + 动作行」，动作只在真的选中了规则时出现。
    val hasBulkActions = selectedCount > 0 &&
        (onSetEnabledClick != null || onChangePackageClick != null || onMoveToGroupClick != null)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SpacingMd, vertical = SpacingSm),
            verticalArrangement = Arrangement.spacedBy(SpacingSm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallIconButton(
                    icon = MiuixIcons.Close,
                    contentDescription = stringResource(R.string.action_cancel_selection),
                    onClick = onCloseClick,
                )
                Text(
                    text = if (selectedCount > 0) {
                        stringResource(R.string.rule_selected_count, selectedCount)
                    } else {
                        stringResource(R.string.rule_selection_hint)
                    },
                    fontSize = RuleTitleSize,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selectedCount > 0) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = SpacingSm),
                )
                SmallIconButton(
                    icon = MiuixIcons.SelectAll,
                    contentDescription = stringResource(
                        if (allSelected) R.string.action_select_none else R.string.action_select_all,
                    ),
                    onClick = onSelectAllClick,
                )
                if (selectedCount > 0) {
                    // 选几条规则发出去（微信 / 笔记 / 另一台机器），对方粘进「导入」框就能增量合并
                    if (onShareClick != null) {
                        SmallIconButton(
                            icon = MiuixIcons.Forward,
                            contentDescription = stringResource(R.string.rule_share_chooser),
                            onClick = onShareClick,
                        )
                    }
                    SmallIconButton(
                        icon = MiuixIcons.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        onClick = onDeleteClick,
                    )
                }
            }
            if (hasBulkActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SpacingSm),
                ) {
                    if (onSetEnabledClick != null) {
                        TextButton(
                            text = stringResource(R.string.rule_action_enable),
                            onClick = { onSetEnabledClick(true) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.rule_action_disable),
                            onClick = { onSetEnabledClick(false) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onChangePackageClick != null) {
                        // 批量条里写「批量换应用」：单条规则卡上的「改应用」和组标题的「换首选」都是同一件事，
                        // 但作用范围不同，按钮文案得跟着范围走，否则用户点下去不知道会改一条还是一批
                        TextButton(
                            text = stringResource(R.string.rule_action_change_package_batch),
                            onClick = onChangePackageClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onMoveToGroupClick != null) {
                        TextButton(
                            text = stringResource(R.string.rule_action_move_group_short),
                            onClick = onMoveToGroupClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RuleEditBar(
    modifier: Modifier = Modifier,
    onCloseClick: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SpacingMd, vertical = SpacingSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpacingSm),
        ) {
            SmallIconButton(
                icon = MiuixIcons.Close,
                contentDescription = stringResource(R.string.action_close),
                onClick = onCloseClick,
            )
            Text(
                text = stringResource(R.string.rule_sort_tip),
                fontSize = ChipLabelSize,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)

@Composable
internal fun GroupCategoryMenuBar(
    categories: List<Pair<String, String>>,
    selectedId: String?,
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
    systemSelected: Boolean = false,
    onSelectSystem: (() -> Unit)? = null,
    cloudSelected: Boolean = false,
    onSelectCloud: (() -> Unit)? = null,
    onSelect: (String) -> Unit,
    onManage: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SpacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 「系统」原本独占一整行 TabRow，和下面的分类胶囊是同一层的导航，重复了一层。
        // 并到这一行里做首个胶囊，页面就少一条横条
        if (onSelectSystem != null) {
            CategoryChip(
                text = stringResource(R.string.category_system),
                selected = systemSelected,
                onClick = onSelectSystem,
            )
        }
        // 云规则原本是底部 Dock 外面一个进不去的独立 Tab，并进来当同层分区后
        // 它在哪、怎么回去都不用再猜
        if (onSelectCloud != null) {
            CategoryChip(
                text = stringResource(R.string.tab_cloud_rules),
                selected = cloudSelected,
                onClick = onSelectCloud,
            )
        }
        categories.forEach { (id, name) ->
            val count = counts[id] ?: 0
            CategoryChip(
                text = buildString {
                    append(name)
                    if (count > 0) append(" · ").append(count)
                },
                selected = id == selectedId && !systemSelected && !cloudSelected,
                onClick = { onSelect(id) },
            )
        }
        // 分组名和顺序以前只能跟着规则自动生成，改不了；这里补一个入口
        if (onManage != null) {
            SmallIconButton(
                icon = MiuixIcons.Edit,
                contentDescription = stringResource(R.string.rule_group_manage_title),
                onClick = onManage,
            )
        }
    }
}

/**
 * 小号图标按钮：选择栏、排序条、规则行右侧那几个 32dp 的胶囊按钮。
 *
 * 这几处以前各自把 minWidth / minHeight / cornerRadius 抄一遍，
 * 尺寸改一次要翻五处，圆角还容易写成 Dp 和 Float 两个版本。
 */
@Composable
internal fun SmallIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        minWidth = ChipHeight,
        minHeight = ChipHeight,
        cornerRadius = ChipHeight / 2,
        backgroundColor = backgroundColor,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * 全 App 唯一的胶囊：分组菜单栏、云规则分区、规则快筛、分类菜单都用它。
 *
 * 以前这里有三种写法——百分比圆角 + 8dp 竖距的中性胶囊、主色底的快筛胶囊、
 * 固定高度的分类胶囊，同一页上下两排能差 2dp、颜色语言也不一样。
 */
@Composable
internal fun CategoryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(ChipHeight)
            .clip(RoundedCornerShape(ChipCornerRadius))
            .background(
                if (selected) {
                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                } else {
                    MiuixTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = SpacingMd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            fontSize = ChipLabelSize,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            maxLines = 1,
        )
    }
}

/** 类别分区标题：网盘类 / 媒体类 / 购物类 … 比组标题弱一档，复用同一份 [GroupHeader]。 */
@Composable
internal fun RuleCategoryHeader(name: String, modifier: Modifier = Modifier) {
    GroupHeader(
        text = name,
        modifier = modifier,
        topPadding = SpacingSm,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/**
 * 分组标题：编号 + 平台名 + 「首选应用」一行说清，右侧直接给切换入口。
 * 组内第一条规则就是当前生效的那条（第一优先级）。
 */
