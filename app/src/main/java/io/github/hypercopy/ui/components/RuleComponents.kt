package io.github.hypercopy.ui.components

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
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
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
internal fun SystemLinkHandlingCard(
    checked: Boolean,
    clearClipboardAfterJump: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClearClipboardAfterJumpChange: (Boolean) -> Unit,
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = SpacingXs)) {
            SwitchRow(
                title = stringResource(R.string.rule_system_link_title),
                summary = stringResource(R.string.rule_system_link_summary),
                checked = checked,
                onCheckedChange = { onCheckedChange(!checked) },
            )
            SwitchRow(
                title = stringResource(R.string.rule_system_clear_clipboard_title),
                summary = stringResource(R.string.rule_system_clear_clipboard_summary),
                checked = clearClipboardAfterJump,
                onCheckedChange = { onClearClipboardAfterJumpChange(!clearClipboardAfterJump) },
            )
        }
    }
}

@Composable
internal fun SystemLinkAppListCard(
    app: SystemLinkApp,
    onClick: () -> Unit,
    onAppEnabledChange: (Boolean) -> Unit,
) {
    Card {
        SettingsRow(
            title = app.label,
            summary = app.packageName,
            leading = { PackageIcon(packageName = app.packageName, modifier = Modifier.padding(end = SpacingMd)) },
            onClick = onClick,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = app.linkHandlingAllowed,
                        onCheckedChange = { onAppEnabledChange(!app.linkHandlingAllowed) },
                    )
                    SettingsArrow()
                }
            },
        )
    }
}

@Composable
internal fun EmptyRulesCard(category: RulePageCategory) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding)) {
            EmptyTextBlock(
                title = stringResource(R.string.rule_empty_title, stringResource(category.titleRes())),
                summary = stringResource(category.emptyDescriptionRes()),
            )
        }
    }
}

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
                        TextButton(
                            text = stringResource(R.string.rule_action_change_package_short),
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
internal fun RuleCard(
    rule: RuleConfig,
    selected: Boolean,
    selectionMode: Boolean,
    sortMode: Boolean,
    dragging: Boolean,
    dragOffsetY: Float,
    modifier: Modifier = Modifier,
    numberLabel: String? = null,
    badgeText: String? = null,
    /** 累计命中次数，0 不显示。 */
    hitCount: Int = 0,
    onEnabledChange: (Boolean) -> Unit,
    onEditClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionToggle: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Card(
        modifier = modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffsetY },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .let { rowModifier ->
                    if (sortMode) {
                        rowModifier
                    } else {
                        rowModifier.combinedClickable(
                            onClick = { if (selectionMode) onSelectionToggle() else onEditClick() },
                            onLongClick = onLongClick,
                        )
                    }
                }
                .padding(CardInnerPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageIcon(
                packageName = rule.target.packageName,
                modifier = Modifier.padding(end = SpacingMd),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SpacingSm),
                ) {
                    if (!numberLabel.isNullOrBlank()) {
                        Text(
                            text = numberLabel,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        text = rule.name,
                        style = MiuixTheme.textStyles.headline1,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Text(
                            text = badgeText,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .clip(CapsuleShape)
                                .background(MiuixTheme.colorScheme.primary)
                                .padding(horizontal = SpacingSm, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(ruleActionLabelRes(rule)),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
                // 命中次数只在这条规则真的用过之后才出现：一直没生效的规则不该被一条「0 次」占位
                if (hitCount > 0) {
                    Text(
                        text = stringResource(R.string.rule_hit_count, hitCount),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (sortMode) {
                Icon(
                    imageVector = MiuixIcons.ListView,
                    contentDescription = stringResource(R.string.action_sort_rule),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(start = SpacingMd)
                        .size(IconSizeLg)
                        .pointerInput(rule.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { onDragStart() },
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragEnd,
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDrag(dragAmount.y)
                                },
                            )
                        },
                )
            } else if (selectionMode) {
                Checkbox(
                    state = if (selected) ToggleableState.On else ToggleableState.Off,
                    onClick = onSelectionToggle,
                    modifier = Modifier.padding(start = SpacingMd),
                )
            }
            if (!selectionMode && !sortMode) {
                Switch(checked = rule.enabled, onCheckedChange = { onEnabledChange(!rule.enabled) })
                SmallIconButton(
                    icon = MiuixIcons.ChevronForward,
                    contentDescription = stringResource(R.string.action_edit),
                    onClick = onEditClick,
                    modifier = Modifier.padding(start = SpacingMd),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
        }
    }
}
/**
 * 大类横向菜单栏：一、网盘类 / 二、媒体类 …，右侧带该大类的规则条数。
 */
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
@Composable
internal fun RuleGroupHeader(
    number: String?,
    name: String,
    count: Int,
    firstTargetLabel: String,
    effectivePackage: String,
    modifier: Modifier = Modifier,
    onChangeAppClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = SpacingXs, top = SpacingSm, bottom = SpacingXxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!number.isNullOrBlank()) {
            Text(
                text = number,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = SpacingSm),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            // 组标题要比规则行标题略大一号，否则两者同字号，页面看起来是一堆平铺的黑字
            Text(text = name, fontSize = RuleGroupTitleSize, fontWeight = FontWeight.SemiBold)
            Text(
                text = if (effectivePackage.isBlank()) {
                    count.toString()
                } else {
                    stringResource(
                        R.string.rule_group_primary_summary,
                        firstTargetLabel.ifBlank { name },
                        effectivePackage,
                    )
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onChangeAppClick != null) {
            Row(
                modifier = Modifier
                    .clip(CapsuleShape)
                    // 中性胶囊：这一行已经有一个标题和一串包名，再放一块蓝底按钮会抢走全部注意力
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(onClick = onChangeAppClick)
                    .padding(horizontal = SpacingMd, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.rule_group_switch_primary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * 书籍目录页式的一条：编号 + 名称 + 右侧标注。
 * 组内优先级的层级靠左侧缩进和「第 N 优先级」小标题区分，同层多条 = 同层候选 App。
 */
/** 目录行左缩进：基准 + 每级步进。层级越深越靠右，但幅度控制在看得清又不至于和右侧断开。 */
private const val TocRowBaseIndent = 4
private const val TocRowIndentStep = 26

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RuleTocRow(
    numberLabel: String,
    title: String,
    supporting: String,
    trailingLabel: String,
    trailingHighlight: Boolean,
    enabled: Boolean,
    tierIndent: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    expandable: Boolean = false,
    expanded: Boolean = false,
    /** 这条规则累计命中次数；0 表示还没命中过，干脆不显示，免得每行都挂个「0 次」。 */
    hitCount: Int = 0,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionToggle: () -> Unit = {},
    onEnabledChange: (Boolean) -> Unit,
) {
    val guideColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.22f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RowHighlightRadius))
            // 分组视图里选中后必须有底色，否则长按选了哪一条完全看不出来
            .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            // 缩进的行在左侧补一条引导线，层级是「挂在上一条下面」而不是凭空右移
            .drawBehind {
                if (tierIndent <= 0) return@drawBehind
                val lineX = (TocRowBaseIndent + (tierIndent - 1) * TocRowIndentStep).dp.toPx() + 5.dp.toPx()
                drawRoundRect(
                    color = guideColor,
                    topLeft = Offset(lineX, 8.dp.toPx()),
                    size = Size(2.dp.toPx(), size.height - 16.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx()),
                )
            }
            .combinedClickable(
                onClick = { if (selectionMode) onSelectionToggle() else onClick() },
                onLongClick = onLongClick,
            )
            .padding(
                start = (TocRowBaseIndent + tierIndent * TocRowIndentStep).dp,
                end = SpacingXs,
                top = TocRowVerticalPadding,
                bottom = TocRowVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            // 这一行必须撑满可用宽度，否则点线只按内容量长，标题和开关之间会留出一大片空白
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = numberLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(end = SpacingSm),
                )
                Text(
                    text = title,
                    fontSize = RuleTitleSize,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                // 停用状态原来只靠文字变淡和右侧开关的关态，一进多选态开关换成勾选框就彻底看不出来了，
                // 这里补一枚小标签，两种状态都一直显示
                if (!enabled) {
                    Text(
                        text = stringResource(R.string.rule_filter_disabled),
                        style = MiuixTheme.textStyles.body2,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(start = SpacingXs)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                // 合并行（同一个 App 多条规则）右侧给个展开箭头，提示点一下能看到全部
                if (expandable) {
                    Text(
                        text = if (expanded) "▾" else "▸",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = SpacingXs),
                    )
                }
                // 原来是目录页那种点线，列表一长满屏都是小圆点；直接把剩余宽度留成空白更干净
                Spacer(modifier = Modifier.weight(1f))
                if (trailingLabel.isNotBlank()) {
                    Text(
                        text = trailingLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = if (trailingHighlight) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier.padding(end = SpacingMd),
                    )
                }
            }
            if (supporting.isNotBlank()) {
                Text(
                    text = supporting,
                    style = MiuixTheme.textStyles.body2,
                    color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 命中次数跟开关同一条水平线：放在内层标题行里会顶到第一行文本的高度，
        // 两行内容的行一眼就能看出它比开关高一截
        if (!selectionMode && hitCount > 0) {
            Text(
                text = stringResource(R.string.rule_hit_count, hitCount),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                maxLines = 1,
                modifier = Modifier.padding(start = SpacingSm),
            )
        }
        if (selectionMode) {
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = onSelectionToggle,
                modifier = Modifier.padding(start = SpacingSm),
            )
        } else {
            Switch(checked = enabled, onCheckedChange = { onEnabledChange(!enabled) })
        }
    }
}

/** 目录里的优先级小标题：只在「备选」层出现一次，首选那层由组标题交代。 */
@Composable
internal fun RuleTierHeader(
    label: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = SpacingXs, top = SpacingMd, bottom = SpacingXxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        if (detail.isNotBlank()) {
            Text(
                text = " · " + detail,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.8f),
            )
        }
    }
}
